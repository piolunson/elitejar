package dev.elitejar.core;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Class renaming with two encryption layers that keeps everything Fabric needs. */
public final class Obfuscator {

    private Obfuscator() {
    }

    /** Returns the classes autodetection keeps (internal name -> reason). */
    public static Map<String, String> detectKeeps(Path jar) throws IOException {
        return KeepDetector.scan(readZip(jar)).kept();
    }

    public static ObfuscationResult run(ObfuscatorOptions opts) throws IOException {
        Objects.requireNonNull(opts, "opts");
        if (opts.input == null) {
            throw new IllegalArgumentException("missing input file (-file)");
        }
        if (!Files.isRegularFile(opts.input)) {
            throw new IllegalArgumentException("no such file: " + opts.input);
        }

        Path output = opts.output != null ? opts.output : defaultOutput(opts.input);
        Path mappingFile = opts.mappingFile != null ? opts.mappingFile : defaultMapping(output);
        if (Files.exists(output) && Files.isSameFile(output, opts.input)) {
            throw new IllegalArgumentException("output must not overwrite input: " + output);
        }

        Map<String, byte[]> entries = readZip(opts.input);
        Map<String, ClassEntry> classIndex = indexClasses(entries);
        if (classIndex.isEmpty()) {
            throw new IllegalArgumentException("no classes in jar: " + opts.input);
        }
        TinyMappings yarn = opts.yarn == null ? null : TinyMappings.load(opts.yarn);

        KeepDetector.Scan scan = opts.autodetect
                ? KeepDetector.scan(entries)
                : new KeepDetector.Scan(Collections.<String, String>emptyMap(),
                        Collections.<String>emptyList());
        List<String> warnings = new ArrayList<>(scan.warnings());

        List<String> names = new ArrayList<>(classIndex.keySet());
        names.sort(Comparator.naturalOrder());

        Set<String> kept = new LinkedHashSet<>();
        List<String> yarnNotes = new ArrayList<>();
        Map<String, String> reasons = new LinkedHashMap<>();
        for (String name : names) {
            String reason = decideKeep(name, opts, scan.kept(), warnings, yarn);
            if (reason != null) {
                kept.add(name);
                reasons.put(name, reason);
            }
        }
        if (yarn != null) {
            int recognised = 0;
            for (String name : names) {
                if (yarn.knows(name)) {
                    recognised++;
                }
            }
            opts.log.accept("yarn: " + yarn.classCount() + " classes, " + yarn.methodCount()
                    + " methods, " + yarn.fieldCount() + " fields from " + yarn.source()
                    + " \u00B7 " + join(yarn.namespaces()) + " \u00B7 " + recognised
                    + " jar classes recognised");
            for (String name : names) {
                String named = yarn.namedClass(name);
                if (named != null && !named.equals(ClassNames.dotted(name))) {
                    yarnNotes.add("# yarn " + ClassNames.dotted(name) + " -> " + named);
                }
            }
        }

        ClassLayer layer = opts.layer != null ? opts.layer : ClassLayer.LAYER_1;
        StringLayer stringLayer = opts.strings != null ? opts.strings : StringLayer.OFF;
        MathLayer mathLayer = opts.math != null ? opts.math : MathLayer.STRONG;
        JunkLayer junkLayer = opts.junk != null ? opts.junk : JunkLayer.STRONG;
        KeyMode keyMode = opts.stringKey != null ? opts.stringKey : KeyMode.SEPARATE;
        Set<String> used = new HashSet<>(kept);
        Set<String> contentNames = new HashSet<>();
        NameGenerator generator = new NameGenerator(opts.seed);
        Map<String, String> simples = new LinkedHashMap<>();
        Map<String, List<String>> perPackage = new LinkedHashMap<>();
        for (String name : names) {
            if (kept.contains(name)) {
                continue;
            }
            String pkg = ClassNames.packageOf(name);
            String simple;
            if (layer == ClassLayer.LAYER_2) {
                simple = contentName(entries.get(classIndex.get(name).entryName()), name, contentNames);
            } else {
                do {
                    simple = generator.next();
                } while (NameGenerator.isReserved(simple)
                        || !used.add(layer == ClassLayer.LAYER_1 ? simple
                        : (pkg.isEmpty() ? simple : pkg + "/" + simple)));
            }
            simples.put(name, simple);
            perPackage.computeIfAbsent(pkg, key -> new ArrayList<>()).add(simple + ".java");
        }

        Map<String, String> packagePaths = new LinkedHashMap<>();
        Set<String> usedPackages = new HashSet<>();
        for (Map.Entry<String, List<String>> entry : perPackage.entrySet()) {
            if (layer != ClassLayer.OFF) {
                List<String> fileNames = new ArrayList<>(entry.getValue());
                fileNames.sort(Comparator.naturalOrder());
                packagePaths.put(entry.getKey(),
                        HashPath.packagePath(HashPath.sha256(fileNames), usedPackages));
            } else {
                packagePaths.put(entry.getKey(), entry.getKey());
            }
        }

        Map<String, String> mapping = new LinkedHashMap<>();
        for (String name : names) {
            String simple = simples.get(name);
            if (simple == null) {
                continue;
            }
            String pkg = packagePaths.get(ClassNames.packageOf(name));
            mapping.put(name, pkg.isEmpty() ? simple : pkg + "/" + simple);
        }

        if (opts.verbose) {
            for (String name : names) {
                String reason = reasons.get(name);
                if (reason != null) {
                    opts.log.accept("keep   " + ClassNames.dotted(name) + "  (" + reason + ")");
                } else {
                    opts.log.accept("rename " + ClassNames.dotted(name) + " -> "
                            + ClassNames.dotted(mapping.get(name)));
                }
            }
        }
        opts.log.accept("classes: " + names.size() + ", kept: " + kept.size()
                + ", renamed: " + mapping.size() + ", class layer: " + layer.label()
                + (layer == ClassLayer.OFF ? "" : ", packages hashed: " + packagePaths.size()));

        MemberLayer methodLayer = opts.methods != null ? opts.methods : MemberLayer.OFF;
        MemberLayer fieldLayer = opts.fields != null ? opts.fields : MemberLayer.OFF;
        EnumLayer enumLayer = opts.enums != null ? opts.enums : EnumLayer.OFF;
        MemberRenamer.Result members = MemberRenamer.run(entries, kept, opts,
                methodLayer, fieldLayer, enumLayer, yarn);
        if (methodLayer != MemberLayer.OFF || fieldLayer != MemberLayer.OFF) {
            opts.log.accept("members: " + members.methods().size() + " methods, "
                    + members.fields().size() + " fields renamed \u00B7 methods: "
                    + methodLayer.label() + " \u00B7 fields: " + fieldLayer.label()
                    + (members.blockedGroups() > 0
                    ? " \u00B7 " + members.blockedGroups() + " override groups kept" : ""));
        }
        if (enumLayer != EnumLayer.OFF) {
            opts.log.accept("enums: " + members.enumConstants() + " constants encrypted in "
                    + members.enums() + " enum classes \u00B7 " + enumLayer.label());
        }

        Remapper remapper = new MapRemapper(mapping, members);
        Map<String, byte[]> rewritten = new LinkedHashMap<>();
        Map<String, String> entryKeyByClass = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            ClassEntry ce = toClassEntry(entry.getKey());
            if (ce != null) {
                String newInternal = mapping.getOrDefault(ce.internalName(), ce.internalName());
                String entryKey = ce.versionPrefix() + newInternal + ".class";
                entryKeyByClass.put(ce.internalName(), entryKey);
                rewritten.put(entryKey, remapClass(entry.getValue(), remapper));
            } else if ("META-INF/MANIFEST.MF".equals(entry.getKey())) {
                rewritten.put(entry.getKey(), remapManifest(entry.getValue(), mapping));
            } else {
                rewritten.put(entry.getKey(), entry.getValue());
            }
        }

