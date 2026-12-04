package dev.elitejar.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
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

class MemberRenamerTest {

    @TempDir
    Path tmp;

    @Test
    void renamesMethodsAndKeepsBehaviour() throws Exception {
        ObfuscatorOptions options = options();
        options.methods = MemberLayer.FULL;

        ObfuscationResult result = Obfuscator.run(options);
        Map<String, byte[]> entries = readJar(result.output());

        try (URLClassLoader loader = loader(result)) {
            Class<?> entry = Class.forName("com.example.mem.Entry", true, loader);
            assertEquals("w7|child|4|child", entry.getMethod("run").invoke(null),
                    "renamed methods must still be called and dispatched correctly");

            Class<?> worker = Class.forName(dotted(result, "com/example/mem/Worker"), true, loader);
            assertFalse(hasMethod(worker, "work"), "public method of a fully in-jar class is renamed");
            assertFalse(hasMethod(worker, "prefix"), "private method is renamed");
            assertTrue(hasMethod(worker, "toString"), "Object methods keep their names");
        }

        String mapping = Files.readString(result.mappingFile());
        assertTrue(mapping.contains("  method "), "mapping.txt must record member renames:\n" + mapping);
        assertTrue(entries.containsKey(result.mappings().get("com/example/mem/Worker") + ".class"));
    }

