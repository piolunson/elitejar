package dev.elitejar.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.objectweb.asm.Opcodes;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Stages 7, 8 and 9: method renaming, field renaming and enum constant encryption.
 *
 * <p>The pass never guesses about code it cannot see. A method is renamed only when
 * <ul>
 *   <li>its whole override group is inside the jar (every declaration in a supertype is renamed
 *       with it, so dispatch keeps working),</li>
 *   <li>it cannot be called by name from outside the jar: it is private, or its class has no
 *       supertype outside the jar and the class name itself is renamed,</li>
 *   <li>it is not a constructor, an Object/serialization/enum method, a bridge, native or
 *       abstract, an {@code @Override} method, a mixin member, or protected by mod metadata,
 *       an access widener or a {@code --keep-members} glob.</li>
 * </ul>
 * New names are drawn from one pool per descriptor and never reuse a name that already exists
 * with that descriptor anywhere in the jar. That way a rename can never create a new override or
 * hide an inherited method or field.
 */
final class MemberRenamer {

    private static final Set<String> PROTECTED_METHODS = setOf(
            "equals", "hashCode", "toString", "clone", "finalize", "getClass", "wait", "notify",
            "notifyAll", "readObject", "writeObject", "readResolve", "writeReplace",
            "readObjectNoData", "values", "valueOf", "main");

    private static final Set<String> PROTECTED_FIELDS = setOf(
            "serialVersionUID", "$VALUES", "$assertionsDisabled");

    private static final List<String> SKIP_ANNOTATIONS = Arrays.asList(
            "Lorg/spongepowered/asm/mixin/",
            "Lkotlin/",
            "Lcom/google/gson/annotations/");

    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String KOTLIN = "Lkotlin/Metadata;";

    private MemberRenamer() {
    }