        if (stringLayer != StringLayer.OFF) {
            Map<String, String> finalNames = new LinkedHashMap<>();
            for (String name : names) {
                finalNames.put(name, mapping.getOrDefault(name, name));
            }
            StringEncryptor.Stats strings = StringEncryptor.run(rewritten, entryKeyByClass,
                    finalNames, opts, stringLayer);
            opts.log.accept("strings: " + strings.encryptedStrings + " encrypted in "
                    + strings.groups + " groups, " + strings.decryptors + " decryptors \u00B7 "
                    + stringLayer.label() + " \u00B7 key mode: " + keyMode.label());
        }

        if (mathLayer != MathLayer.OFF) {
            MathEncryptor.Stats math = MathEncryptor.run(rewritten, opts, mathLayer);
            opts.log.accept("math: " + math.constants + " numeric constants rewritten in "
                    + math.classes + " classes \u00B7 " + mathLayer.label()
                    + (math.skipped > 0 ? " \u00B7 skipped " + math.skipped
                    + " pre-Java-5 classes" : "")
                    + (MathPin.isEnabled(opts.mathPin) ? " \u00B7 PIN" : ""));
        }

        if (junkLayer != JunkLayer.OFF) {
            JunkEncryptor.Stats junk = JunkEncryptor.run(rewritten, opts, junkLayer);
            opts.log.accept("junk: " + junk.blocks + " blocks in " + junk.methods
                    + " methods \u00B7 " + junkLayer.label()
                    + (junk.skipped > 0 ? " \u00B7 skipped " + junk.skipped
                    + " pre-Java-5 classes" : ""));
        }

