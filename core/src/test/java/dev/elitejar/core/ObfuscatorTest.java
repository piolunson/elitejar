package dev.elitejar.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObfuscatorTest {

    @TempDir
    Path tmp;

    @Test
    void keepsEntrypointAndMixinsAndRenamesTheRest() throws Exception {
        Path jar = buildFixtureJar();

        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = jar;

        ObfuscationResult result = Obfuscator.run(options);
        assertTrue(result.wroteFiles());

        Map<String, byte[]> entries = readJar(result.output());
        assertTrue(entries.containsKey("fabric.mod.json"), "resources must survive");
        assertTrue(entries.containsKey("com/example/mod/ExampleMod.class"), "entrypoint must be kept");
        assertTrue(entries.containsKey("com/example/mod/mixin/ExampleMixin.class"), "mixin must be kept");
        assertFalse(entries.containsKey("com/example/mod/Helper.class"), "Helper should be renamed");
        assertFalse(entries.containsKey("com/example/mod/internal/Hidden.class"), "Hidden should be renamed");
        assertFalse(entries.containsKey("com/example/mod/internal/Peer.class"), "Peer should be renamed");
        assertEquals(3, result.renamedCount());

        String fabricJson = new String(entries.get("fabric.mod.json"), StandardCharsets.UTF_8);
        assertTrue(fabricJson.contains("com.example.mod.ExampleMod::onInitialize"),
                "metadata is not rewritten");

        assertTrue(Files.exists(result.mappingFile()), "mapping.txt must be written");
        String mapping = Files.readString(result.mappingFile());
        assertTrue(Pattern.compile("(?m)^com\\.example\\.mod\\.Helper -> [0-9a-f]{2}\\.[0-9a-f]{2}\\.[a-z]{1,3}$")
                .matcher(mapping).find(), "renamed class must move into a hashed package: " + mapping);

        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{result.output().toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            Class<?> mod = Class.forName("com.example.mod.ExampleMod", true, loader);
            assertEquals("helper-ok", mod.getField("GREETING").get(null),
                    "references to renamed classes must still work");
        }
    }

    @Test
    void packagePathsAreHashedAndDeterministic() throws Exception {
        Path jar = buildFixtureJar();

        ObfuscatorOptions first = new ObfuscatorOptions();
        first.input = jar;
        first.output = tmp.resolve("hash-a.jar");
        ObfuscationResult a = Obfuscator.run(first);

        ObfuscatorOptions second = new ObfuscatorOptions();
        second.input = jar;
        second.output = tmp.resolve("hash-b.jar");
        ObfuscationResult b = Obfuscator.run(second);
        assertEquals(a.mappings(), b.mappings(), "same seed must give the same names and paths");

        Map<String, byte[]> entries = readJar(a.output());
        for (Map.Entry<String, String> entry : a.mappings().entrySet()) {
            assertTrue(entry.getValue().matches("[0-9a-f]{2}/[0-9a-f]{2}/[a-z]{1,3}"),
                    "unexpected obfuscated name: " + entry.getValue());
            assertTrue(entries.containsKey(entry.getValue() + ".class"), entry.getValue());
            assertFalse(entries.containsKey(entry.getKey() + ".class"), entry.getKey());
        }

        // One hashed package per original package, derived from its new class file names.
        Map<String, List<String>> perPackage = new TreeMap<>();
        for (Map.Entry<String, String> entry : a.mappings().entrySet()) {
            String oldName = entry.getKey();
            String newName = entry.getValue();
            String pkg = oldName.contains("/")
                    ? oldName.substring(0, oldName.lastIndexOf('/'))
                    : "";
            perPackage.computeIfAbsent(pkg, key -> new ArrayList<>())
                    .add(newName.substring(newName.lastIndexOf('/') + 1) + ".java");
        }
        assertEquals(2, perPackage.size(), "fixture has two packages with renamed classes");

        for (Map.Entry<String, List<String>> group : perPackage.entrySet()) {
            List<String> fileNames = new ArrayList<>(group.getValue());
            Collections.sort(fileNames);
            StringBuilder text = new StringBuilder();
            for (String fileName : fileNames) {
                text.append(fileName).append('\n');
            }
            String hex = sha256Hex(text.toString());
            String expectedPackage = hex.substring(0, 2) + "/" + hex.substring(2, 4);

            for (Map.Entry<String, String> entry : a.mappings().entrySet()) {
                String oldName = entry.getKey();
                String pkg = oldName.contains("/")
                        ? oldName.substring(0, oldName.lastIndexOf('/'))
                        : "";
                if (!pkg.equals(group.getKey())) {
                    continue;
                }
                assertTrue(entry.getValue().startsWith(expectedPackage + "/"),
                        entry.getKey() + " -> " + entry.getValue() + " should live in " + expectedPackage);
            }
        }
    }

    @Test
    void hashingCanBeDisabledToKeepOriginalPackages() throws Exception {
        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = buildFixtureJar();
        options.output = tmp.resolve("plain-jar.jar");
        options.layer = ClassLayer.OFF;

        ObfuscationResult result = Obfuscator.run(options);

        Map<String, byte[]> entries = readJar(result.output());
        assertTrue(result.mappings().get("com/example/mod/Helper").startsWith("com/example/mod/"));
        assertTrue(result.mappings().get("com/example/mod/internal/Hidden")
                .startsWith("com/example/mod/internal/"));
        assertTrue(entries.containsKey(result.mappings().get("com/example/mod/Helper") + ".class"));
    }

    @Test
    void layer2NamesClassesWithSha256OfTheirBytes() throws Exception {
        Path jar = buildFixtureJar();
        Map<String, byte[]> originals = readJar(jar);

        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = jar;
        options.output = tmp.resolve("layer2.jar");
        options.layer = ClassLayer.LAYER_2;

        ObfuscationResult result = Obfuscator.run(options);
        Map<String, byte[]> entries = readJar(result.output());

        List<String> renamed = List.of(
                "com/example/mod/Helper",
                "com/example/mod/internal/Hidden",
                "com/example/mod/internal/Peer");
        for (String name : renamed) {
            String newName = result.mappings().get(name);
            String hash = sha256Hex(originals.get(name + ".class"));
            assertNotNull(newName, name + " should be renamed");
            assertTrue(newName.matches("[0-9a-f]{2}/[0-9a-f]{2}/" + hash),
                    name + " -> " + newName + " should end with its content hash");
            assertTrue(entries.containsKey(newName + ".class"),
                    "jar must store the class under its hash: " + newName);
            assertFalse(entries.containsKey(name + ".class"), name + " kept its old path");
        }

        assertTrue(result.mappings().get("com/example/mod/ExampleMod") == null,
                "entrypoint must stay untouched");

        // Classes of one original package keep sharing one new package (package-private access).
        String hiddenPackage = packageOf(result.mappings().get("com/example/mod/internal/Hidden"));
        String peerPackage = packageOf(result.mappings().get("com/example/mod/internal/Peer"));
        assertEquals(hiddenPackage, peerPackage, "same package must stay together");
        assertFalse(hiddenPackage.equals(packageOf(result.mappings().get("com/example/mod/Helper"))),
                "different original packages should get different hashed packages");

        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{result.output().toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            Class<?> mod = Class.forName("com.example.mod.ExampleMod", true, loader);
            assertEquals("helper-ok", mod.getField("GREETING").get(null),
                    "hash-named classes and their references must still link");
        }

        ObfuscatorOptions again = new ObfuscatorOptions();
        again.input = jar;
        again.output = tmp.resolve("layer2-again.jar");
        again.layer = ClassLayer.LAYER_2;
        assertEquals(result.mappings(), Obfuscator.run(again).mappings(),
                "content hashes are deterministic");
    }

    @Test
    void dryRunWritesNothing() throws Exception {
        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = buildFixtureJar();
        options.output = tmp.resolve("dry.jar");
        options.dryRun = true;

        ObfuscationResult result = Obfuscator.run(options);

        assertFalse(result.wroteFiles());
        assertFalse(Files.exists(options.output));
        assertFalse(Files.exists(result.mappingFile()));
        assertEquals(3, result.renamedCount());
    }

    @Test
    void keepPatternProtectsClassFromRename() throws Exception {
        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = buildFixtureJar();
        options.output = tmp.resolve("keep.jar");
        options.keepPatterns.add("com.example.mod.internal.*");

        ObfuscationResult result = Obfuscator.run(options);

        Map<String, byte[]> entries = readJar(result.output());
        assertTrue(entries.containsKey("com/example/mod/internal/Hidden.class"));
        assertTrue(entries.containsKey("com/example/mod/internal/Peer.class"));
        assertFalse(entries.containsKey("com/example/mod/Helper.class"));
        assertEquals(1, result.renamedCount());
    }

    private static String sha256Hex(String text) throws Exception {
        return sha256Hex(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256Hex(byte[] content) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(content);
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    private static String packageOf(String internalName) {
        int slash = internalName.lastIndexOf('/');
        return slash < 0 ? "" : internalName.substring(0, slash);
    }

    private Path buildFixtureJar() throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("com/example/mod/ExampleMod.java", """
                package com.example.mod;

                public class ExampleMod {
                    public static final String GREETING = Helper.describe();

                    public static void onInitialize() {
                        System.out.println(GREETING);
                    }
                }
                """);
        sources.put("com/example/mod/Helper.java", """
                package com.example.mod;

                public final class Helper {
                    public static String describe() {
                        return "helper-" + com.example.mod.internal.Hidden.suffix();
                    }
                }
                """);
        sources.put("com/example/mod/internal/Hidden.java", """
                package com.example.mod.internal;

                public final class Hidden {
                    public static String suffix() {
                        return Peer.tag();
                    }
                }
                """);
        sources.put("com/example/mod/internal/Peer.java", """
                package com.example.mod.internal;

                final class Peer {
                    static String tag() {
                        return "ok";
                    }
                }
                """);
        sources.put("com/example/mod/mixin/ExampleMixin.java", """
                package com.example.mod.mixin;

                public final class ExampleMixin {
                    public static final String TAG = "mixin";
                }
                """);

        Path classesDir = tmp.resolve("classes");
        compile(sources, classesDir);

        Map<String, String> resources = new LinkedHashMap<>();
        resources.put("fabric.mod.json", """
                {
                  "schemaVersion": 1,
                  "id": "examplemod",
                  "version": "1.0.0",
                  "entrypoints": { "main": ["com.example.mod.ExampleMod::onInitialize"] },
                  "mixins": ["examplemod.mixins.json"]
                }
                """);
        resources.put("examplemod.mixins.json", """
                {
                  "required": true,
                  "package": "com.example.mod.mixin",
                  "compatibilityLevel": "JAVA_21",
                  "mixins": ["ExampleMixin"]
                }
                """);

        Path jar = tmp.resolve("examplemod.jar");
        writeJar(classesDir, resources, jar);
        return jar;
    }

    private void compile(Map<String, String> sources, Path classesDir) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "tests require a JDK compiler");

        Path srcDir = tmp.resolve("src");
        List<File> files = new ArrayList<>();
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path file = srcDir.resolve(source.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, source.getValue());
            files.add(file.toFile());
        }
        Files.createDirectories(classesDir);

        try (StandardJavaFileManager fileManager =
                     compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            List<String> options = List.of("-d", classesDir.toString(), "-proc:none", "--release", "21");
            boolean ok = compiler.getTask(null, fileManager, null, options, null,
                    fileManager.getJavaFileObjectsFromFiles(files)).call();
            assertTrue(ok, "fixture compilation failed");
        }
    }

    private void writeJar(Path classesDir, Map<String, String> resources, Path jar) throws IOException {
        List<String> classEntries = new ArrayList<>();
        try (var walk = Files.walk(classesDir)) {
            for (Path path : walk.filter(Files::isRegularFile).toList()) {
                classEntries.add(classesDir.relativize(path).toString().replace(File.separatorChar, '/'));
            }
        }
        Collections.sort(classEntries);

        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (String entry : classEntries) {
                zip.putNextEntry(new ZipEntry(entry));
                zip.write(Files.readAllBytes(classesDir.resolve(entry)));
                zip.closeEntry();
            }
            for (Map.Entry<String, String> resource : resources.entrySet()) {
                zip.putNextEntry(new ZipEntry(resource.getKey()));
                zip.write(resource.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }

    private Map<String, byte[]> readJar(Path jar) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            var enumeration = zip.entries();
            while (enumeration.hasMoreElements()) {
                ZipEntry entry = enumeration.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                try (var in = zip.getInputStream(entry)) {
                    entries.put(entry.getName(), in.readAllBytes());
                }
            }
        }
        return entries;
    }
}