    private static Set<String> setOf(String... values) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(values)));
    }

    /** Members that mod metadata or an access widener needs by their original name. */
    static final class Keeps {

        private final Set<MemberRef> methods;
        private final Set<String> methodNames;
        private final Set<MemberRef> fields;

        Keeps(Set<MemberRef> methods, Set<String> methodNames, Set<MemberRef> fields) {
            this.methods = methods;
            this.methodNames = methodNames;
            this.fields = fields;
        }

        Set<MemberRef> methods() {
            return methods;
        }

        Set<String> methodNames() {
            return methodNames;
        }

        Set<MemberRef> fields() {
            return fields;
        }

        static Keeps empty() {
            return new Keeps(Collections.<MemberRef>emptySet(),
                    Collections.<String>emptySet(), Collections.<MemberRef>emptySet());
        }
    }

    /** The finished rename tables plus the data needed to resolve inherited references. */
    static final class Result {

        private final MemberIndex index;
        private final Map<MemberRef, String> methods;
        private final Map<MemberRef, String> fields;
        private final int blockedGroups;
        private final int enums;
        private final int enumConstants;

        Result(MemberIndex index, Map<MemberRef, String> methods,
               Map<MemberRef, String> fields, int blockedGroups,
               int enums, int enumConstants) {
            this.index = index;
            this.methods = methods;
            this.fields = fields;
            this.blockedGroups = blockedGroups;
            this.enums = enums;
            this.enumConstants = enumConstants;
        }

        Map<MemberRef, String> methods() {
            return methods;
        }

        Map<MemberRef, String> fields() {
            return fields;
        }

        int blockedGroups() {
            return blockedGroups;
        }

        int enums() {
            return enums;
        }

        int enumConstants() {
            return enumConstants;
        }

        static Result empty(MemberIndex index) {
            return new Result(index, Collections.<MemberRef, String>emptyMap(),
                    Collections.<MemberRef, String>emptyMap(), 0, 0, 0);
        }

        boolean isEmpty() {
            return methods.isEmpty() && fields.isEmpty() && enumConstants == 0;
        }

        /** Maps a method reference, following inherited declarations when the owner is a subclass. */
        String methodName(String owner, String name, String descriptor) {
            if (methods.isEmpty() || name.startsWith("<")) {
                return name;
            }
            String mapped = methods.get(new MemberRef(owner, name, descriptor));
            if (mapped != null) {
                return mapped;
            }
            MemberRef declaration = index.resolveMethod(owner, name, descriptor);
            return declaration == null ? name : methods.getOrDefault(declaration, name);
        }

        /** Maps a field reference, following inherited declarations when the owner is a subclass. */
        String fieldName(String owner, String name, String descriptor) {
            if (fields.isEmpty()) {
                return name;
            }
            String mapped = fields.get(new MemberRef(owner, name, descriptor));
            if (mapped != null) {
                return mapped;
            }
            MemberRef declaration = index.resolveField(owner, name, descriptor);
            return declaration == null ? name : fields.getOrDefault(declaration, name);
        }

        /** Mapping-file lines for one class, sorted; the class line itself is written elsewhere. */
        List<String> memberLines(String owner) {
            List<String> lines = new ArrayList<>();
            for (Map.Entry<MemberRef, String> entry : methods.entrySet()) {
                if (entry.getKey().owner().equals(owner)) {
                    lines.add("  method " + entry.getKey().name() + entry.getKey().descriptor()
                            + " -> " + entry.getValue());
                }
            }
            for (Map.Entry<MemberRef, String> entry : fields.entrySet()) {
                if (entry.getKey().owner().equals(owner)) {
                    lines.add("  field " + entry.getKey().name() + " "
                            + entry.getKey().descriptor() + " -> " + entry.getValue());
                }
            }
            Collections.sort(lines);
            return lines;
        }
    }

    static Result run(Map<String, byte[]> entries, Set<String> keptClasses,
                      ObfuscatorOptions opts, MemberLayer methods, MemberLayer fields,
                      EnumLayer enums, TinyMappings yarn) {
        MemberIndex index = MemberIndex.scan(entries);
        if (methods == MemberLayer.OFF && fields == MemberLayer.OFF && enums == EnumLayer.OFF) {
            return Result.empty(index);
        }
        Keeps keeps = scanKeeps(entries);
        Renames methodRenames = methods == MemberLayer.OFF
                ? new Renames(Collections.<MemberRef, String>emptyMap(), 0)
                : renameMethods(index, keptClasses, keeps, opts, methods, yarn);
        Map<MemberRef, String> fieldNames = new LinkedHashMap<>();
        int blocked = methodRenames.blocked();
        if (fields != MemberLayer.OFF) {
            Renames fieldRenames = renameFields(index, keptClasses, keeps, opts, fields, yarn);
            fieldNames.putAll(fieldRenames.names());
            blocked += fieldRenames.blocked();
        }
        int enumCount = 0;
        int enumConstants = 0;
        if (enums != EnumLayer.OFF) {
            EnumRenames enumRenames = renameEnumConstants(index, keptClasses, keeps, opts,
                    enums, yarn);
            fieldNames.putAll(enumRenames.names());
            enumCount = enumRenames.enums();
            enumConstants = enumRenames.constants();
        }
        return new Result(index, methodRenames.names(), fieldNames, blocked,
                enumCount, enumConstants);
    }

    // --------------------------------------------------------------- methods

    private static Renames renameMethods(MemberIndex index, Set<String> keptClasses, Keeps keeps,
                                         ObfuscatorOptions opts, MemberLayer layer,
                                         TinyMappings yarn) {
        List<MemberIndex.ClassModel> models = new ArrayList<>(index.classes().values());
        Map<MemberRef, Boolean> candidates = new LinkedHashMap<>();
        Map<String, Set<String>> originalNames = new HashMap<>();

        for (MemberIndex.ClassModel model : models) {
            boolean eligible = eligibleClass(model, opts);
            for (MemberIndex.MethodModel method : model.methods()) {
                if (method.name().startsWith("<")) {
                    continue;
                }
                MemberRef ref = new MemberRef(model.name(), method.name(), method.descriptor());
                candidates.putIfAbsent(ref, eligible && methodCandidate(model, method, index,
                        keptClasses, keeps, opts, layer, yarn));
                originalNames.computeIfAbsent(method.descriptor(), key -> new HashSet<>())
                        .add(method.name());
            }
        }

        Groups groups = new Groups();
        for (MemberIndex.ClassModel model : models) {
            for (String type : index.supertypes(model.name())) {
                MemberIndex.ClassModel parent = index.model(type);
                if (parent == null) {
                    continue;
                }
                for (MemberIndex.MethodModel method : model.methods()) {
                    if (method.name().startsWith("<")) {
                        continue;
                    }
                    if (parent.method(method.name(), method.descriptor()) != null) {
                        groups.union(new MemberRef(model.name(), method.name(), method.descriptor()),
                                new MemberRef(parent.name(), method.name(), method.descriptor()));
                    }
                }
            }
        }

        Map<MemberRef, List<MemberRef>> byRoot = new LinkedHashMap<>();
        for (MemberRef ref : candidates.keySet()) {
            byRoot.computeIfAbsent(groups.root(ref), key -> new ArrayList<>()).add(ref);
        }

        Map<MemberRef, String> names = new LinkedHashMap<>();
        Map<String, Set<String>> assigned = new HashMap<>();
        NameGenerator generator = new NameGenerator(opts.seed);
        int blocked = 0;
        for (List<MemberRef> group : byRoot.values()) {
            boolean safe = true;
            for (MemberRef ref : group) {
                if (!candidates.getOrDefault(ref, false)) {
                    safe = false;
                    break;
                }
            }
            if (!safe) {
                blocked++;
                continue;
            }
            String name = nextName(generator, group.get(0).descriptor(), originalNames, assigned);
            for (MemberRef ref : group) {
                names.put(ref, name);
            }
        }
        return new Renames(names, blocked);
    }

    private static boolean methodCandidate(MemberIndex.ClassModel owner,
                                           MemberIndex.MethodModel method, MemberIndex index,
                                           Set<String> keptClasses, Keeps keeps,
                                           ObfuscatorOptions opts, MemberLayer layer,
                                           TinyMappings yarn) {
        int access = method.access();
        if ((access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE | Opcodes.ACC_BRIDGE)) != 0) {
            return false;
        }
        if (method.name().startsWith("<") || PROTECTED_METHODS.contains(method.name())) {
            return false;
        }
        if (yarn != null && yarn.knowsMethod(owner.name(), method.name(), method.descriptor())) {
            return false;
        }
        if (method.annotations().contains("Ljava/lang/Override;") || risky(method.annotations())) {
            return false;
        }
        MemberRef ref = new MemberRef(owner.name(), method.name(), method.descriptor());
        if (keeps.methods().contains(ref)
                || keeps.methodNames().contains(owner.name() + "#" + method.name())) {
            return false;
        }
        if (GlobMatcher.matchesAny(opts.keepMemberPatterns,
                ClassNames.dotted(owner.name()) + "#" + method.name())) {
            return false;
        }
        boolean isPrivate = (access & Opcodes.ACC_PRIVATE) != 0;
        if (layer == MemberLayer.SAFE) {
            return isPrivate;
        }
        if (isPrivate) {
            return true;
        }
        if (keptClasses.contains(owner.name())) {
            return false;
        }
        return index.closedHierarchy(owner.name());
    }

    // ---------------------------------------------------------------- fields

    private static Renames renameFields(MemberIndex index, Set<String> keptClasses, Keeps keeps,
                                        ObfuscatorOptions opts, MemberLayer layer,
                                        TinyMappings yarn) {
        List<MemberIndex.ClassModel> models = new ArrayList<>(index.classes().values());
        Map<String, Set<String>> originalNames = new HashMap<>();
        for (MemberIndex.ClassModel model : models) {
            for (MemberIndex.FieldModel field : model.fields()) {
                originalNames.computeIfAbsent(field.descriptor(), key -> new HashSet<>())
                        .add(field.name());
            }
        }

        Map<MemberRef, String> names = new LinkedHashMap<>();
        Map<String, Set<String>> assigned = new HashMap<>();
        NameGenerator generator = new NameGenerator(opts.seed ^ 0x5DEECE66DL);
        for (MemberIndex.ClassModel model : models) {
            boolean eligible = eligibleClass(model, opts);
            for (MemberIndex.FieldModel field : model.fields()) {
                if (!eligible || !fieldCandidate(model, field, keptClasses, keeps, opts, layer,
                        yarn)) {
                    continue;
                }
                MemberRef ref = new MemberRef(model.name(), field.name(), field.descriptor());
                names.put(ref, nextName(generator, field.descriptor(), originalNames, assigned));
            }
        }
        return new Renames(names, 0);
    }

    private static boolean fieldCandidate(MemberIndex.ClassModel owner,
                                          MemberIndex.FieldModel field, Set<String> keptClasses,
                                          Keeps keeps, ObfuscatorOptions opts, MemberLayer layer,
                                          TinyMappings yarn) {
        int access = field.access();
        if (PROTECTED_FIELDS.contains(field.name())
                || field.name().startsWith("this$") || field.name().startsWith("val$")) {
            return false;
        }
        if (yarn != null && yarn.knowsField(owner.name(), field.name(), field.descriptor())) {
            return false;
        }
        if ((access & Opcodes.ACC_ENUM) != 0) {
            return false;
        }
        if (risky(field.annotations())) {
            return false;
        }
        MemberRef ref = new MemberRef(owner.name(), field.name(), field.descriptor());
        if (keeps.fields().contains(ref)) {
            return false;
        }
        if (GlobMatcher.matchesAny(opts.keepMemberPatterns,
                ClassNames.dotted(owner.name()) + "#" + field.name())) {
            return false;
        }
        boolean isPrivate = (access & Opcodes.ACC_PRIVATE) != 0;
        if (layer == MemberLayer.SAFE) {
            return isPrivate;
        }
        if (isPrivate) {
            return true;
        }
        return !keptClasses.contains(owner.name());
    }

    // ---------------------------------------------------------------- enums

    /**
     * Renames the {@code ACC_ENUM} fields of every eligible enum and lets the class remapper
     * rewrite all references in the jar. The name strings and the generated {@code values()} and
     * {@code valueOf()} methods are not touched, so the runtime API stays compatible.
     */
    private static EnumRenames renameEnumConstants(MemberIndex index, Set<String> keptClasses,
                                                   Keeps keeps, ObfuscatorOptions opts,
                                                   EnumLayer layer, TinyMappings yarn) {
        List<MemberIndex.ClassModel> models = new ArrayList<>(index.classes().values());
        models.sort(Comparator.comparing(MemberIndex.ClassModel::name));
        Map<MemberRef, String> names = new LinkedHashMap<>();
        NameGenerator generator = new NameGenerator(opts.seed ^ 0x454E554DL);
        int enumCount = 0;
        int constantCount = 0;

        for (MemberIndex.ClassModel model : models) {
            if ((model.access() & Opcodes.ACC_ENUM) == 0) {
                continue;
            }
            if (!eligibleEnumClass(model, opts)) {
                continue;
            }
            if (layer == EnumLayer.SAFE && keptClasses.contains(model.name())) {
                continue;
            }
            List<MemberIndex.FieldModel> constants = new ArrayList<>();
            Set<String> taken = new HashSet<>();
            for (MemberIndex.FieldModel field : model.fields()) {
                taken.add(field.name());
                if ((field.access() & Opcodes.ACC_ENUM) != 0) {
                    constants.add(field);
                }
            }
            int renamed = 0;
            for (MemberIndex.FieldModel field : constants) {
                MemberRef ref = new MemberRef(model.name(), field.name(), field.descriptor());
                if (keeps.fields().contains(ref)
                        || (yarn != null && yarn.knowsField(model.name(), field.name(),
                        field.descriptor()))
                        || risky(field.annotations())
                        || GlobMatcher.matchesAny(opts.keepMemberPatterns,
                        ClassNames.dotted(model.name()) + "#" + field.name())) {
                    continue;
                }
                String name;
                do {
                    name = generator.next();
                } while (NameGenerator.isReserved(name) || !taken.add(name));
                names.put(ref, name);
                renamed++;
            }
            if (renamed > 0) {
                enumCount++;
                constantCount += renamed;
            }
        }
        return new EnumRenames(names, enumCount, constantCount);
    }

    /** Enums whose constants can be touched at all. */
    private static boolean eligibleEnumClass(MemberIndex.ClassModel model, ObfuscatorOptions opts) {
        int access = model.access();
        if ((access & (Opcodes.ACC_INTERFACE | Opcodes.ACC_ANNOTATION)) != 0) {
            return false;
        }
        if (model.hasAnnotation(MIXIN) || model.hasAnnotation(KOTLIN)) {
            return false;
        }
        return !Obfuscator.isProtected(model.name(), opts.protectedPrefixes);
    }

    // --------------------------------------------------------------- helpers

    /** Classes whose members can be touched at all. */
    private static boolean eligibleClass(MemberIndex.ClassModel model, ObfuscatorOptions opts) {
        int access = model.access();
        if ((access & (Opcodes.ACC_INTERFACE | Opcodes.ACC_ANNOTATION)) != 0) {
            return false;
        }
        if ((access & Opcodes.ACC_RECORD) != 0) {
            return false;
        }
        if (model.hasAnnotation(MIXIN) || model.hasAnnotation(KOTLIN)) {
            return false;
        }
        return !Obfuscator.isProtected(model.name(), opts.protectedPrefixes);
    }

    private static boolean risky(Set<String> annotations) {
        for (String annotation : annotations) {
            for (String prefix : SKIP_ANNOTATIONS) {
                if (annotation.startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String nextName(NameGenerator generator, String descriptor,
                                   Map<String, Set<String>> originalNames,
                                   Map<String, Set<String>> assigned) {
        Set<String> taken = originalNames.getOrDefault(descriptor, Collections.emptySet());
        Set<String> used = assigned.computeIfAbsent(descriptor, key -> new HashSet<>());
        while (true) {
            String name = generator.next();
            if (NameGenerator.isReserved(name)) {
                continue;
            }
            if (taken.contains(name) || used.contains(name)) {
                continue;
            }
            used.add(name);
            return name;
        }
    }

    /** Members that metadata or an access widener looks up by name. */
    private static Keeps scanKeeps(Map<String, byte[]> entries) {
        Set<MemberRef> methods = new LinkedHashSet<>();
        Set<String> methodNames = new LinkedHashSet<>();
        Set<MemberRef> fields = new LinkedHashSet<>();

        byte[] fabric = entries.get("fabric.mod.json");
        if (fabric != null) {
            try {
                JsonObject root = JsonParser.parseString(text(fabric)).getAsJsonObject();
                collectEntrypoints(root.get("entrypoints"), methods, methodNames);
            } catch (RuntimeException ignored) {
                // keep detection already reports unreadable metadata
            }
        }
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            if (entry.getKey().endsWith(".accesswidener")) {
                readAccessWidener(text(entry.getValue()), methods, fields);
            }
        }
        return new Keeps(methods, methodNames, fields);
    }

    private static void collectEntrypoints(JsonElement element, Set<MemberRef> methods,
                                           Set<String> methodNames) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                collectEntrypoints(child, methods, methodNames);
            }
            return;
        }
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                if ("value".equals(entry.getKey())) {
                    collectEntrypoints(entry.getValue(), methods, methodNames);
                }
            }
            return;
        }
        if (!element.isJsonPrimitive()) {
            return;
        }
        String value = element.getAsString().trim();
        int separator = value.indexOf("::");
        if (separator <= 0) {
            return;
        }
        String owner = value.substring(0, separator).replace('.', '/');
        String name = value.substring(separator + 2).trim();
        if (!name.isEmpty()) {
            // The descriptor is not in the metadata, so every overload of that name stays.
            methodNames.add(owner + "#" + name);
        }
    }

    private static void readAccessWidener(String text, Set<MemberRef> methods,
                                          Set<MemberRef> fields) {
        for (String line : text.split("\\R")) {
            String value = line;
            int hash = value.indexOf('#');
            if (hash >= 0) {
                value = value.substring(0, hash);
            }
            String[] parts = value.trim().split("\\s+");
            if (parts.length < 5) {
                continue;
            }
            String owner = parts[2].replace('.', '/');
            String member = parts[3];
            String descriptor = parts[4];
            switch (parts[1]) {
                case "method":
                    methods.add(new MemberRef(owner, member, descriptor));
                    break;
                case "field":
                    fields.add(new MemberRef(owner, member, descriptor));
                    break;
                default:
                    // class-level entries are handled by KeepDetector
                    break;
            }
        }
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static final class Renames {

        private final Map<MemberRef, String> names;
        private final int blocked;

        Renames(Map<MemberRef, String> names, int blocked) {
            this.names = names;
            this.blocked = blocked;
        }

        Map<MemberRef, String> names() {
            return names;
        }

        int blocked() {
            return blocked;
        }
    }

    private static final class EnumRenames {

        private final Map<MemberRef, String> names;
        private final int enums;
        private final int constants;

        EnumRenames(Map<MemberRef, String> names, int enums, int constants) {
            this.names = names;
            this.enums = enums;
            this.constants = constants;
        }

        Map<MemberRef, String> names() {
            return names;
        }

        int enums() {
            return enums;
        }

        int constants() {
            return constants;
        }
    }

    /** Union-find over override groups (same name and descriptor across the jar's hierarchy). */
    private static final class Groups {

        private final Map<MemberRef, MemberRef> parent = new HashMap<>();

        MemberRef root(MemberRef ref) {
            parent.putIfAbsent(ref, ref);
            MemberRef current = ref;
            while (true) {
                MemberRef up = parent.get(current);
                if (up == null || up.equals(current)) {
                    break;
                }
                current = up;
            }
            MemberRef root = current;
            current = ref;
            while (!current.equals(root)) {
                MemberRef next = parent.get(current);
                parent.put(current, root);
                current = next;
            }
            return root;
        }

        void union(MemberRef first, MemberRef second) {
            MemberRef a = root(first);
            MemberRef b = root(second);
            if (!a.equals(b)) {
                parent.put(a, b);
            }
        }
    }
}
