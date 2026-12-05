package dev.elitejar.core;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.Map;
import java.util.Random;

/**
 * Stage 5: math encryption.
 *
 * <p>Every {@code int} and {@code long} constant pushed in a method body is replaced with an
 * equivalent arithmetic expression built from random operands:
 * <ul>
 *   <li><b>light</b>: {@code (a ^ b)},</li>
 *   <li><b>strong</b>: {@code (a * b) + c},</li>
 *   <li><b>insane</b>: {@code ((a * b) + c) ^ d}.</li>
 * </ul>
 * All operations are plain 32/64-bit arithmetic, so overflow wraps exactly like the original
 * constant and the result never changes. No helper class is needed: the expression is inlined
 * where the constant used to be, which means the protection travels with the method even if a
 * class is copied somewhere else.
 *
 * <p>{@code float} and {@code double} constants are left alone: rebuilding them from arithmetic
 * would change rounding and could alter behaviour. Annotation values, {@code constantValue}
 * fields, switch keys and {@code iinc} increments are not touched for the same reason.
 */
final class MathEncryptor {

    static final class Stats {
        final int constants;
        final int classes;
        final int skipped;

        Stats(int constants, int classes, int skipped) {
            this.constants = constants;
            this.classes = classes;
            this.skipped = skipped;
        }
    }

    /**
     * First class file version that allows {@code ldc} of an {@code int} constant in every
     * position this pass can produce. Older classes are left untouched instead of risking a
     * {@code VerifyError}.
     */
    static final int MIN_VERSION = 49;

    private MathEncryptor() {
    }

    static Stats run(Map<String, byte[]> classes, ObfuscatorOptions opts, MathLayer layer) {
        if (layer == MathLayer.OFF) {
            return new Stats(0, 0, 0);
        }

        String pin = MathPin.normalize(opts.mathPin);
        int classCount = classCount(classes);
        int constants = 0;
        int touched = 0;
        int skipped = 0;
        for (Map.Entry<String, byte[]> entry : classes.entrySet()) {
            String name = entry.getKey();
            if (!name.endsWith(".class") || name.endsWith("module-info.class")) {
                continue;
            }
            if (readVersion(entry.getValue()) < MIN_VERSION) {
                skipped++;
                continue;
            }
            int[] count = {0};
            byte[] rewritten = rewrite(entry.getValue(), name, layer, opts.seed, pin,
                    classCount, count);
            if (rewritten != null && count[0] > 0) {
                entry.setValue(rewritten);
                constants += count[0];
                touched++;
            }
        }
        return new Stats(constants, touched, skipped);
    }

    /** Number of class files in the project — the {@code c} input of the PIN formula. */
    private static int classCount(Map<String, byte[]> classes) {
        int count = 0;
        for (String name : classes.keySet()) {
            if (name.endsWith(".class") && !name.endsWith("module-info.class")) {
                count++;
            }
        }
        return count;
    }

    /** Major version from the class header, or 0 for bytes that are not a class file. */
    static int readVersion(byte[] bytes) {
        if (bytes == null || bytes.length < 8
                || (bytes[0] & 0xFF) != 0xCA || (bytes[1] & 0xFF) != 0xFE
                || (bytes[2] & 0xFF) != 0xBA || (bytes[3] & 0xFF) != 0xBE) {
            return 0;
        }
        return ((bytes[6] & 0xFF) << 8) | (bytes[7] & 0xFF);
    }