        if (opts.dryRun) {
            opts.log.accept("dry-run: plan ready, nothing written");
        } else {
            writeJar(output, rewritten);
            writeMapping(mappingFile, mapping, members, yarn, yarnNotes);
            opts.log.accept("written:  " + output);
            opts.log.accept("mapping:  " + mappingFile);
        }

        Map<String, String> mappingView = Collections.unmodifiableMap(new LinkedHashMap<>(mapping));
        return new ObfuscationResult(output, mappingFile, names.size(), mapping.size(),
                !opts.dryRun, mappingView,
                Collections.unmodifiableList(new ArrayList<>(warnings)));
    }

    /**
     * Layer 2 name: SHA-256 of the original class file bytes. Every reference to the class uses
     * this hash too, because the ASM remapper rewrites the constant pools. A repeated hash (only
     * possible for byte-identical classes) is salted with the original name.
     */
    private static String contentName(byte[] classBytes, String internalName, Set<String> taken) {
        String hash = HashPath.sha256(classBytes);
        while (!taken.add(hash)) {
            hash = HashPath.sha256(Arrays.asList(hash, internalName));
        }
        return hash;
    }

    private static String decideKeep(String name, ObfuscatorOptions opts,
                                     Map<String, String> detected, List<String> warnings,
                                     TinyMappings yarn) {
        boolean forcedRename = GlobMatcher.matchesAny(opts.renamePatterns, name);
        if (yarn != null && yarn.knows(name)) {
            if (forcedRename) {
                warnings.add("--rename ignored for a class in the mappings: "
                        + ClassNames.dotted(name));
            }
            String named = yarn.namedClass(name);
            return named == null ? "yarn mapping" : "yarn mapping " + named;
        }
        if (isProtected(name, opts.protectedPrefixes)) {
            if (forcedRename) {
                warnings.add("--rename ignored for protected class " + ClassNames.dotted(name));
            }
            return "protected package";
        }
        if (forcedRename) {
            return null;
        }
        if (GlobMatcher.matchesAny(opts.keepPatterns, name)) {
            return "--keep";
        }
        return detected.get(name);
    }

    static boolean isProtected(String internalName, List<String> prefixes) {
        for (String raw : prefixes) {
            if (raw == null || raw.trim().isEmpty()) {
                continue;
            }
            String prefix = raw.trim().replace('.', '/');
            if (!prefix.endsWith("/")) {
                prefix = prefix + "/";
            }
            if (internalName.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, byte[]> readZip(Path jar) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> enumeration = zip.entries();
            while (enumeration.hasMoreElements()) {
                ZipEntry entry = enumeration.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    entries.put(entry.getName(), readAll(in));
                }
            }
        }
        return entries;
    }

    private static Map<String, ClassEntry> indexClasses(Map<String, byte[]> entries) {
        Map<String, ClassEntry> index = new LinkedHashMap<>();
        for (String entryName : entries.keySet()) {
            ClassEntry ce = toClassEntry(entryName);
            if (ce != null) {
                index.put(ce.internalName(), ce);
            }
        }
        return index;
    }

    private static ClassEntry toClassEntry(String entryName) {
        if (!entryName.endsWith(".class")) {
            return null;
        }
        String versionPrefix = "";
        String rest = entryName;
        String multiRelease = "META-INF/versions/";
        if (rest.startsWith(multiRelease)) {
            int slash = rest.indexOf('/', multiRelease.length());
            if (slash < 0) {
                return null;
            }
            versionPrefix = rest.substring(0, slash + 1);
            rest = rest.substring(slash + 1);
        }
        if (rest.equals("module-info.class") || rest.endsWith("/module-info.class")) {
            return null;
        }
        String internalName = rest.substring(0, rest.length() - ".class".length());
        if (internalName.isEmpty()) {
            return null;
        }
        return new ClassEntry(entryName, versionPrefix, internalName);
    }

    private static byte[] remapClass(byte[] bytes, Remapper remapper) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(new ClassRemapper(writer, remapper), 0);
        return writer.toByteArray();
    }

    private static byte[] remapManifest(byte[] bytes, Map<String, String> mapping) {
        StringBuilder out = new StringBuilder();
        for (String line : new String(bytes, StandardCharsets.UTF_8).split("\r\n|\n", -1)) {
            String result = line;
            if (line.startsWith("Main-Class:")) {
                String value = line.substring("Main-Class:".length()).trim();
                String mapped = mapping.get(value.replace('.', '/'));
                if (mapped != null) {
                    result = "Main-Class: " + ClassNames.dotted(mapped);
                }
            }
            out.append(result).append("\r\n");
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void writeJar(Path target, Map<String, byte[]> entries) throws IOException {
        createParent(target);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(target))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                zipEntry.setTime(0L);
                zip.putNextEntry(zipEntry);
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
    }

    private static void writeMapping(Path target, Map<String, String> mapping,
                                     MemberRenamer.Result members, TinyMappings yarn,
                                     List<String> yarnNotes) throws IOException {
        createParent(target);
        List<String> classes = new ArrayList<>(mapping.keySet());
        classes.sort(Comparator.naturalOrder());
        List<String> lines = new ArrayList<>();
        lines.add("# elitejar mapping");
        if (yarn != null) {
            lines.add("# yarn: " + yarn.source() + " (" + join(yarn.namespaces()) + ")");
            lines.addAll(yarnNotes);
        }
        for (String name : classes) {
            lines.add(ClassNames.dotted(name) + " -> " + ClassNames.dotted(mapping.get(name)));
            lines.addAll(members.memberLines(name));
        }
        Files.write(target, lines, StandardCharsets.UTF_8);
    }

    private static String join(List<String> values) {
        StringBuilder text = new StringBuilder();
        for (String value : values) {
            if (text.length() > 0) {
                text.append(", ");
            }
            text.append(value);
        }
        return text.toString();
    }

    private static void createParent(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }

    private static Path defaultOutput(Path input) {
        String fileName = input.getFileName().toString();
        String base = fileName.toLowerCase().endsWith(".jar")
                ? fileName.substring(0, fileName.length() - 4)
                : fileName;
        return input.resolveSibling(base + "-obf.jar");
    }

    private static Path defaultMapping(Path output) {
        String fileName = output.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        return output.resolveSibling(base + ".mapping.txt");
    }

    private static final class ClassEntry {

        private final String entryName;
        private final String versionPrefix;
        private final String internalName;

        ClassEntry(String entryName, String versionPrefix, String internalName) {
            this.entryName = entryName;
            this.versionPrefix = versionPrefix;
            this.internalName = internalName;
        }

        String entryName() {
            return entryName;
        }

        String versionPrefix() {
            return versionPrefix;
        }

        String internalName() {
            return internalName;
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static final class MapRemapper extends Remapper {

        private final Map<String, String> mapping;
        private final MemberRenamer.Result members;

        private MapRemapper(Map<String, String> mapping, MemberRenamer.Result members) {
            this.mapping = mapping;
            this.members = members;
        }

        @Override
        public String map(String internalName) {
            String mapped = mapping.get(internalName);
            return mapped != null ? mapped : internalName;
        }

        @Override
        public String mapMethodName(String owner, String name, String descriptor) {
            return members.methodName(owner, name, descriptor);
        }

        @Override
        public String mapFieldName(String owner, String name, String descriptor) {
            return members.fieldName(owner, name, descriptor);
        }
    }
}
