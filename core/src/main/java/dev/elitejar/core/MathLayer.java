package dev.elitejar.core;

import java.util.Locale;

/**
 * Stage 5 of the pipeline: what numeric constants are replaced with.
 *
 * <p>Every {@code int} and {@code long} constant in a method body is turned into an arithmetic
 * expression that evaluates to the same number, so a decompiler shows math instead of the original
 * value. The three strengths only change how many operands and operations the expression has; the
 * runtime result is always identical.
 */
public enum MathLayer {

    OFF(0, "Off", "numbers stay readable"),
    LIGHT(1, "Light", "two-operand expressions"),
    STRONG(2, "Strong", "three-operand expressions"),
    INSANE(3, "Insane", "nested four-operand expressions");

    private final int id;
    private final String label;
    private final String hint;

    MathLayer(int id, String label, String hint) {
        this.id = id;
        this.label = label;
        this.hint = hint;
    }

    public int id() {
        return id;
    }

    public String label() {
        return label;
    }

    public String hint() {
        return hint;
    }

    /** Parses {@code off}, {@code light}, {@code strong} or {@code insane} (and a few aliases). */
    public static MathLayer fromId(String value) {
        String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        switch (text) {
            case "0":
            case "off":
            case "none":
                return OFF;
            case "1":
            case "light":
            case "easy":
            case "low":
                return LIGHT;
            case "2":
            case "strong":
            case "normal":
            case "medium":
                return STRONG;
            case "3":
            case "insane":
            case "hard":
            case "max":
                return INSANE;
            default:
                throw new IllegalArgumentException(
                        "unknown math layer: " + value + " (use off, light, strong or insane)");
        }
    }

    @Override
    public String toString() {
        return label + " - " + hint;
    }
}
