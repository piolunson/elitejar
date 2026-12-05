package dev.elitejar.core;

import java.util.Locale;

/**
 * Stage 4 of the pipeline: how hard the string constants are to read.
 *
 * <p>The length of the encrypted payload and the kind of value it stores never change; only the
 * key schedule and the number of transformations differ. Every class asks a generated decryptor
 * for the plaintext at runtime, so tools that only scan constant pools see Base64 noise.
 */
public enum StringLayer {

    OFF(0, "Off", "strings stay readable"),
    LIGHT(1, "Light", "single key, Base64 payload"),
    STRONG(2, "Strong", "index-keyed payload"),
    INSANE(3, "Insane", "two-stage key schedule, reversed payload");

    private final int id;
    private final String label;
    private final String hint;

    StringLayer(int id, String label, String hint) {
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
    public static StringLayer fromId(String value) {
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
                        "unknown string layer: " + value + " (use off, light, strong or insane)");
        }
    }

    @Override
    public String toString() {
        return label + " - " + hint;
    }
}
