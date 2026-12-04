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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JunkEncryptorTest {

    private static final String BOX = "com/example/junk/JunkBox";
    private static final int METHODS_WITH_CODE = 7;

    @TempDir
    Path tmp;

    @Test
    void everyStrengthKeepsBehaviour() throws Exception {
        Path jar = buildFixtureJar();
        int offPops = pops(jar);

        for (JunkLayer layer : List.of(JunkLayer.LIGHT, JunkLayer.STRONG,
                JunkLayer.INSANE)) {
            ObfuscatorOptions options = options(jar, "junk-" + layer.name().toLowerCase());
            options.layer = ClassLayer.OFF;
            options.strings = StringLayer.OFF;
            options.math = MathLayer.OFF;
            options.junk = layer;

            ObfuscationResult result = Obfuscator.run(options);
            try (URLClassLoader loader = loader(result)) {
                Class<?> type = renamed(loader, result);
                Object box = type.getConstructor(int.class).newInstance(40);
                assertEquals(45, type.getMethod("add", int.class).invoke(box, 5),
                        layer + " must keep instance state");
                assertEquals(12, type.getMethod("loop", int.class).invoke(null, 4),
                        layer + " must keep loops");
                assertEquals(-1, type.getMethod("guard", int.class).invoke(null, 0),
                        layer + " must keep try/catch");
                assertEquals(20, type.getMethod("pick", int.class).invoke(null, 2),
                        layer + " must keep switches");
                assertEquals("junk-x", type.getMethod("label", String.class)
                        .invoke(null, "x"), layer + " must keep string concatenation");
                assertEquals(13L, type.getMethod("big", long.class)
                        .invoke(null, 2L), layer + " must keep long arithmetic");
            }

            int added = pops(result) - offPops;
            assertEquals(layer.blocksPerMethod() * METHODS_WITH_CODE, added,
                    layer + " must add exactly one pop per junk block");
        }
    }

    @Test
    void offAddsNothing() throws Exception {
        Path jar = buildFixtureJar();
        ObfuscatorOptions options = options(jar, "junk-off");
        options.layer = ClassLayer.OFF;
        options.strings = StringLayer.OFF;
        options.math = MathLayer.OFF;
        options.junk = JunkLayer.OFF;

        ObfuscationResult result = Obfuscator.run(options);
        assertEquals(pops(jar), pops(result),
                "off must not add a single junk instruction");
        try (URLClassLoader loader = loader(result)) {
            Class<?> type = renamed(loader, result);
            Object box = type.getConstructor(int.class).newInstance(40);
            assertEquals(45, type.getMethod("add", int.class).invoke(box, 5));
        }
    }

    @Test
    void preJavaFiveClassFilesAreSkipped() throws Exception {
        byte[] old = oldVersionClass(48);
        Map<String, byte[]> classes = new LinkedHashMap<>();
        classes.put("com/example/junk/Old.class", old);

        ObfuscatorOptions options = new ObfuscatorOptions();
        options.seed = 3L;
        JunkEncryptor.Stats stats = JunkEncryptor.run(classes, options, JunkLayer.INSANE);

        assertEquals(0, stats.blocks, "a pre-Java-5 class must not get junk code");
        assertEquals(1, stats.skipped, "the skipped class must be reported");
        assertTrue(java.util.Arrays.equals(old, classes.get("com/example/junk/Old.class")),
                "the old class bytes must stay untouched");
    }

    @Test
    void worksTogetherWithStringsMathAndLayerTwo() throws Exception {
        Path jar = buildFixtureJar();
        ObfuscatorOptions options = options(jar, "junk-all");
        options.layer = ClassLayer.LAYER_2;
        options.strings = StringLayer.INSANE;
        options.stringKey = KeyMode.NAME;
        options.stringGroupSize = 2;
        options.math = MathLayer.INSANE;
        options.junk = JunkLayer.INSANE;

        ObfuscationResult result = Obfuscator.run(options);
        try (URLClassLoader loader = loader(result)) {
            Class<?> type = renamed(loader, result);
            assertEquals(45, type.getMethod("add", int.class)
                    .invoke(type.getConstructor(int.class).newInstance(40), 5));
            assertEquals("junk-y", type.getMethod("label", String.class).invoke(null, "y"));
        }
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

    private Class<?> renamed(URLClassLoader loader, ObfuscationResult result) throws Exception {
        String mapped = result.mappings().get(BOX);
        assertNotNull(mapped, BOX + " should be renamed");
        return Class.forName(mapped.replace('/', '.'), true, loader);
    }

    /** Counts POP and POP2 instructions in the fixture class. */
    private int pops(byte[] bytes) {
        int[] count = {0};
        new org.objectweb.asm.ClassReader(bytes).accept(
                new org.objectweb.asm.ClassVisitor(org.objectweb.asm.Opcodes.ASM9) {
                    @Override
                    public org.objectweb.asm.MethodVisitor visitMethod(int access, String name,
                                                                      String descriptor,
                                                                      String signature,
                                                                      String[] exceptions) {
                        return new org.objectweb.asm.MethodVisitor(org.objectweb.asm.Opcodes.ASM9) {
                            @Override
                            public void visitInsn(int opcode) {
                                if (opcode == org.objectweb.asm.Opcodes.POP
                                        || opcode == org.objectweb.asm.Opcodes.POP2) {
                                    count[0]++;
                                }
                            }
                        };
                    }
                }, 0);
        return count[0];
    }

    private int pops(Path jar) throws IOException {
        Map<String, byte[]> entries = readJar(jar);
        byte[] bytes = entries.get(BOX + ".class");
        assertNotNull(bytes, "missing " + BOX + " in " + jar + ": " + entries.keySet());
        return pops(bytes);
    }

    private int pops(ObfuscationResult result) throws IOException {
        String mapped = result.mappings().get(BOX);
        assertNotNull(mapped, BOX + " should be renamed");
        byte[] bytes = readJar(result.output()).get(mapped + ".class");
        assertNotNull(bytes, "missing " + mapped + " in " + result.output());
        return pops(bytes);
    }

    private Path buildFixtureJar() throws IOException {
        Path classesDir = tmp.resolve("classes-" + System.nanoTime());
        Path srcDir = tmp.resolve("src-" + System.nanoTime());
        Path file = srcDir.resolve("com/example/junk/JunkBox.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
                package com.example.junk;

                public final class JunkBox {
                    private final int base;

                    public JunkBox(int base) {
                        this.base = base;
                    }

                    public int add(int value) {
                        return base + value;
                    }

                    public static int loop(int limit) {
                        int total = 0;
                        for (int i = 0; i < limit; i++) {
                            total += i * 2;
                        }
                        return total;
                    }

                    public static int guard(int a) {
                        try {
                            return 100 / a;
                        } catch (ArithmeticException e) {
                            return -1;
                        }
                    }

                    public static int pick(int a) {
                        switch (a) {
                            case 1:
                                return 10;
                            case 2:
                                return 20;
                            default:
                                return 0;
                        }
                    }

                    public static String label(String who) {
                        return "junk-" + who;
                    }

                    public static long big(long a) {
                        return a * 3L + 7L;
                    }
                }
                """);
        Files.createDirectories(classesDir);

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "tests require a JDK compiler");
        try (StandardJavaFileManager fileManager =
                     compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            List<String> compileOptions = List.of("-d", classesDir.toString(), "-proc:none",
                    "--release", "21");
            boolean ok = compiler.getTask(null, fileManager, null, compileOptions, null,
                    fileManager.getJavaFileObjects(file.toFile())).call();
            assertTrue(ok, "fixture compilation failed");
        }

        Path jar = tmp.resolve("junk-" + System.nanoTime() + ".jar");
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

    private byte[] oldVersionClass(int major) throws IOException {
        Path classesDir = tmp.resolve("old-classes-" + System.nanoTime());
        Path srcDir = tmp.resolve("old-src-" + System.nanoTime());
        Path file = srcDir.resolve("com/example/junk/Old.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
                package com.example.junk;

                public final class Old {
                    public static int value() {
                        return 77;
                    }
                }
                """);
        Files.createDirectories(classesDir);

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "tests require a JDK compiler");
        try (StandardJavaFileManager fileManager =
                     compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            List<String> compileOptions = List.of("-d", classesDir.toString(), "-proc:none",
                    "--release", "8");
            boolean ok = compiler.getTask(null, fileManager, null, compileOptions, null,
                    fileManager.getJavaFileObjects(file.toFile())).call();
            assertTrue(ok, "old fixture compilation failed");
        }

        byte[] bytes = Files.readAllBytes(classesDir.resolve("com/example/junk/Old.class"));
        byte[] copy = bytes.clone();
        copy[6] = (byte) (major >>> 8);
        copy[7] = (byte) major;
        return copy;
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
