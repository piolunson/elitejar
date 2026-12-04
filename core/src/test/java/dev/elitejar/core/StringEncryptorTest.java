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
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StringEncryptorTest {

    private static final Pattern DECRYPTOR =
            Pattern.compile("([0-9a-f]{2}/)+[0-9a-f]{64}\\.class");

    private static final String A = "com/example/strings/TextsA";
    private static final String B = "com/example/strings/TextsB";
    private static final String C = "com/example/strings/TextsC";
    private static final String D = "com/example/strings/TextsD";
    private static final String E = "com/example/strings/TextsE";

    @TempDir
    Path tmp;

    @Test
    void everyDifficultyDecryptsAtRuntimeAndHidesTheText() throws Exception {
        Path jar = buildFixtureJar();

        for (StringLayer layer : List.of(StringLayer.LIGHT, StringLayer.STRONG,
                StringLayer.INSANE)) {
            ObfuscatorOptions options = options(jar, "strings-" + layer.name().toLowerCase());
            options.strings = layer;
            options.stringKey = KeyMode.SEPARATE;
            options.stringGroupSize = 2;

            ObfuscationResult result = Obfuscator.run(options);
            Map<String, byte[]> entries = readJar(result.output());

            try (URLClassLoader loader = loader(result)) {
                assertEquals("alpha-secret", invoke(loader, result, A, "value"),
                        layer + " must keep string values");
                assertEquals("beta-xy", invoke(loader, result, B, "value", "xy"),
                        layer + " must keep concatenated literals");
                assertEquals("gamma42", invoke(loader, result, C, "value"),
                        layer + " must keep concatenated numbers");
                assertEquals("delta:alpha-secret", invoke(loader, result, D, "value"),
                        layer + " must keep calls between renamed classes");
                assertEquals("echo-z", invoke(loader, result, E, "value", "z"),
                        layer + " must keep a concatenation used as a call argument");
            }

            assertPlaintextAbsent(entries, "alpha-secret");
            assertPlaintextAbsent(entries, "beta-");
            assertPlaintextAbsent(entries, "gamma");
            assertPlaintextAbsent(entries, "delta:");

            List<String> decryptors = decryptors(entries);
            assertEquals(3, decryptors.size(),
                    layer + " must create one decryptor per group of two files");
            assertNotEquals(packageOf(decryptors.get(0)), packageOf(decryptors.get(1)),
                    "each group must live in its own hashed package");
        }
    }

    @Test
    void everyKeyModeStillDecrypts() throws Exception {
        Path jar = buildFixtureJar();
        for (KeyMode mode : KeyMode.values()) {
            ObfuscatorOptions options = options(jar, "keys-" + mode.name().toLowerCase());
            options.strings = StringLayer.STRONG;
            options.stringKey = mode;
            options.stringGroupSize = 3;

            ObfuscationResult result = Obfuscator.run(options);
            try (URLClassLoader loader = loader(result)) {
                assertEquals("alpha-secret", invoke(loader, result, A, "value"),
                        "key mode " + mode + " must decrypt");
                assertEquals("delta:alpha-secret", invoke(loader, result, D, "value"),
                        "key mode " + mode + " must decrypt cross-class calls");
            }
            assertPlaintextAbsent(readJar(result.output()), "alpha-secret");
        }
    }

    @Test
    void seedModeReusesOneKeyWhileSeparateModeUsesOnePerGroup() throws Exception {
        Path jar = buildFixtureJar();

        ObfuscatorOptions shared = options(jar, "shared-keys");
        shared.strings = StringLayer.LIGHT;
        shared.math = MathLayer.OFF;
        shared.junk = JunkLayer.OFF;
        shared.stringKey = KeyMode.SEED;
        shared.stringGroupSize = 2;
        Map<String, byte[]> sharedJar = readJar(Obfuscator.run(shared).output());

        ObfuscatorOptions split = options(jar, "split-keys");
        split.strings = StringLayer.LIGHT;
        split.math = MathLayer.OFF;
        split.junk = JunkLayer.OFF;
        split.stringKey = KeyMode.SEPARATE;
        split.stringGroupSize = 2;
        Map<String, byte[]> splitJar = readJar(Obfuscator.run(split).output());

        List<String> sharedDecryptors = decryptors(sharedJar);
        List<String> splitDecryptors = decryptors(splitJar);
        assertEquals(3, sharedDecryptors.size());
        assertEquals(3, splitDecryptors.size());

        // Same key means the payloads follow the same arithmetic: same plaintext encoded in two
        // different groups gives the same Base64 body when the decryptor names are removed.
        assertTrue(sameKeyArithmetic(sharedJar, sharedDecryptors),
                "seed mode should reuse one key schedule");
        assertFalse(sameKeyArithmetic(splitJar, splitDecryptors),
                "separate mode should key every group differently");
    }

    @Test
    void groupsShareADecryptorButEachGroupHasItsOwnCopy() throws Exception {
        Path jar = buildFixtureJar();
        ObfuscatorOptions options = options(jar, "groups");
        options.strings = StringLayer.STRONG;
        options.stringKey = KeyMode.SEPARATE;
        options.stringGroupSize = 2;

        ObfuscationResult result = Obfuscator.run(options);
        Map<String, byte[]> entries = readJar(result.output());
        List<String> decryptors = decryptors(entries);
        assertEquals(3, decryptors.size());

        int referencing = 0;
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            if (DECRYPTOR.matcher(entry.getKey()).matches()) {
                continue;
            }
            int references = 0;
            for (String decryptor : decryptors) {
                if (contains(entry.getValue(), decryptor.getBytes(StandardCharsets.UTF_8))) {
                    references++;
                }
            }
            if (references > 0) {
                assertEquals(1, references,
                        entry.getKey() + " should call exactly one decryptor");
                referencing++;
            }
        }
        assertEquals(5, referencing, "every class with strings should call a decryptor");
    }

    @Test
    void worksTogetherWithLayerTwoClassNames() throws Exception {
        Path jar = buildFixtureJar();
        Map<String, byte[]> originals = readJar(jar);

        ObfuscatorOptions options = options(jar, "layer2-strings");
        options.layer = ClassLayer.LAYER_2;
        options.strings = StringLayer.INSANE;
        options.stringKey = KeyMode.NAME;
        options.stringGroupSize = 2;

        ObfuscationResult result = Obfuscator.run(options);
        assertTrue(result.mappings().get(A).endsWith(sha256Hex(originals.get(A + ".class"))),
                "layer 2 names must survive string encryption");

        try (URLClassLoader loader = loader(result)) {
            assertEquals("delta:alpha-secret", invoke(loader, result, D, "value"));
        }
        assertPlaintextAbsent(readJar(result.output()), "alpha-secret");
    }

    @Test
    void offKeepsStringsReadableAndAddsNoDecryptors() throws Exception {
        Path jar = buildFixtureJar();
        ObfuscatorOptions options = options(jar, "strings-off");
        options.strings = StringLayer.OFF;

        ObfuscationResult result = Obfuscator.run(options);
        Map<String, byte[]> entries = readJar(result.output());
        assertTrue(decryptors(entries).isEmpty(), "off must not add decryptors");

        StringBuilder all = new StringBuilder();
        for (byte[] bytes : entries.values()) {
            all.append(new String(bytes, StandardCharsets.ISO_8859_1));
        }
        assertTrue(all.toString().contains("alpha-secret"),
                "off must leave the original text in the jar");
    }

    // ------------------------------------------------------------------ helpers

    private ObfuscatorOptions options(Path jar, String name) {
        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = jar;
        options.output = tmp.resolve(name + ".jar");
        return options;
    }

    private URLClassLoader loader(ObfuscationResult result) throws IOException {
        return new URLClassLoader(new URL[]{result.output().toUri().toURL()},
                ClassLoader.getPlatformClassLoader());
    }

    private Object invoke(URLClassLoader loader, ObfuscationResult result, String original,
                          String method, Object... arguments) throws Exception {
        String mapped = result.mappings().get(original);
        assertNotNull(mapped, original + " should be renamed");
        Class<?> type = Class.forName(mapped.replace('/', '.'), true, loader);
        Class<?>[] types = new Class<?>[arguments.length];
        for (int i = 0; i < arguments.length; i++) {
            types[i] = arguments[i].getClass();
        }
        return type.getMethod(method, types).invoke(null, arguments);
    }

    private static List<String> decryptors(Map<String, byte[]> entries) {
        List<String> names = new ArrayList<>();
        for (String name : entries.keySet()) {
            if (DECRYPTOR.matcher(name).matches()) {
                names.add(name.substring(0, name.length() - ".class".length()));
            }
        }
        Collections.sort(names);
        return names;
    }

    private static String packageOf(String internalName) {
        int slash = internalName.lastIndexOf('/');
        return slash < 0 ? "" : internalName.substring(0, slash);
    }

    private static boolean sameKeyArithmetic(Map<String, byte[]> entries, List<String> decryptors) {
        Integer first = keyConstant(entries.get(decryptors.get(0) + ".class"));
        Integer second = keyConstant(entries.get(decryptors.get(1) + ".class"));
        return first != null && first.equals(second);
    }

    /** First integer constant of a decryptor, which is the {@code light} XOR key. */
    private static Integer keyConstant(byte[] bytes) {
        Integer[] found = {null};
        new org.objectweb.asm.ClassReader(bytes).accept(
                new org.objectweb.asm.ClassVisitor(org.objectweb.asm.Opcodes.ASM9) {
                    @Override
                    public org.objectweb.asm.MethodVisitor visitMethod(int access, String name,
                                                                      String descriptor,
                                                                      String signature,
                                                                      String[] exceptions) {
                        return new org.objectweb.asm.MethodVisitor(org.objectweb.asm.Opcodes.ASM9) {
                            @Override
                            public void visitLdcInsn(Object value) {
                                if (found[0] == null && value instanceof Integer number) {
                                    found[0] = number;
                                }
                            }
                        };
                    }
                }, 0);
        return found[0];
    }

    private static void assertPlaintextAbsent(Map<String, byte[]> entries, String plaintext) {
        byte[] needle = plaintext.getBytes(StandardCharsets.UTF_8);
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            assertFalse(contains(entry.getValue(), needle),
                    entry.getKey() + " still contains the readable text " + plaintext);
        }
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        if (needle.length == 0 || haystack.length < needle.length) {
            return false;
        }
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static String sha256Hex(byte[] content) throws Exception {
        byte[] bytes = java.security.MessageDigest.getInstance("SHA-256").digest(content);
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    private Path buildFixtureJar() throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("com/example/strings/TextsA.java", """
                package com.example.strings;

                public final class TextsA {
                    public static String value() {
                        return "alpha-secret";
                    }
                }
                """);
        sources.put("com/example/strings/TextsB.java", """
                package com.example.strings;

                public final class TextsB {
                    public static String value(String who) {
                        return "beta-" + who;
                    }
                }
                """);
        sources.put("com/example/strings/TextsC.java", """
                package com.example.strings;

                public final class TextsC {
                    public static String value() {
                        return "gamma" + 42;
                    }
                }
                """);
        sources.put("com/example/strings/TextsD.java", """
                package com.example.strings;

                public final class TextsD {
                    public static String value() {
                        return "delta:" + TextsA.value();
                    }
                }
                """);
        sources.put("com/example/strings/TextsE.java", """
                package com.example.strings;

                public final class TextsE {
                    public static String value(String who) {
                        System.out.println("log-" + who);
                        return "echo-" + who;
                    }
                }
                """);

        Path classesDir = tmp.resolve("classes-" + System.nanoTime());
        compile(sources, classesDir);

        Path jar = tmp.resolve("strings-" + System.nanoTime() + ".jar");
        List<String> names = new ArrayList<>();
        try (var walk = Files.walk(classesDir)) {
            for (Path path : walk.filter(Files::isRegularFile).toList()) {
                names.add(classesDir.relativize(path).toString().replace(File.separatorChar, '/'));
            }
        }
        Collections.sort(names);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(Files.readAllBytes(classesDir.resolve(name)));
                zip.closeEntry();
            }
        }
        return jar;
    }

    private void compile(Map<String, String> sources, Path classesDir) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "tests require a JDK compiler");

        Path srcDir = tmp.resolve("src-" + System.nanoTime());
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
                    entries.put(entry.getName(), in.readAllBytes());
                }
            }
        }
        return entries;
    }
}
