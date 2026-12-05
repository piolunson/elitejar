package dev.elitejar.core;

import java.util.Locale;

/**
 * How renamed classes get their new names and package paths.
 *
 * <p>{@link #OFF} keeps the original packages and only changes the class names. {@link #LAYER_1}
 * derives the package path from SHA-256 of the new class file names. {@link #LAYER_2} uses the
 * SHA-256 of the original class file bytes as the class name, and other classes reference it
 * through that hash.
 */
public enum ClassLayer {

    OFF(0, "off"),
    LAYER_1(1, "layer 1 (SHA-256 package paths)"),
    LAYER_2(2, "layer 2 (SHA-256 of class bytes)");

    private final int id;
    private final String label;

    ClassLayer(int id, String label) {
        this.id = id;
        this.label = label;
    }

    public int id() {
        return id;
    }

    public String label() {
        return label;
    }

    /** Parses {@code off}, {@code 1} or {@code 2} (and a few aliases). */
    public static ClassLayer fromId(String value) {
        String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        switch (text) {
            case "0":
            case "off":
            case "none":
                return OFF;
            case "1":
            case "layer1":
            case "layer-1":
            case "layer_1":
            case "one":
                return LAYER_1;
            case "2":
            case "layer2":
            case "layer-2":
            case "layer_2":
            case "two":
                return LAYER_2;
            default:
                throw new IllegalArgumentException(
                        "unknown class layer: " + value + " (use off, 1 or 2)");
        }
    }
}
