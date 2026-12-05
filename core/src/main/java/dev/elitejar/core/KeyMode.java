package dev.elitejar.core;

import java.util.Locale;

/**
 * How the key of a decryptor is derived.
 *
 * <p>String encryption works in groups: one decryptor serves a fixed number of class files
 * ({@code stringGroupSize}) and every group lives in its own hashed package under its own hashed
 * name. The key mode decides how the key of such a group is picked from the run seed.
 */
public enum KeyMode {

    /** One key for the whole jar, so every group decrypts with the same schedule. */
    SEED(0, "Seed", "one key for the whole jar"),

    /** A different key for every group of files. */
    SEPARATE(1, "Separate", "a new key for every group of files"),

    /** One key per original package, so classes of one category share it. */
    CATEGORY(2, "Category", "one key per package (category)"),

    /** The key comes from the obfuscated file names of the group (stage 3 names). */
    NAME(3, "Name", "key from the obfuscated file names");

    private final int id;
    private final String label;
    private final String hint;

    KeyMode(int id, String label, String hint) {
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

    /**
     * Parses {@code seed}, {@code separate}, {@code category} or {@code name}
     * (plus aliases such as {@code per-class}, {@code package} and {@code file}).
     */
    public static KeyMode fromId(String value) {
        String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        switch (text) {
            case "0":
            case "seed":
            case "global":
            case "one":
                return SEED;
            case "1":
            case "separate":
            case "per-class":
            case "perclass":
            case "each":
            case "own":
                return SEPARATE;
            case "2":
            case "category":
            case "package":
            case "group":
                return CATEGORY;
            case "3":
            case "name":
            case "file":
            case "filename":
            case "file-name":
                return NAME;
            default:
                throw new IllegalArgumentException(
                        "unknown string key mode: " + value
                                + " (use seed, separate, category or name)");
        }
    }

    @Override
    public String toString() {
        return label + " - " + hint;
    }
}
