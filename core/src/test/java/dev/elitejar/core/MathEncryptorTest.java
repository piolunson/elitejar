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

class MathEncryptorTest {

    private static final String NUMBERS = "com/example/math/Numbers";

    @TempDir
    Path tmp;

    @Test
    void everyDifficultyKeepsEveryNumericValue() throws Exception {
        Path jar = buildFixtureJar();

        for (MathLayer layer : List.of(MathLayer.LIGHT, MathLayer.STRONG, MathLayer.INSANE)) {
            ObfuscatorOptions options = options(jar, "math-" + layer.name().toLowerCase());
            options.strings = StringLayer.OFF;
            options.math = layer;

            ObfuscationResult result = Obfuscator.run(options);
            try (URLClassLoader loader = loader(result)) {
                assertEquals(7, invoke(loader, result, "small"),
                        layer + " must keep a small int");
                assertEquals(-123456, invoke(loader, result, "negative"),
                        layer + " must keep a negative int");
                assertEquals(Integer.MIN_VALUE, invoke(loader, result, "minValue"),
                        layer + " must keep Integer.MIN_VALUE");
                assertEquals(9_876_543_210L, invoke(loader, result, "big"),
                        layer + " must keep a long");
                assertEquals(Long.MIN_VALUE, invoke(loader, result, "longMin"),
                        layer + " must keep Long.MIN_VALUE");
                assertEquals(0, invoke(loader, result, "zero"),
                        layer + " must keep zero");
                assertEquals(1, invoke(loader, result, "one"),
                        layer + " must keep one");
                assertEquals(31 + 7 - 4, invoke(loader, result, "arithmetic", 1),
                        layer + " must keep expressions around limits");
                assertEquals(6, invoke(loader, result, "array"),
                        layer + " must keep array sizes");
                assertEquals(true, invoke(loader, result, "compare", 42),
                        layer + " must keep comparison constants");
                assertEquals(false, invoke(loader, result, "compare", 41),
                        layer + " must keep comparison constants");
                assertEquals(32, invoke(loader, result, "loop"),
                        layer + " must keep loop bounds and frames");
                assertEquals(107, invoke(loader, result, "guard", 1),
                        layer + " must keep exception-table frames");
                assertEquals(-1, invoke(loader, result, "guard", 0),
                        layer + " must keep the catch path");
                assertEquals(70, invoke(loader, result, "pick", 7),
                        layer + " must keep switch cases");
                assertEquals(30, invoke(loader, result, "pick", 3),
                        layer + " must keep switch cases");
                assertEquals(0, invoke(loader, result, "pick", 9),
                        layer + " must keep the switch default");
                assertEquals(48L, invoke(loader, result, "mixed", 42L),
                        layer + " must keep long arithmetic");
            }
        }
    }

    @Test
    void offLeavesNumbersAndBytecodeAlone() throws Exception {
        Path jar = buildFixtureJar();

        ObfuscatorOptions plain = options(jar, "math-off");
        plain.strings = StringLayer.OFF;
        plain.math = MathLayer.OFF;
        ObfuscationResult offResult = Obfuscator.run(plain);

        try (URLClassLoader loader = loader(offResult)) {
            assertEquals(7, invoke(loader, offResult, "small"));
            assertEquals(9_876_543_210L, invoke(loader, offResult, "big"));
        }

        String offName = offResult.mappings().get(NUMBERS) + ".class";
        int offPushes = numericPushes(readJar(offResult.output()).get(offName));

        ObfuscatorOptions on = options(jar, "math-on");
        on.strings = StringLayer.OFF;
        on.math = MathLayer.INSANE;
        ObfuscationResult onResult = Obfuscator.run(on);
        String onName = onResult.mappings().get(NUMBERS) + ".class";
        int onPushes = numericPushes(readJar(onResult.output()).get(onName));

        assertTrue(onPushes > offPushes,
                "math encryption must add numeric operands instead of single constants");
    }

    @Test
    void worksTogetherWithStringsAndLayerTwo() throws Exception {
        Path jar = buildFixtureJar();

        ObfuscatorOptions options = options(jar, "math-all");
        options.layer = ClassLayer.LAYER_2;
        options.strings = StringLayer.INSANE;
        options.stringKey = KeyMode.NAME;
        options.stringGroupSize = 2;
        options.math = MathLayer.INSANE;

        ObfuscationResult result = Obfuscator.run(options);
        try (URLClassLoader loader = loader(result)) {
            assertEquals(7, invoke(loader, result, "small"));
            assertEquals(48L, invoke(loader, result, "mixed", 42L));
            assertEquals("value-42", invoke(loader, result, "label", 42));
        }
    }

