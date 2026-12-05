package dev.elitejar.core;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read-only view of the jar's classes: access flags, supertypes, members and annotations.
 *
 * <p>Member renaming needs this because a rename is only safe when every declaration of the same
 * override group and every possible supertype is visible. Classes that are not in the jar are
 * unknown, so their members are never renamed and classes extending them are treated as closed.
 */
final class MemberIndex {

    static final String OBJECT = "java/lang/Object";

    static final class MethodModel {

        private final String name;
        private final String descriptor;
        private final int access;
        private final Set<String> annotations;

        MethodModel(String name, String descriptor, int access, Set<String> annotations) {
            this.name = name;
            this.descriptor = descriptor;
            this.access = access;
            this.annotations = annotations;
        }

        String name() {
            return name;
        }

        String descriptor() {
            return descriptor;
        }

        int access() {
            return access;
        }

        Set<String> annotations() {
            return annotations;
        }
    }

    static final class FieldModel {

        private final String name;
        private final String descriptor;
        private final int access;
        private final Set<String> annotations;

        FieldModel(String name, String descriptor, int access, Set<String> annotations) {
            this.name = name;
            this.descriptor = descriptor;
            this.access = access;
            this.annotations = annotations;
        }

        String name() {
            return name;
        }

        String descriptor() {
            return descriptor;
        }

        int access() {
            return access;
        }

        Set<String> annotations() {
            return annotations;
        }
    }

    static final class ClassModel {

        private final String name;
        private final int access;
        private final String superName;
        private final List<String> interfaces;
        private final List<MethodModel> methods;
        private final List<FieldModel> fields;
        private final Set<String> annotations;

        ClassModel(String name, int access, String superName, List<String> interfaces,
                   List<MethodModel> methods, List<FieldModel> fields,
                   Set<String> annotations) {
            this.name = name;
            this.access = access;
            this.superName = superName;
            this.interfaces = interfaces;
            this.methods = methods;
            this.fields = fields;
            this.annotations = annotations;
        }

        String name() {
            return name;
        }

        int access() {
            return access;
        }

        String superName() {
            return superName;
        }

        List<String> interfaces() {
            return interfaces;
        }

        List<MethodModel> methods() {
            return methods;
        }

        List<FieldModel> fields() {
            return fields;
        }

        boolean hasAnnotation(String descriptor) {
            return annotations.contains(descriptor);
        }

        MethodModel method(String name, String descriptor) {
            for (MethodModel method : methods) {
                if (method.name().equals(name) && method.descriptor().equals(descriptor)) {
                    return method;
                }
            }
            return null;
        }

        FieldModel field(String name, String descriptor) {
            for (FieldModel field : fields) {
                if (field.name().equals(name) && field.descriptor().equals(descriptor)) {
                    return field;
                }
            }
            return null;
        }
    }

    private final Map<String, ClassModel> classes;

    private MemberIndex(Map<String, ClassModel> classes) {
        this.classes = classes;
    }

    static MemberIndex scan(Map<String, byte[]> entries) {
        Map<String, ClassModel> classes = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            String name = entry.getKey();
            if (!name.endsWith(".class") || name.startsWith("META-INF/versions/")
                    || name.equals("module-info.class")
                    || name.endsWith("/module-info.class")) {
                continue;
            }
            ClassModel model = read(entry.getValue());
            if (model != null) {
                classes.putIfAbsent(model.name(), model);
            }
        }
        return new MemberIndex(classes);
    }

    Map<String, ClassModel> classes() {
        return classes;
    }

    ClassModel model(String internalName) {
        return classes.get(internalName);
    }

    /** Every transitive supertype, starting with the direct ones; {@code Object} is included. */
    List<String> supertypes(String internalName) {
        Set<String> seen = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        ClassModel model = model(internalName);
        if (model == null) {
            return Collections.emptyList();
        }
        if (model.superName() != null) {
            queue.add(model.superName());
        }
        queue.addAll(model.interfaces());
        while (!queue.isEmpty()) {
            String next = queue.poll();
            if (!seen.add(next)) {
                continue;
            }
            ClassModel parent = model(next);
            if (parent == null) {
                continue;
            }
            if (parent.superName() != null) {
                queue.add(parent.superName());
            }
            queue.addAll(parent.interfaces());
        }
        return new ArrayList<>(seen);
    }

    /**
     * True when every supertype except {@code java/lang/Object} is part of the jar, so all
     * declarations that a rename could collide with or override are known.
     */
    boolean closedHierarchy(String internalName) {
        for (String type : supertypes(internalName)) {
            if (OBJECT.equals(type)) {
                continue;
            }
            if (!classes.containsKey(type)) {
                return false;
            }
        }
        return true;
    }

    /** The declaration a reference resolves to, following the JVM's class-then-interface order. */
    MemberRef resolveMethod(String owner, String name, String descriptor) {
        return resolve(owner, name, descriptor, true);
    }

    MemberRef resolveField(String owner, String name, String descriptor) {
        return resolve(owner, name, descriptor, false);
    }

    private MemberRef resolve(String owner, String name, String descriptor, boolean method) {
        Deque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(owner);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            if (!seen.add(current)) {
                continue;
            }
            ClassModel model = model(current);
            if (model == null) {
                continue;
            }
            boolean declared = method
                    ? model.method(name, descriptor) != null
                    : model.field(name, descriptor) != null;
            if (declared) {
                return new MemberRef(current, name, descriptor);
            }
            if (model.superName() != null) {
                queue.add(model.superName());
            }
            queue.addAll(model.interfaces());
        }
        return null;
    }

    private static ClassModel read(byte[] bytes) {
        try {
            Collector collector = new Collector();
            new ClassReader(bytes).accept(collector,
                    ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return collector.result();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static final class Collector extends ClassVisitor {

        private String name;
        private int access;
        private String superName;
        private List<String> interfaces = Collections.emptyList();
        private final Set<String> annotations = new HashSet<>();
        private final List<MethodModel> methods = new ArrayList<>();
        private final List<FieldModel> fields = new ArrayList<>();

        Collector() {
            super(Opcodes.ASM9);
        }

        @Override
        public void visit(int version, int access, String name, String signature,
                          String superName, String[] interfaces) {
            this.name = name;
            this.access = access;
            this.superName = superName;
            this.interfaces = interfaces == null
                    ? Collections.<String>emptyList() : Arrays.asList(interfaces);
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            annotations.add(descriptor);
            return null;
        }

        @Override
        public FieldVisitor visitField(int access, String name, String descriptor,
                                       String signature, Object value) {
            Set<String> annotations = new HashSet<>();
            fields.add(new FieldModel(name, descriptor, access, annotations));
            return new FieldVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                    annotations.add(descriptor);
                    return null;
                }
            };
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor,
                                         String signature, String[] exceptions) {
            Set<String> annotations = new HashSet<>();
            methods.add(new MethodModel(name, descriptor, access, annotations));
            return new MethodVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                    annotations.add(descriptor);
                    return null;
                }
            };
        }

        ClassModel result() {
            return new ClassModel(name, access, superName, interfaces, methods, fields, annotations);
        }
    }
}
