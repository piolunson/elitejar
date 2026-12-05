package dev.elitejar.core;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Stage 4: string encryption.
 *
 * <p>Every non-empty string constant in a method body is replaced with a Base64 payload that is
 * decrypted at runtime by a generated helper. Classes are handled in groups of
 * {@link ObfuscatorOptions#stringGroupSize}: one group shares one decryptor, but every group gets
 * its own copy of that helper, in a different hashed package under a different hashed name, so a
 * single delete cannot remove the protection.
 *
 * <p>Three strengths only change the key schedule, not the results:
 * <ul>
 *   <li><b>light</b>: one XOR key per payload,</li>
 *   <li><b>strong</b>: an index-keyed schedule ({@code (c ^ key) - i * mult}),</li>
 *   <li><b>insane</b>: a two-stage schedule plus a reversed payload.</li>
 * </ul>
 *
 * <p>Java 9+ compiles string concatenation into {@code invokedynamic} with the literal text inside
 * the recipe. Those sites are rewritten into a {@code StringBuilder} chain, so concatenated literals
 * are encrypted too.
 */
final class StringEncryptor {

    static final class Stats {
        final int encryptedStrings;
        final int decryptors;
        final int groups;
        final int skipped;

        Stats(int encryptedStrings, int decryptors, int groups, int skipped) {
            this.encryptedStrings = encryptedStrings;
            this.decryptors = decryptors;
            this.groups = groups;
            this.skipped = skipped;
        }
    }

    private static final String DECRYPT_DESC = "(Ljava/lang/String;)Ljava/lang/String;";
    private static final String CONCAT_FACTORY = "java/lang/invoke/StringConcatFactory";
    private static final String BUILDER = "java/lang/StringBuilder";

    /** A constant pool string cannot be longer than 65535 bytes, keep a safe margin. */
    private static final int MAX_PAYLOAD = 60_000;

    private StringEncryptor() {
    }

    static Stats run(Map<String, byte[]> classes,
                     Map<String, String> entryKeyByClass,
                     Map<String, String> finalNameByClass,
                     ObfuscatorOptions opts,
                     StringLayer layer) {
        KeyMode keyMode = opts.stringKey != null ? opts.stringKey : KeyMode.SEPARATE;
        int groupSize = Math.max(1, opts.stringGroupSize);
        int version = opts.classVersion;

        List<String> targets = new ArrayList<>();
        for (String name : entryKeyByClass.keySet()) {
            if (name.endsWith("module-info")) {
                continue;
            }
            if (Obfuscator.isProtected(name, opts.protectedPrefixes)) {
                continue;
            }
            targets.add(name);
        }

        List<List<String>> groups = new ArrayList<>();
        if (keyMode == KeyMode.CATEGORY) {
            Map<String, List<String>> byCategory = new LinkedHashMap<>();
            List<String> sorted = new ArrayList<>(targets);
            sorted.sort(Comparator.naturalOrder());
            for (String name : sorted) {
                byCategory.computeIfAbsent(ClassNames.packageOf(name), key -> new ArrayList<>())
                        .add(name);
            }
            for (List<String> bucket : byCategory.values()) {
                for (int i = 0; i < bucket.size(); i += groupSize) {
                    groups.add(new ArrayList<>(
                            bucket.subList(i, Math.min(bucket.size(), i + groupSize))));
                }
            }
        } else {
            List<String> sorted = new ArrayList<>(targets);
            sorted.sort(Comparator.comparing(name -> finalNameByClass.getOrDefault(name, name)));
            for (int i = 0; i < sorted.size(); i += groupSize) {
                groups.add(new ArrayList<>(
                        sorted.subList(i, Math.min(sorted.size(), i + groupSize))));
            }
        }

        Set<String> takenNames = new HashSet<>(finalNameByClass.values());
        Set<String> takenPackages = new HashSet<>();
        for (String name : finalNameByClass.values()) {
            String pkg = ClassNames.packageOf(name);
            if (!pkg.isEmpty()) {
                takenPackages.add(pkg);
            }
        }

        int encrypted = 0;
        int skipped = 0;
        int decryptors = 0;

        for (int index = 0; index < groups.size(); index++) {
            List<String> members = groups.get(index);
            List<String> fileNames = new ArrayList<>();
            Map<String, String> finalNames = new LinkedHashMap<>();
            for (String member : members) {
                String finalName = finalNameByClass.getOrDefault(member, member);
                finalNames.put(member, finalName);
                fileNames.add(finalName + ".java");
            }
            fileNames.sort(Comparator.naturalOrder());

            long keyBits = keyBits(opts, keyMode, index, members, fileNames);
            int key = (int) (keyBits & 0xFFFFL);
            int mult = (int) ((keyBits >>> 16) & 0xFFL) | 1;

            String id = sha256(opts.seed + "|" + keyBits + "|" + String.join("\n", fileNames));
            String simple = sha256(id + "|decryptor");
            while (takenNames.contains(simple)) {
                simple = sha256(simple + "|x");
            }
            takenNames.add(simple);
            String pkg = HashPath.packagePath(id, takenPackages);
            String owner = pkg + "/" + simple;
            String method = "m" + id.substring(0, 7);

            byte[] decryptor = decryptorClass(owner, method, key, mult, layer, version);
            classes.put(owner + ".class", decryptor);
            decryptors++;

            for (String member : members) {
                String entryKey = entryKeyByClass.get(member);
                byte[] bytes = classes.get(entryKey);
                if (bytes == null) {
                    continue;
                }
                int[] count = {0};
                byte[] rewritten = rewriteClass(bytes, owner, method, layer, key, mult, count);
                if (rewritten != null && count[0] > 0) {
                    classes.put(entryKey, rewritten);
                    encrypted += count[0];
                }
            }
        }

        return new Stats(encrypted, decryptors, groups.size(), skipped);
    }

    private static long keyBits(ObfuscatorOptions opts, KeyMode mode, int index,
                                List<String> members, List<String> fileNames) {
        String category = members.isEmpty() ? "" : ClassNames.packageOf(members.get(0));
        String material;
        switch (mode) {
            case SEED:
                material = "seed:" + opts.seed;
                break;
            case CATEGORY:
                material = "category:" + opts.seed + ":" + category;
                break;
            case NAME:
                material = "name:" + opts.seed + ":" + String.join("\n", fileNames);
                break;
            default:
                material = "separate:" + opts.seed + ":" + index;
                break;
        }
        return firstLong(sha256(material));
    }

    private static long firstLong(String hex) {
        return Long.parseUnsignedLong(hex.substring(0, 16), 16);
    }


    // --------------------------------------------------------------- encoding

    /** Base64 payload of 16-bit transformed chars, or {@code null} when it would be too large. */
    private static String encode(String value, StringLayer layer, int key, int mult) {
        int key2 = key & 0x7FFF;
        char[] chars = value.toCharArray();
        int length = chars.length;
        byte[] bytes = new byte[length * 2];
        for (int i = 0; i < length; i++) {
            int c = layer == StringLayer.INSANE ? chars[length - 1 - i] : chars[i];
            int v;
            switch (layer) {
                case LIGHT:
                    v = c ^ key;
                    break;
                case STRONG:
                    v = (c ^ key) - i * mult;
                    break;
                default:
                    v = (c + (i * 31 + key2)) ^ (key + i * mult);
                    break;
            }
            v &= 0xFFFF;
            bytes[i * 2] = (byte) (v >>> 8);
            bytes[i * 2 + 1] = (byte) v;
        }
        String payload = Base64.getEncoder().encodeToString(bytes);
        return payload.length() > MAX_PAYLOAD ? null : payload;
    }

    // --------------------------------------------------------------- rewriting

    private static byte[] rewriteClass(byte[] bytes, String owner, String method,
                                       StringLayer layer, int key, int mult, int[] count) {
        ClassReader reader;
        try {
            reader = new ClassReader(bytes);
        } catch (RuntimeException e) {
            return null;
        }

        Map<String, Integer> maxLocals = new HashMap<>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                String id = name + descriptor;
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMaxs(int stack, int locals) {
                        maxLocals.put(id, locals);
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG);

        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                MethodVisitor visitor = super.visitMethod(access, name, descriptor,
                        signature, exceptions);
                if ((access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                    return visitor;
                }
                int firstFree = maxLocals.getOrDefault(name + descriptor, 0);
                return new Rewriter(visitor, firstFree, owner, method, layer, key, mult, count);
            }
        }, 0);

        return writer.toByteArray();
    }

    private static final class Rewriter extends MethodVisitor {

        private final String owner;
        private final String method;
        private final StringLayer layer;
        private final int key;
        private final int mult;
        private final int[] count;
        private int nextLocal;

        Rewriter(MethodVisitor visitor, int firstFree, String owner, String method,
                 StringLayer layer, int key, int mult, int[] count) {
            super(Opcodes.ASM9, visitor);
            this.owner = owner;
            this.method = method;
            this.layer = layer;
            this.key = key;
            this.mult = mult;
            this.count = count;
            this.nextLocal = firstFree;
        }

        @Override
        public void visitLdcInsn(Object value) {
            if (value instanceof String && !((String) value).isEmpty()) {
                String literal = (String) value;
                String payload = encode(literal, layer, key, mult);
                if (payload != null) {
                    super.visitLdcInsn(payload);
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, owner, method,
                            DECRYPT_DESC, false);
                    count[0]++;
                    return;
                }
            }
            super.visitLdcInsn(value);
        }

        @Override
        public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap,
                                           Object... arguments) {
            if ("makeConcatWithConstants".equals(name)
                    && bootstrap != null
                    && CONCAT_FACTORY.equals(bootstrap.getOwner())
                    && rewriteConcat(descriptor, arguments)) {
                return;
            }
            super.visitInvokeDynamicInsn(name, descriptor, bootstrap, arguments);
        }

        /**
         * Turns {@code invokedynamic makeConcatWithConstants} into an explicit
         * {@code StringBuilder} chain: literal parts go through the decryptor, dynamic arguments
         * are appended through fresh local slots.
         */
        private boolean rewriteConcat(String descriptor, Object[] arguments) {
            if (arguments.length < 1 || !(arguments[0] instanceof String)) {
                return false;
            }
            String recipe = (String) arguments[0];
            Type[] argumentTypes = Type.getArgumentTypes(descriptor);
            for (Type type : argumentTypes) {
                if (appendDescriptor(type) == null) {
                    return false;
                }
            }

            List<Object> parts = new ArrayList<>();
            StringBuilder literal = new StringBuilder();
            int argumentIndex = 0;
            int constantIndex = 1;
            for (int i = 0; i < recipe.length(); i++) {
                char ch = recipe.charAt(i);
                if (ch == '\u0001') {
                    if (argumentIndex >= argumentTypes.length) {
                        return false;
                    }
                    if (literal.length() > 0) {
                        parts.add(literal.toString());
                        literal.setLength(0);
                    }
                    parts.add(argumentIndex++);
                } else if (ch == '\u0002') {
                    if (constantIndex >= arguments.length
                            || !(arguments[constantIndex] instanceof String)) {
                        return false;
                    }
                    literal.append((String) arguments[constantIndex]);
                    constantIndex++;
                } else {
                    literal.append(ch);
                }
            }
            if (literal.length() > 0) {
                parts.add(literal.toString());
            }
            if (argumentIndex != argumentTypes.length) {
                return false;
            }

            Map<String, String> encoded = new HashMap<>();
            int literalCount = 0;
            for (Object part : parts) {
                if (!(part instanceof String)) {
                    continue;
                }
                String value = (String) part;
                if (value.isEmpty()) {
                    continue;
                }
                String payload = encode(value, layer, key, mult);
                if (payload == null) {
                    return false;
                }
                encoded.put(value, payload);
                literalCount++;
            }
            if (literalCount == 0) {
                return false;
            }

            int[] locals = new int[argumentTypes.length];
            int slot = nextLocal;
            for (int i = 0; i < argumentTypes.length; i++) {
                locals[i] = slot;
                slot += argumentTypes[i].getSize();
            }
            nextLocal = slot;

            for (int i = argumentTypes.length - 1; i >= 0; i--) {
                super.visitVarInsn(argumentTypes[i].getOpcode(Opcodes.ISTORE), locals[i]);
            }
            super.visitTypeInsn(Opcodes.NEW, BUILDER);
            super.visitInsn(Opcodes.DUP);
            super.visitMethodInsn(Opcodes.INVOKESPECIAL, BUILDER, "<init>", "()V", false);

            for (Object part : parts) {
                if (part instanceof String) {
                    String value = (String) part;
                    if (value.isEmpty()) {
                        continue;
                    }
                    super.visitLdcInsn(encoded.get(value));
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, owner, method,
                            DECRYPT_DESC, false);
                    super.visitMethodInsn(Opcodes.INVOKEVIRTUAL, BUILDER, "append",
                            "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false);
                    count[0]++;
                } else {
                    int index = (Integer) part;
                    Type type = argumentTypes[index];
                    super.visitVarInsn(type.getOpcode(Opcodes.ILOAD), locals[index]);
                    super.visitMethodInsn(Opcodes.INVOKEVIRTUAL, BUILDER, "append",
                            appendDescriptor(type), false);
                }
            }
            super.visitMethodInsn(Opcodes.INVOKEVIRTUAL, BUILDER, "toString",
                    "()Ljava/lang/String;", false);
            return true;
        }

        private static String appendDescriptor(Type type) {
            switch (type.getSort()) {
                case Type.BOOLEAN:
                    return "(Z)Ljava/lang/StringBuilder;";
                case Type.CHAR:
                    return "(C)Ljava/lang/StringBuilder;";
                case Type.BYTE:
                case Type.SHORT:
                case Type.INT:
                    return "(I)Ljava/lang/StringBuilder;";
                case Type.FLOAT:
                    return "(F)Ljava/lang/StringBuilder;";
                case Type.LONG:
                    return "(J)Ljava/lang/StringBuilder;";
                case Type.DOUBLE:
                    return "(D)Ljava/lang/StringBuilder;";
                case Type.ARRAY:
                    return "(Ljava/lang/Object;)Ljava/lang/StringBuilder;";
                case Type.OBJECT:
                    return "Ljava/lang/String;".equals(type.getDescriptor())
                            ? "(Ljava/lang/String;)Ljava/lang/StringBuilder;"
                            : "(Ljava/lang/Object;)Ljava/lang/StringBuilder;";
                default:
                    return null;
            }
        }
    }

    // -------------------------------------------------------- decryptor classes

    private static byte[] decryptorClass(String internalName, String method,
                                         int key, int mult, StringLayer layer, int version) {
        int key2 = key & 0x7FFF;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(version, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
                internalName, null, "java/lang/Object", null);

        MethodVisitor init = writer.visitMethod(Opcodes.ACC_PRIVATE, "<init>", "()V",
                null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();

        MethodVisitor mv = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                method, DECRYPT_DESC, null, null);
        mv.visitCode();

        // byte[] b = Base64.getDecoder().decode(payload)
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/Base64", "getDecoder",
                "()Ljava/util/Base64$Decoder;", false);
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/util/Base64$Decoder", "decode",
                "(Ljava/lang/String;)[B", false);
        mv.visitVarInsn(Opcodes.ASTORE, 1);

        // char[] c = new char[b.length / 2]
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitInsn(Opcodes.ARRAYLENGTH);
        mv.visitInsn(Opcodes.ICONST_2);
        mv.visitInsn(Opcodes.IDIV);
        mv.visitIntInsn(Opcodes.NEWARRAY, Opcodes.T_CHAR);
        mv.visitVarInsn(Opcodes.ASTORE, 2);

        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitVarInsn(Opcodes.ISTORE, 3);

        org.objectweb.asm.Label loop = new org.objectweb.asm.Label();
        org.objectweb.asm.Label end = new org.objectweb.asm.Label();
        Object[] locals = {"java/lang/String", "[B", "[C", Opcodes.INTEGER};

        mv.visitLabel(loop);
        mv.visitFrame(Opcodes.F_FULL, 4, locals, 0, new Object[0]);
        mv.visitVarInsn(Opcodes.ILOAD, 3);
        mv.visitVarInsn(Opcodes.ALOAD, 2);
        mv.visitInsn(Opcodes.ARRAYLENGTH);
        mv.visitJumpInsn(Opcodes.IF_ICMPGE, end);

        mv.visitVarInsn(Opcodes.ALOAD, 2);
        mv.visitVarInsn(Opcodes.ILOAD, 3);

        // v = ((b[2i] & 0xFF) << 8) | (b[2i + 1] & 0xFF)
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitVarInsn(Opcodes.ILOAD, 3);
        mv.visitInsn(Opcodes.ICONST_2);
        mv.visitInsn(Opcodes.IMUL);
        mv.visitInsn(Opcodes.BALOAD);
        mv.visitIntInsn(Opcodes.SIPUSH, 255);
        mv.visitInsn(Opcodes.IAND);
        mv.visitIntInsn(Opcodes.BIPUSH, 8);
        mv.visitInsn(Opcodes.ISHL);
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitVarInsn(Opcodes.ILOAD, 3);
        mv.visitInsn(Opcodes.ICONST_2);
        mv.visitInsn(Opcodes.IMUL);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IADD);
        mv.visitInsn(Opcodes.BALOAD);
        mv.visitIntInsn(Opcodes.SIPUSH, 255);
        mv.visitInsn(Opcodes.IAND);
        mv.visitInsn(Opcodes.IOR);

        switch (layer) {
            case LIGHT: {
                mv.visitLdcInsn(key);
                mv.visitInsn(Opcodes.IXOR);
                break;
            }
            case STRONG: {
                mv.visitLdcInsn(mult);
                mv.visitVarInsn(Opcodes.ILOAD, 3);
                mv.visitInsn(Opcodes.IMUL);
                mv.visitInsn(Opcodes.IADD);
                mv.visitLdcInsn(key);
                mv.visitInsn(Opcodes.IXOR);
                break;
            }
            default: {
                mv.visitLdcInsn(key);
                mv.visitVarInsn(Opcodes.ILOAD, 3);
                mv.visitLdcInsn(mult);
                mv.visitInsn(Opcodes.IMUL);
                mv.visitInsn(Opcodes.IADD);
                mv.visitInsn(Opcodes.IXOR);
                mv.visitVarInsn(Opcodes.ILOAD, 3);
                mv.visitLdcInsn(31);
                mv.visitInsn(Opcodes.IMUL);
                mv.visitLdcInsn(key2);
                mv.visitInsn(Opcodes.IADD);
                mv.visitInsn(Opcodes.ISUB);
                break;
            }
        }
        mv.visitLdcInsn(0xFFFF);
        mv.visitInsn(Opcodes.IAND);
        mv.visitInsn(Opcodes.I2C);
        mv.visitInsn(Opcodes.CASTORE);

        mv.visitIincInsn(3, 1);
        mv.visitJumpInsn(Opcodes.GOTO, loop);
        mv.visitLabel(end);
        mv.visitFrame(Opcodes.F_FULL, 4, locals, 0, new Object[0]);

        if (layer == StringLayer.INSANE) {
            mv.visitTypeInsn(Opcodes.NEW, BUILDER);
            mv.visitInsn(Opcodes.DUP);
            mv.visitMethodInsn(Opcodes.INVOKESPECIAL, BUILDER, "<init>", "()V", false);
            mv.visitVarInsn(Opcodes.ALOAD, 2);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, BUILDER, "append",
                    "([C)Ljava/lang/StringBuilder;", false);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, BUILDER, "reverse",
                    "()Ljava/lang/StringBuilder;", false);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, BUILDER, "toString",
                    "()Ljava/lang/String;", false);
        } else {
            mv.visitTypeInsn(Opcodes.NEW, "java/lang/String");
            mv.visitInsn(Opcodes.DUP);
            mv.visitVarInsn(Opcodes.ALOAD, 2);
            mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/String", "<init>",
                    "([C)V", false);
        }
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static String sha256(String value) {
        return HashPath.sha256(value.getBytes(StandardCharsets.UTF_8));
    }
}
