package dev.elitejar.core;

import java.util.Locale;

/**
 * Stage 9 of the pipeline: how far enum constant names are hidden.
 *
 * <p>{@link #SAFE} renames the constant fields of enums whose class itself is renamed, so code
 * outside the jar could not reference them by their old class name anyway. {@link #FULL} also
 * renames the constants of an enum whose class is kept, which is useful for a public API enum
 * but breaks external code that still writes {@code EnumType.CONSTANT}.
 *
 * <p>Only the field identifiers change. The name string passed to the enum constructor, and
 * with it {@code name()}, {@code valueOf()}, {@code ordinal()}, {@code values()} and enum
 * serialization, stay exactly as they were, so configuration files and network protocols keep
 * working.
 */
public enum EnumLayer {

    OFF(0, "Off", "enum constant names stay readable"),
    SAFE(1, "Safe", "constants of renamed enums only"),
    FULL(2, "Full", "constants of every enum in the jar");

    private final int id;
    private final String label;
    private final String hint;

    EnumLayer(int id, String label, String hint) {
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

    /** Parses {@code off}, {@code safe} or {@code full} (and a few aliases). */
    public static EnumLayer fromId(String value) {
        String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        switch (text) {
            case "0":
            case "off":
            case "none":
                return OFF;
            case "1":
            case "safe":
            case "renamed":
            case "light":
                return SAFE;
            case "2":
            case "full":
            case "all":
            case "strong":
            case "insane":
                return FULL;
            default:
                throw new IllegalArgumentException(
                        "unknown enum layer: " + value + " (use off, safe or full)");
        }
    }

    @Override
    public String toString() {
        return label + " - " + hint;
    }
}
