package dev.elitejar.core;

import java.util.Locale;

/**
 * Stage 6 of the pipeline: how much dead arithmetic is injected into every method.
 *
 * <p>The junk is straight-line and stack-balanced: it computes random values and throws them
 * away. No new branches, locals or helper classes are created, so the verifier and the existing
 * stack map frames stay untouched. A JIT removes the work again because nothing observes it.
 */
public enum JunkLayer {

    OFF(0, "Off", "no junk code"),
    LIGHT(1, "Light", "one junk block per method"),
    STRONG(2, "Strong", "two junk blocks per method"),
    INSANE(3, "Insane", "four junk blocks per method");

    private final int id;
    private final String label;
    private final String hint;

    JunkLayer(int id, String label, String hint) {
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

    /** Number of junk blocks inserted at the start of every method. */
    public int blocksPerMethod() {
        switch (this) {
            case OFF:
                return 0;
            case LIGHT:
                return 1;
            case STRONG:
                return 2;
            default:
                return 4;
        }
    }

    /** Parses {@code off}, {@code light}, {@code strong} or {@code insane} (and a few aliases). */
    public static JunkLayer fromId(String value) {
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
                        "unknown junk layer: " + value + " (use off, light, strong or insane)");
        }
    }

    @Override
    public String toString() {
        return label + " - " + hint;
    }
}
