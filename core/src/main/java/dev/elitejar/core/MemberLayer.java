package dev.elitejar.core;

import java.util.Locale;

/**
 * Stages 7 and 8 of the pipeline: how far method and field names are renamed.
 *
 * <p>{@link #SAFE} only touches private members, which cannot take part in an override. {@link
 * #FULL} also renames non-private members of classes whose whole type hierarchy lives in the jar,
 * so every override and every call site is renamed together. Classes that extend Minecraft or
 * library types keep their non-private member names, because those declarations are not visible.
 */
public enum MemberLayer {

    OFF(0, "Off", "member names stay readable"),
    SAFE(1, "Safe", "private members only"),
    FULL(2, "Full", "every member whose hierarchy is known");

    private final int id;
    private final String label;
    private final String hint;

    MemberLayer(int id, String label, String hint) {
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
    public static MemberLayer fromId(String value) {
        String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        switch (text) {
            case "0":
            case "off":
            case "none":
                return OFF;
            case "1":
            case "safe":
            case "private":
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
                        "unknown member layer: " + value + " (use off, safe or full)");
        }
    }

    @Override
    public String toString() {
        return label + " - " + hint;
    }
}