    @Test
    void overrideGroupInsideTheJarIsRenamedTogether() throws Exception {
        ObfuscatorOptions options = options();
        options.methods = MemberLayer.FULL;

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> base = Class.forName(dotted(result, "com/example/mem/Base"), true, loader);
            Class<?> child = Class.forName(dotted(result, "com/example/mem/Child"), true, loader);
            String baseName = declaredStringMethod(base);
            assertNotNull(baseName, "Base.describe must still exist under some name");
            assertFalse("describe".equals(baseName), "the whole override group is renamed");
            assertTrue(hasMethod(child, baseName),
                    "Base and Child must share the new name, otherwise dispatch breaks");

            Class<?> entry = Class.forName("com.example.mem.Entry", true, loader);
            assertEquals("child", entry.getMethod("dispatch").invoke(null),
                    "virtual dispatch through the supertype must reach Child");
        }
    }

    @Test
    void safeModeOnlyRenamesPrivateMethods() throws Exception {
        ObfuscatorOptions options = options();
        options.methods = MemberLayer.SAFE;

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> worker = Class.forName(dotted(result, "com/example/mem/Worker"), true, loader);
            assertTrue(hasMethod(worker, "work"), "safe mode leaves non-private methods alone");
            assertFalse(hasMethod(worker, "prefix"), "safe mode still renames private methods");
        }
    }

    @Test
    void keepsMixinEntrypointAndAccessWidenerMembers() throws Exception {
        ObfuscatorOptions options = options();
        options.methods = MemberLayer.FULL;
        options.fields = MemberLayer.FULL;

        ObfuscationResult result = Obfuscator.run(options);
        String mapping = Files.readString(result.mappingFile());

        assertFalse(mapping.contains("FakeMixin"), "mixin members must not be renamed:\n" + mapping);
        assertFalse(mapping.contains("  method state"),
                "access widener methods keep their names: state");

        try (URLClassLoader loader = loader(result)) {
            Class<?> mixin = Class.forName("com.example.mem.FakeMixin", true, loader);
            assertTrue(hasMethod(mixin, "injected"));
            Class<?> items = Class.forName(dotted(result, "com/example/mem/Items"), true, loader);
            assertTrue(hasField(items, "label"), "access widener fields keep their names");
        }
    }

    @Test
    void keepsNonPrivateMethodsOfClassesWithExternalSupertypes() throws Exception {
        ObfuscatorOptions options = options();
        options.methods = MemberLayer.FULL;
        options.fields = MemberLayer.FULL;

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> legacy = Class.forName(dotted(result, "com/example/mem/Legacy"), true, loader);
            assertTrue(hasMethod(legacy, "custom"),
                    "a class extending ArrayList cannot rename a public method safely");
            assertFalse(hasField(legacy, "marker"), "private fields are still renamed");
        }
    }

    @Test
    void renamesFieldsAndKeepsBehaviour() throws Exception {
        ObfuscatorOptions options = options();
        options.fields = MemberLayer.FULL;

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> entry = Class.forName("com.example.mem.Entry", true, loader);
            assertEquals("2|items|note|RED", entry.getMethod("fields").invoke(null),
                    "field values and enum constants must survive the rename");

            Class<?> items = Class.forName(dotted(result, "com/example/mem/Items"), true, loader);
            assertTrue(hasField(items, "label"), "access widener fields keep their names");
            assertFalse(hasField(items, "note"), "ordinary fields are renamed");
            assertFalse(hasField(items, "count"), "private fields are renamed in full mode");
        }
    }

    @Test
    void fieldSafeModeOnlyRenamesPrivateFields() throws Exception {
        ObfuscatorOptions options = options();
        options.fields = MemberLayer.SAFE;

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> items = Class.forName(dotted(result, "com/example/mem/Items"), true, loader);
            assertTrue(hasField(items, "note"), "safe mode keeps non-private fields");
            assertFalse(hasField(items, "count"), "safe mode still renames private fields");
        }
    }

    @Test
    void enumStageRenamesConstantsAndKeepsRuntimeNames() throws Exception {
        ObfuscatorOptions options = options();
        options.enums = EnumLayer.FULL;

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> kind = Class.forName(dotted(result, "com/example/mem/Items$Kind"),
                    true, loader);
            assertFalse(hasField(kind, "RED"), "enum constant fields are renamed");
            assertFalse(hasField(kind, "BLUE"));
            assertEquals(2, kind.getEnumConstants().length);
            assertEquals("RED", ((Enum<?>) kind.getEnumConstants()[0]).name(),
                    "name() must keep returning the original constant name");
            assertEquals("RED", ((Enum<?>) kind.getMethod("valueOf", String.class)
                    .invoke(null, "RED")).name(), "valueOf must keep working");

            Class<?> entry = Class.forName("com.example.mem.Entry", true, loader);
            assertEquals("2|items|note|RED", entry.getMethod("fields").invoke(null),
                    "constant access and enum behaviour must survive the rename");
        }

        String mapping = Files.readString(result.mappingFile());
        assertTrue(mapping.contains("  field RED Lcom/example/mem/Items$Kind; -> "),
                "mapping.txt must record enum constant renames:\n" + mapping);
    }

    @Test
    void enumSafeOnlyRenamesConstantsOfRenamedEnums() throws Exception {
        ObfuscatorOptions options = options();
        options.enums = EnumLayer.SAFE;
        options.keepPatterns.add("com.example.mem.Items$Kind");

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> kind = Class.forName("com.example.mem.Items$Kind", true, loader);
            assertTrue(hasField(kind, "RED"), "safe skips constants of a kept enum class");
            assertTrue(hasField(kind, "BLUE"));
        }
    }

    @Test
    void enumFullAlsoRenamesConstantsOfKeptEnums() throws Exception {
        ObfuscatorOptions options = options();
        options.enums = EnumLayer.FULL;
        options.keepPatterns.add("com.example.mem.Items$Kind");

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> kind = Class.forName("com.example.mem.Items$Kind", true, loader);
            assertFalse(hasField(kind, "RED"), "full also renames a kept enum's constants");
            assertFalse(hasField(kind, "BLUE"));
            assertEquals("RED", ((Enum<?>) kind.getEnumConstants()[0]).name());
        }
    }

    @Test
    void keepMembersProtectsOneEnumConstant() throws Exception {
        ObfuscatorOptions options = options();
        options.enums = EnumLayer.FULL;
        options.keepMemberPatterns.add("com.example.mem.Items$Kind#RED");

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> kind = Class.forName(dotted(result, "com/example/mem/Items$Kind"),
                    true, loader);
            assertTrue(hasField(kind, "RED"), "--keep-members wins over the enum stage");
            assertFalse(hasField(kind, "BLUE"));
        }
    }

    @Test
    void enumOffLeavesConstantsReadable() throws Exception {
        ObfuscatorOptions options = options();
        options.enums = EnumLayer.OFF;

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> kind = Class.forName(dotted(result, "com/example/mem/Items$Kind"),
                    true, loader);
            assertTrue(hasField(kind, "RED"));
            assertTrue(hasField(kind, "BLUE"));
        }
    }

    @Test
    void keepMembersGlobProtectsOneName() throws Exception {
        ObfuscatorOptions options = options();
        options.methods = MemberLayer.FULL;
        options.keepMemberPatterns.add("com.example.mem.Worker#work");

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> worker = Class.forName(dotted(result, "com/example/mem/Worker"), true, loader);
            assertTrue(hasMethod(worker, "work"), "--keep-members wins over the stage");
            assertFalse(hasMethod(worker, "prefix"));
        }
    }

    @Test
    void resultsAreDeterministicAndSeedSensitive() throws Exception {
        ObfuscatorOptions first = options();
        first.methods = MemberLayer.FULL;
        first.fields = MemberLayer.FULL;
        first.enums = EnumLayer.FULL;
        first.output = tmp.resolve("member-a.jar");

        ObfuscatorOptions again = options();
        again.methods = MemberLayer.FULL;
        again.fields = MemberLayer.FULL;
        again.enums = EnumLayer.FULL;
        again.output = tmp.resolve("member-b.jar");

        ObfuscatorOptions other = options();
        other.methods = MemberLayer.FULL;
        other.fields = MemberLayer.FULL;
        other.enums = EnumLayer.FULL;
        other.seed = 99;
        other.output = tmp.resolve("member-c.jar");

        String a = Files.readString(Obfuscator.run(first).mappingFile());
        String b = Files.readString(Obfuscator.run(again).mappingFile());
        String c = Files.readString(Obfuscator.run(other).mappingFile());

        assertEquals(a, b, "the same seed must reproduce the same member names");
        assertFalse(a.equals(c), "a different seed must change member names");
    }

    @Test
    void offRenamesNothing() throws Exception {
        ObfuscatorOptions options = options();
        options.methods = MemberLayer.OFF;
        options.fields = MemberLayer.OFF;

        ObfuscationResult result = Obfuscator.run(options);

        try (URLClassLoader loader = loader(result)) {
            Class<?> worker = Class.forName(dotted(result, "com/example/mem/Worker"), true, loader);
            assertTrue(hasMethod(worker, "work"));
            assertTrue(hasMethod(worker, "prefix"));
            assertTrue(hasField(worker, "secret"));
        }
    }

    // ------------------------------------------------------------- fixtures

    private ObfuscatorOptions options() throws IOException {
        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = buildFixtureJar();
        options.seed = 7;
        return options;
    }

    private URLClassLoader loader(ObfuscationResult result) throws Exception {
        return new URLClassLoader(new URL[]{result.output().toUri().toURL()},
                ClassLoader.getPlatformClassLoader());
    }

    private static String dotted(ObfuscationResult result, String internalName) {
        String mapped = result.mappings().get(internalName);
        assertNotNull(mapped, internalName + " should be renamed");
        return mapped.replace('/', '.');
    }

    private static boolean hasMethod(Class<?> type, String name) {
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasField(Class<?> type, String name) {
        for (Field field : type.getDeclaredFields()) {
            if (field.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** The one method of Base that takes no arguments and returns a String, whatever it is called. */
    private static String declaredStringMethod(Class<?> type) {
        for (Method method : type.getDeclaredMethods()) {
            if (method.getParameterCount() == 0 && method.getReturnType() == String.class) {
                return method.getName();
            }
        }
        return null;
    }

    private Path buildFixtureJar() throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("com/example/mem/Entry.java", """
                package com.example.mem;

                public final class Entry {
                    public static final String API = "api";

                    public static String run() {
                        return new Worker().work() + "|" + new Child().describe() + "|"
                                + new Square().sides() + "|" + dispatch();
                    }

                    public static String dispatch() {
                        Base base = new Child();
                        return base.describe();
                    }

                    public static String fields() {
                        Items items = new Items();
                        return items.count() + "|" + items.label + "|" + items.note + "|"
                                + items.kind().name();
                    }
                }
                """);
        sources.put("com/example/mem/Worker.java", """
                package com.example.mem;

                public class Worker {
                    private int secret = 7;

                    public String work() {
                        return prefix() + secret;
                    }

                    private String prefix() {
                        return "w";
                    }

                    public String state() {
                        return "s" + secret;
                    }

                    @Override
                    public String toString() {
                        return "worker";
                    }
                }
                """);
        sources.put("com/example/mem/Base.java", """
                package com.example.mem;

                public class Base {
                    public String describe() {
                        return "base";
                    }
                }
                """);
        sources.put("com/example/mem/Child.java", """
                package com.example.mem;

                public class Child extends Base {
                    public String describe() {
                        return "child";
                    }
                }
                """);
        sources.put("com/example/mem/Shape.java", """
                package com.example.mem;

                public interface Shape {
                    int sides();
                }
                """);
        sources.put("com/example/mem/Square.java", """
                package com.example.mem;

                public final class Square implements Shape {
                    public int sides() {
                        return 4;
                    }
                }
                """);
        sources.put("com/example/mem/Items.java", """
                package com.example.mem;

                public class Items {
                    public enum Kind { RED, BLUE }

                    private int count = 2;
                    public String label = "items";
                    public String note = "note";

                    public int count() {
                        return count;
                    }

                    public Kind kind() {
                        return Kind.RED;
                    }
                }
                """);
        sources.put("com/example/mem/Legacy.java", """
                package com.example.mem;

                public class Legacy extends java.util.ArrayList<String> {
                    private int marker = 5;

                    public String custom() {
                        return "c" + marker;
                    }
                }
                """);
        sources.put("org/spongepowered/asm/mixin/Mixin.java", """
                package org.spongepowered.asm.mixin;

                import java.lang.annotation.ElementType;
                import java.lang.annotation.Retention;
                import java.lang.annotation.RetentionPolicy;
                import java.lang.annotation.Target;

                @Retention(RetentionPolicy.CLASS)
                @Target(ElementType.TYPE)
                public @interface Mixin {
                    String[] targets();
                }
                """);
        sources.put("org/spongepowered/asm/mixin/Shadow.java", """
                package org.spongepowered.asm.mixin;

                import java.lang.annotation.ElementType;
                import java.lang.annotation.Retention;
                import java.lang.annotation.RetentionPolicy;
                import java.lang.annotation.Target;

                @Retention(RetentionPolicy.CLASS)
                @Target({ElementType.METHOD, ElementType.FIELD})
                public @interface Shadow {
                }
                """);
        sources.put("com/example/mem/FakeMixin.java", """
                package com.example.mem;

                import org.spongepowered.asm.mixin.Mixin;
                import org.spongepowered.asm.mixin.Shadow;

                @Mixin(targets = "net.minecraft.client.MinecraftClient")
                public class FakeMixin {
                    @Shadow
                    private int ticks;

                    public void injected() {
                        ticks++;
                    }
                }
                """);

        Path classesDir = tmp.resolve("member-classes");
        compile(sources, classesDir);

        Map<String, String> resources = new LinkedHashMap<>();
        resources.put("fabric.mod.json", """
                {
                  "schemaVersion": 1,
                  "id": "membermod",
                  "version": "1.0.0",
                  "entrypoints": { "main": ["com.example.mem.Entry::run"] },
                  "mixins": ["membermod.mixins.json"],
                  "accessWidener": "membermod.accesswidener"
                }
                """);
        resources.put("membermod.mixins.json", """
                {
                  "required": true,
                  "package": "com.example.mem",
                  "compatibilityLevel": "JAVA_21",
                  "mixins": ["FakeMixin"]
                }
                """);
        resources.put("membermod.accesswidener", """
                accessWidener v1 mojang
                accessible field com/example/mem/Items label Ljava/lang/String;
                accessible method com/example/mem/Worker state ()Ljava/lang/String;
                """);

        Path jar = tmp.resolve("membermod.jar");
        writeJar(classesDir, resources, jar);
        return jar;
    }

    private void compile(Map<String, String> sources, Path classesDir) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "tests require a JDK compiler");

        Path srcDir = tmp.resolve("member-src");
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

    private void writeJar(Path classesDir, Map<String, String> resources, Path jar)
            throws IOException {
        List<String> classEntries = new ArrayList<>();
        try (var walk = Files.walk(classesDir)) {
            for (Path path : walk.filter(Files::isRegularFile).toList()) {
                classEntries.add(classesDir.relativize(path).toString()
                        .replace(File.separatorChar, '/'));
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
