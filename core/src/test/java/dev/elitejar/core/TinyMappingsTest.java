package dev.elitejar.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TinyMappingsTest {

    private static final String TINY = ""
            + "tiny\t2\t0\tofficial\tintermediary\tnamed\n"
            + "c\tcqf\tnbq\tnet/minecraft/class_310\n"
            + "\tm\t()Lcqf;\tmethod_1551\t()Lnbq;\tmethod_1551\t"
            + "()Lnet/minecraft/class_310;\tmethod_1551\n"
            + "\tf\tLcqf;\tfield_1724\tLnbq;\tfield_1724\t"
            + "Lnet/minecraft/class_310;\tfield_1724\n"
            + "c\tbcd\tnbz\tnet/minecraft/class_1657\n"
            + "\tm\t()V\tmethod_1234\t()V\tmethod_1234\t()V\tmethod_1234\n";

    @TempDir
    Path tmp;

    @Test
    void readsEveryNamespace() {
        TinyMappings mappings = TinyMappings.parse(TINY, "test.tiny");

        assertEquals(2, mappings.classCount());
        assertEquals(2, mappings.methodCount());
        assertEquals(1, mappings.fieldCount());
        assertEquals(List.of("official", "intermediary", "named"), mappings.namespaces());

        assertTrue(mappings.knows("cqf"));
        assertTrue(mappings.knows("nbq"));
        assertTrue(mappings.knows("net/minecraft/class_310"));
        assertFalse(mappings.knows("com/example/Mod"));

        assertEquals("net.minecraft.class_310", mappings.namedClass("cqf"));
        assertEquals("net.minecraft.class_310", mappings.namedClass("net/minecraft/class_310"));
        assertNull(mappings.namedClass("com/example/Mod"));

        assertTrue(mappings.knowsMethod("nbq", "method_1551", "()Lnbq;"));
        assertTrue(mappings.knowsMethod("net/minecraft/class_310", "method_1551",
                "()Lnet/minecraft/class_310;"));
        assertFalse(mappings.knowsMethod("nbq", "tick", "()V"));

        assertTrue(mappings.knowsField("cqf", "field_1724", "Lcqf;"));
        assertFalse(mappings.knowsField("cqf", "field_1724", "Lbcd;"));
    }

    @Test
    void loadsFromAYarnV2Jar() throws Exception {
        Path jar = tmp.resolve("yarn-1.21.11-v2.jar");
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("mappings/mappings.tiny", TINY);
        entries.put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n");
        writeZip(jar, entries);

        TinyMappings mappings = TinyMappings.load(jar);

        assertEquals("yarn-1.21.11-v2.jar", mappings.source());
        assertEquals(2, mappings.classCount());
        assertEquals("net.minecraft.class_310", mappings.namedClass("nbq"));
    }

    @Test
    void loadsFromAPlainTinyFile() throws Exception {
        Path file = tmp.resolve("mappings.tiny");
        Files.writeString(file, TINY, StandardCharsets.UTF_8);

        assertEquals(2, TinyMappings.load(file).classCount());
    }

    @Test
    void rejectsOtherFormats() {
        IllegalArgumentException v1 = assertThrows(IllegalArgumentException.class,
                () -> TinyMappings.parse("v1\tintermediary\tnamed\n", "v1.tiny"));
        assertTrue(v1.getMessage().contains("Tiny v1"), v1.getMessage());

        IllegalArgumentException other = assertThrows(IllegalArgumentException.class,
                () -> TinyMappings.parse("net.minecraft.Foo -> a\n", "proguard.txt"));
        assertTrue(other.getMessage().contains("not a Tiny"), other.getMessage());

        IllegalArgumentException missing = assertThrows(IllegalArgumentException.class,
                () -> TinyMappings.load(tmp.resolve("nope.jar")));
        assertTrue(missing.getMessage().contains("no such mappings"), missing.getMessage());
    }

    @Test
    void mappedClassesAndTheirMembersKeepTheirNames() throws Exception {
        Path jar = buildFixtureJar();
        Path mappingsFile = tmp.resolve("mappings.tiny");
        Files.writeString(mappingsFile, ""
                + "tiny\t2\t0\tofficial\tintermediary\tnamed\n"
                + "c\tcom/example/yarnmod/Helper\tcom/example/yarnmod/Helper\t"
                + "com/example/mapped/Helper\n"
                + "\tm\t()Ljava/lang/String;\tsecret\t()Ljava/lang/String;\tsecret\t"
                + "()Ljava/lang/String;\tsecret\n", StandardCharsets.UTF_8);

        List<String> log = new ArrayList<>();
        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = jar;
        options.output = tmp.resolve("yarn-obf.jar");
        options.methods = MemberLayer.SAFE;
        options.yarn = mappingsFile;
        options.verbose = true;
        options.log = log::add;

        ObfuscationResult result = Obfuscator.run(options);

        Map<String, byte[]> entries = readJar(result.output());
        assertTrue(entries.containsKey("com/example/yarnmod/Helper.class"),
                "a class known to the mappings keeps its name");
        assertFalse(entries.containsKey("com/example/yarnmod/Core.class"),
                "classes the mappings do not know are still renamed");
        assertTrue(entries.containsKey(result.mappings().get("com/example/yarnmod/Core") + ".class"));

        String mapping = Files.readString(result.mappingFile());
        assertTrue(mapping.startsWith("# elitejar mapping"), mapping);
        assertTrue(mapping.contains("# yarn: mappings.tiny (official, intermediary, named)"),
                "the mapping file records the mappings it used:\n" + mapping);
        assertTrue(mapping.contains("# yarn com.example.yarnmod.Helper -> com.example.mapped.Helper"),
                "the readable Yarn name is noted:\n" + mapping);
        assertTrue(mapping.contains("com.example.yarnmod.Core -> "),
                "renamed classes are still listed:\n" + mapping);

        assertTrue(log.stream().anyMatch(line -> line.startsWith("yarn: 1 classes, 1 methods")),
                "the log summarises the mappings: " + log);
        assertTrue(log.stream().anyMatch(line -> line.contains("1 jar classes recognised")), log.toString());
        assertTrue(log.stream().anyMatch(line -> line.contains("yarn mapping com.example.mapped.Helper")),
                "the keep reason names the mapping: " + log);

        try (java.net.URLClassLoader loader = new java.net.URLClassLoader(
                new java.net.URL[]{result.output().toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            Class<?> helper = Class.forName("com.example.yarnmod.Helper", true, loader);
            assertTrue(hasDeclaredMethod(helper, "secret"),
                    "a member the mappings declare keeps its name");
        }
    }

    @Test
    void unreadableMappingsStopTheRun() throws Exception {
        Path jar = buildFixtureJar();
        Path bogus = tmp.resolve("bogus.txt");
        Files.writeString(bogus, "not a mapping\n", StandardCharsets.UTF_8);

        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = jar;
        options.yarn = bogus;

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Obfuscator.run(options));
        assertTrue(error.getMessage().contains("not a Tiny"), error.getMessage());
    }

    private Path buildFixtureJar() throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("com/example/yarnmod/Core.java", ""
                + "package com.example.yarnmod;\n"
                + "public class Core {\n"
                + "    public static String hello() { return Helper.value(); }\n"
                + "}\n");
        sources.put("com/example/yarnmod/Helper.java", ""
                + "package com.example.yarnmod;\n"
                + "public class Helper {\n"
                + "    private static String secret() { return \"ok\"; }\n"
                + "    public static String value() { return secret(); }\n"
                + "}\n");

        Path classesDir = tmp.resolve("yarn-classes");
        compile(sources, classesDir);

        Path jar = tmp.resolve("yarnmod.jar");
        List<String> names = new ArrayList<>();
        try (var walk = Files.walk(classesDir)) {
            for (Path path : walk.filter(Files::isRegularFile).sorted().toList()) {
                names.add(classesDir.relativize(path).toString().replace(File.separatorChar, '/'));
            }
        }
        writeZipBytes(jar, classesDir, names);
        return jar;
    }

    private void writeZipBytes(Path jar, Path classesDir, java.util.Collection<String> names)
            throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(Files.readAllBytes(classesDir.resolve(name)));
                zip.closeEntry();
            }
        }
    }

    private void writeZip(Path jar, Map<String, String> entries) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }

    private void compile(Map<String, String> sources, Path classesDir) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "tests require a JDK compiler");

        Path srcDir = tmp.resolve("yarn-src");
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
            List<String> options = List.of("-d", classesDir.toString(), "-proc:none",
                    "--release", "21");
            boolean ok = compiler.getTask(null, fileManager, null, options, null,
                    fileManager.getJavaFileObjectsFromFiles(files)).call();
            assertTrue(ok, "fixture compilation failed");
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
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    in.transferTo(out);
                    entries.put(entry.getName(), out.toByteArray());
                }
            }
        }
        return entries;
    }

    private static boolean hasDeclaredMethod(Class<?> owner, String name) {
        for (java.lang.reflect.Method method : owner.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }
}