    private static byte[] rewrite(byte[] bytes, String className, MathLayer layer, long seed,
                                  String pin, int classCount, int[] count) {
        ClassReader reader;
        try {
            reader = new ClassReader(bytes);
        } catch (RuntimeException e) {
            return null;
        }

        int fileLength = bytes.length;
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
                long methodSeed = mix(seed + className.hashCode())
                        ^ ((long) (name + descriptor).hashCode() << 32);
                return new Rewriter(visitor, layer, methodSeed, pin, fileLength, classCount,
                        count);
            }
        }, 0);
        return writer.toByteArray();
    }

    private static long mix(long value) {
        long z = value + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static final class Rewriter extends MethodVisitor {

        private final MethodVisitor out;
        private final MathLayer layer;
        private final Random random;
        private final int[] count;
        private final long methodSeed;
        private final String pin;
        private final int fileLength;
        private final int classCount;

        Rewriter(MethodVisitor visitor, MathLayer layer, long methodSeed, String pin,
                 int fileLength, int classCount, int[] count) {
            super(Opcodes.ASM9, visitor);
            this.out = visitor;
            this.layer = layer;
            this.methodSeed = methodSeed;
            this.random = new Random(methodSeed);
            this.pin = pin;
            this.fileLength = fileLength;
            this.classCount = classCount;
            this.count = count;
        }

        /**
         * Plain mode keeps one Random per method, as before. PIN mode derives a fresh key from
         * the code and the number/file/project shape for every constant.
         */
        private Random randomFor(long value) {
            if (pin == null) {
                return random;
            }
            return new Random(methodSeed
                    ^ MathPin.key(pin, MathPin.sizeOf(value), fileLength, classCount));
        }

        @Override
        public void visitInsn(int opcode) {
            if (opcode >= Opcodes.ICONST_M1 && opcode <= Opcodes.ICONST_5) {
                emitInt(out, opcode - Opcodes.ICONST_0, layer, randomFor(opcode - Opcodes.ICONST_0));
                count[0]++;
                return;
            }
            if (opcode == Opcodes.LCONST_0 || opcode == Opcodes.LCONST_1) {
                long constant = opcode == Opcodes.LCONST_1 ? 1L : 0L;
                emitLong(out, constant, layer, randomFor(constant));
                count[0]++;
                return;
            }
            super.visitInsn(opcode);
        }

        @Override
        public void visitIntInsn(int opcode, int operand) {
            if (opcode == Opcodes.BIPUSH || opcode == Opcodes.SIPUSH) {
                emitInt(out, operand, layer, randomFor(operand));
                count[0]++;
                return;
            }
            super.visitIntInsn(opcode, operand);
        }

        @Override
        public void visitLdcInsn(Object value) {
            if (value instanceof Integer) {
                int number = (Integer) value;
                emitInt(out, number, layer, randomFor(number));
                count[0]++;
                return;
            }
            if (value instanceof Long) {
                long number = (Long) value;
                emitLong(out, number, layer, randomFor(number));
                count[0]++;
                return;
            }
            super.visitLdcInsn(value);
        }
    }

    // -------------------------------------------------------------- expressions

    private static void emitInt(MethodVisitor mv, int value, MathLayer layer, Random random) {
        switch (layer) {
            case LIGHT: {
                int a = nonZeroInt(random);
                int b = a ^ value;
                pushInt(mv, a);
                pushInt(mv, b);
                mv.visitInsn(Opcodes.IXOR);
                break;
            }
            case STRONG: {
                int a = nonZeroInt(random);
                int b = nonZeroInt(random);
                int c = value - a * b;
                pushInt(mv, a);
                pushInt(mv, b);
                mv.visitInsn(Opcodes.IMUL);
                pushInt(mv, c);
                mv.visitInsn(Opcodes.IADD);
                break;
            }
            default: {
                int a = nonZeroInt(random);
                int b = nonZeroInt(random);
                int product = a * b;
                int c = product == 0 ? 0x5EED : random.nextInt();
                int d = (product + c) ^ value;
                pushInt(mv, a);
                pushInt(mv, b);
                mv.visitInsn(Opcodes.IMUL);
                pushInt(mv, c);
                mv.visitInsn(Opcodes.IADD);
                pushInt(mv, d);
                mv.visitInsn(Opcodes.IXOR);
                break;
            }
        }
    }

    private static void emitLong(MethodVisitor mv, long value, MathLayer layer, Random random) {
        switch (layer) {
            case LIGHT: {
                long a = nonZeroLong(random);
                long b = a ^ value;
                pushLong(mv, a);
                pushLong(mv, b);
                mv.visitInsn(Opcodes.LXOR);
                break;
            }
            case STRONG: {
                long a = nonZeroLong(random);
                long b = nonZeroLong(random);
                long c = value - a * b;
                pushLong(mv, a);
                pushLong(mv, b);
                mv.visitInsn(Opcodes.LMUL);
                pushLong(mv, c);
                mv.visitInsn(Opcodes.LADD);
                break;
            }
            default: {
                long a = nonZeroLong(random);
                long b = nonZeroLong(random);
                long product = a * b;
                long c = product == 0L ? 0x5EEDL : random.nextLong();
                long d = (product + c) ^ value;
                pushLong(mv, a);
                pushLong(mv, b);
                mv.visitInsn(Opcodes.LMUL);
                pushLong(mv, c);
                mv.visitInsn(Opcodes.LADD);
                pushLong(mv, d);
                mv.visitInsn(Opcodes.LXOR);
                break;
            }
        }
    }

    private static int nonZeroInt(Random random) {
        int value = random.nextInt();
        return value == 0 ? 0x5EED : value;
    }

    private static long nonZeroLong(Random random) {
        long value = random.nextLong();
        return value == 0L ? 0x5EEDL : value;
    }

    private static void pushInt(MethodVisitor mv, int value) {
        if (value >= -1 && value <= 5) {
            mv.visitInsn(Opcodes.ICONST_0 + value);
        } else if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) {
            mv.visitIntInsn(Opcodes.BIPUSH, value);
        } else if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) {
            mv.visitIntInsn(Opcodes.SIPUSH, value);
        } else {
            mv.visitLdcInsn(value);
        }
    }

    private static void pushLong(MethodVisitor mv, long value) {
        if (value == 0L) {
            mv.visitInsn(Opcodes.LCONST_0);
        } else if (value == 1L) {
            mv.visitInsn(Opcodes.LCONST_1);
        } else {
            mv.visitLdcInsn(value);
        }
    }
}
