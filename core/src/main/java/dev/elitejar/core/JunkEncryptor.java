package dev.elitejar.core;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.Map;
import java.util.Random;

/**
 * Stage 6: junk code.
 *
 * <p>Every method with a body gets a few straight-line junk blocks at its start: random
 * {@code int} and {@code long} arithmetic whose result is popped immediately. The block never
 * touches a local, never branches, never allocates and leaves the operand stack exactly as it
 * found it, so:
 * <ul>
 *   <li>existing stack map frames stay valid without {@code COMPUTE_FRAMES},</li>
 *   <li>constructors with an uninitialized {@code this} are safe,</li>
 *   <li>behaviour is unchanged; the JIT removes the dead arithmetic because nothing reads it.</li>
 * </ul>
 * The point is size and noise: a decompiler shows fake calculations in every method, which hides
 * the real ones and makes a quick read of the jar useless.
 *
 * <p>Classes older than {@link MathEncryptor#MIN_VERSION} are skipped, because they may not
 * accept {@code ldc} of an {@code int} and the pass does not risk a verifier error for them.
 */
final class JunkEncryptor {

    static final class Stats {
        final int blocks;
        final int methods;
        final int skipped;

        Stats(int blocks, int methods, int skipped) {
            this.blocks = blocks;
            this.methods = methods;
            this.skipped = skipped;
        }
    }

    private JunkEncryptor() {
    }

    static Stats run(Map<String, byte[]> classes, ObfuscatorOptions opts, JunkLayer layer) {
        if (layer == JunkLayer.OFF) {
            return new Stats(0, 0, 0);
        }

        int blocks = 0;
        int methods = 0;
        int skipped = 0;
        for (Map.Entry<String, byte[]> entry : classes.entrySet()) {
            String name = entry.getKey();
            if (!name.endsWith(".class") || name.endsWith("module-info.class")) {
                continue;
            }
            if (MathEncryptor.readVersion(entry.getValue()) < MathEncryptor.MIN_VERSION) {
                skipped++;
                continue;
            }
            int[] count = {0, 0};
            byte[] rewritten = rewrite(entry.getValue(), name, layer, opts.seed, count);
            if (rewritten != null && count[0] > 0) {
                entry.setValue(rewritten);
                blocks += count[0];
                methods += count[1];
            }
        }
        return new Stats(blocks, methods, skipped);
    }

    private static byte[] rewrite(byte[] bytes, String className, JunkLayer layer, long seed,
                                  int[] count) {
        ClassReader reader;
        try {
            reader = new ClassReader(bytes);
        } catch (RuntimeException e) {
            return null;
        }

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
                return new Inserter(visitor, layer, new Random(methodSeed), count);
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

    private static final class Inserter extends MethodVisitor {

        private final JunkLayer layer;
        private final Random random;
        private final int[] count;

        Inserter(MethodVisitor visitor, JunkLayer layer, Random random, int[] count) {
            super(Opcodes.ASM9, visitor);
            this.layer = layer;
            this.random = random;
            this.count = count;
        }

        @Override
        public void visitCode() {
            super.visitCode();
            int blocks = layer.blocksPerMethod();
            for (int i = 0; i < blocks; i++) {
                block(this, random);
                count[0]++;
            }
            count[1]++;
        }
    }

    // -------------------------------------------------------------------- junk

    private static void block(MethodVisitor mv, Random random) {
        if (random.nextBoolean()) {
            pushInt(mv, random.nextInt());
            pushInt(mv, random.nextInt());
            mv.visitInsn(Opcodes.IMUL);
            pushInt(mv, random.nextInt());
            mv.visitInsn(Opcodes.IADD);
            if (random.nextBoolean()) {
                pushInt(mv, random.nextInt());
                mv.visitInsn(Opcodes.IXOR);
            }
            mv.visitInsn(Opcodes.POP);
        } else {
            pushLong(mv, random.nextLong());
            pushLong(mv, random.nextLong());
            mv.visitInsn(Opcodes.LMUL);
            pushLong(mv, random.nextLong());
            mv.visitInsn(Opcodes.LADD);
            mv.visitInsn(Opcodes.POP2);
        }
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
