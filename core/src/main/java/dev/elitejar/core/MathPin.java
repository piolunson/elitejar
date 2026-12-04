package dev.elitejar.core;

/**
 * PIN mode of stage 5.
 *
 * <p>With a PIN set, math encryption does not take its operands from the plain run seed. For
 * every constant it evaluates {@code mega(a, b, c)}, a sin/cos hash, where:
 * <ul>
 *   <li>{@code a} is the number of decimal digits of the constant,</li>
 *   <li>{@code b} is the length of the class file in bytes,</li>
 *   <li>{@code c} is the number of class files (the {@code .java} files of the project) in the
 *       jar.</li>
 * </ul>
 * The hash is mixed with the PIN code, so the same PIN on the same jar reproduces the same
 * expressions while a different PIN or a different project shape produces different ones. An
 * empty PIN keeps the old seed-only behaviour.
 */
final class MathPin {

    private MathPin() {
    }

    /** Trimmed PIN, or {@code null} when PIN mode is off. */
    static String normalize(String pin) {
        if (pin == null) {
            return null;
        }
        String trimmed = pin.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static boolean isEnabled(String pin) {
        return normalize(pin) != null;
    }

    /** Decimal digits of the absolute value — the {@code a} input of the formula. */
    static int sizeOf(long value) {
        long magnitude = value == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(value);
        int digits = 1;
        while (magnitude >= 10L) {
            magnitude /= 10L;
            digits++;
        }
        return digits;
    }

    /** Key for one constant: the PIN mixed with the hash of the number/file/project shape. */
    static long key(String pin, int numberSize, int fileLength, int classCount) {
        long shape = Double.doubleToLongBits(mega(numberSize, fileLength, classCount));
        return mix(pinHash(pin) ^ shape);
    }

    /**
     * The requested {@code mega} hash. {@link StrictMath} keeps the result identical on every
     * JVM, unlike platform libm implementations.
     */
    static double mega(int a, int b, int c) {
        double p = StrictMath.sin(
                12.9898 * a + 78.233 * b + 37.719 * c
                        + StrictMath.sin(0.314 * a + 0.271 * b + 0.161 * c) * 17.13
                        + StrictMath.cos(0.013 * a * b + 0.017 * b * c + 0.019 * c * a) * 11.71);

        double q = StrictMath.cos(
                4.898 * a + 7.233 * b + 3.719 * c
                        + StrictMath.cos(0.271 * a + 0.314 * b + 0.161 * c) * 13.37
                        + StrictMath.sin(0.023 * a * b + 0.029 * b * c + 0.031 * c * a) * 19.19);

        double r = StrictMath.sin(
                0.0007 * (a + 1.234) * (b + 2.345) * (c + 3.456)
                        + 0.0031 * a * a
                        + 0.0057 * b * b
                        + 0.0093 * c * c);

        double h = 43758.5453 * p
                + 24634.6345 * q
                + 13579.2468 * r
                + 97.13 * a
                + 57.31 * b
                + 31.79 * c;

        h = h - StrictMath.floor(h);
        return StrictMath.floor(h * 100) / 10;
    }

    private static long pinHash(String pin) {
        long hash = 0xCBF29CE484222325L;
        for (int i = 0; i < pin.length(); i++) {
            hash ^= pin.charAt(i);
            hash *= 0x100000001B3L;
        }
        return hash;
    }

    private static long mix(long value) {
        long z = value + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