    @Test
    void seedMakesTheOutputReproducible() throws Exception {
        Path jar = buildFixtureJar();

        ObfuscatorOptions first = options(jar, "math-seed-a");
        first.strings = StringLayer.OFF;
        first.math = MathLayer.INSANE;
        first.seed = 1234L;

        ObfuscatorOptions second = options(jar, "math-seed-b");
        second.strings = StringLayer.OFF;
        second.math = MathLayer.INSANE;
        second.seed = 1234L;

        ObfuscationResult firstRun = Obfuscator.run(first);
        ObfuscationResult secondRun = Obfuscator.run(second);
        String firstName = firstRun.mappings().get(NUMBERS) + ".class";
        String secondName = secondRun.mappings().get(NUMBERS) + ".class";
        byte[] a = readJar(firstRun.output()).get(firstName);
        byte[] b = readJar(secondRun.output()).get(secondName);
        assertTrue(java.util.Arrays.equals(a, b),
                "the same seed must produce the same math expressions");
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

    private Object invoke(URLClassLoader loader, ObfuscationResult result, String method,
                          Object... arguments) throws Exception {
        String mapped = result.mappings().get(NUMBERS);
        assertNotNull(mapped, NUMBERS + " should be renamed");
        Class<?> type = Class.forName(mapped.replace('/', '.'), true, loader);
        Class<?>[] types = new Class<?>[arguments.length];
        for (int i = 0; i < arguments.length; i++) {
            types[i] = arguments[i] instanceof Integer ? int.class
                    : arguments[i] instanceof Long ? long.class
                    : arguments[i].getClass();
        }
        return type.getMethod(method, types).invoke(null, arguments);
    }

    /** Counts instructions that push a numeric constant. */
    private static int numericPushes(byte[] bytes) {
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
                                if (opcode >= org.objectweb.asm.Opcodes.ICONST_M1
                                        && opcode <= org.objectweb.asm.Opcodes.LCONST_1) {
                                    count[0]++;
                                }
                            }

                            @Override
                            public void visitIntInsn(int opcode, int operand) {
                                if (opcode == org.objectweb.asm.Opcodes.BIPUSH
                                        || opcode == org.objectweb.asm.Opcodes.SIPUSH) {
                                    count[0]++;
                                }
                            }

                            @Override
                            public void visitLdcInsn(Object value) {
                                if (value instanceof Integer || value instanceof Long) {
                                    count[0]++;
                                }
                            }
                        };
                    }
                }, 0);
        return count[0];
    }

    private Path buildFixtureJar() throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("com/example/math/Numbers.java", """
                package com.example.math;

                public final class Numbers {
                    public static int small() {
                        return 7;
                    }

                    public static int negative() {
                        return -123456;
                    }

                    public static int minValue() {
                        return Integer.MIN_VALUE;
                    }

                    public static long big() {
                        return 9_876_543_210L;
                    }

                    public static long longMin() {
                        return Long.MIN_VALUE;
                    }

                    public static int zero() {
                        return 0;
                    }

                    public static int one() {
                        return 1;
                    }

                    public static int arithmetic(int a) {
                        return a * 31 + 7 - (a << 2);
                    }

                    public static int array() {
                        int[] values = new int[3];
                        return values.length + 3;
                    }

                    public static boolean compare(int a) {
                        return a == 42;
                    }

                    public static int loop() {
                        int total = 0;
                        for (int i = 0; i < 5; i++) {
                            total += i * 3;
                        }
                        return total + 2;
                    }

                    public static int guard(int a) {
                        try {
                            return 100 / a + 7;
                        } catch (ArithmeticException e) {
                            return -1;
                        }
                    }

                    public static int pick(int a) {
                        switch (a) {
                            case 3:
                                return 30;
                            case 7:
                                return 70;
                            default:
                                return 0;
                        }
                    }

                    public static long mixed(long a) {
                        return a / 7L + 42L;
                    }

                    public static String label(int a) {
                        return "value-" + a;
                    }
                }
                """);

        Path classesDir = tmp.resolve("classes-" + System.nanoTime());
        compile(sources, classesDir);

        Path jar = tmp.resolve("math-" + System.nanoTime() + ".jar");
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
