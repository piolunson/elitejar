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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
        assertTrue(entries.containsKey("fabric.mod.json"), "zasoby muszą zostać");
        assertTrue(entries.containsKey("com/example/mod/ExampleMod.class"), "entrypoint musi zostać");
        assertTrue(entries.containsKey("com/example/mod/mixin/ExampleMixin.class"), "mixin musi zostać");
        assertFalse(entries.containsKey("com/example/mod/Helper.class"), "Helper powinien być przemianowany");
        assertFalse(entries.containsKey("com/example/mod/internal/Hidden.class"), "Hidden powinien być przemianowany");
        assertEquals(2, result.renamedCount());

        String fabricJson = new String(entries.get("fabric.mod.json"), StandardCharsets.UTF_8);
        assertTrue(fabricJson.contains("com.example.mod.ExampleMod::onInitialize"),
                "w 0.0.0 metadane nie są przepisywane");

        assertTrue(Files.exists(result.mappingFile()), "mapping.txt musi powstać");
        String mapping = Files.readString(result.mappingFile());
        assertTrue(mapping.contains("com.example.mod.Helper -> com.example.mod."));

        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{result.output().toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            Class<?> mod = Class.forName("com.example.mod.ExampleMod", true, loader);
            assertEquals("helper-ok", mod.getField("GREETING").get(null),
                    "referencje do przemianowanych klas muszą działać");
        }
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
        assertEquals(2, result.renamedCount());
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
        assertFalse(entries.containsKey("com/example/mod/Helper.class"));
        assertEquals(1, result.renamedCount());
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
        assertNotNull(compiler, "test wymaga JDK (kompilatora)");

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
            assertTrue(ok, "kompilacja fixture nie powiodła się");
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
