package dev.elitejar.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Deterministic short-name generator: same seed gives the same names. */
final class NameGenerator {

    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz";

    private static final Set<String> RESERVED = Collections.unmodifiableSet(new HashSet<>(
            Arrays.asList(
                    "do", "if", "for", "int", "new", "try", "var", "byte", "case", "char",
                    "else", "enum", "goto", "long", "null", "this", "true", "void", "false",
                    "final", "float", "short", "super", "throw", "while", "class", "const",
                    "break", "catch", "double", "import", "native", "public", "return",
                    "static", "switch", "throws", "boolean", "default", "extends", "finally",
                    "package", "private", "abstract", "continue", "strictfp", "volatile",
                    "interface", "protected", "transient", "implements", "instanceof",
                    "synchronized"
            )));

    private final Random random;

    NameGenerator(long seed) {
        this.random = new Random(seed);
    }

    static boolean isReserved(String name) {
        return RESERVED.contains(name);
    }

    String next() {
        int roll = random.nextInt(100);
        int length = roll < 60 ? 1 : roll < 90 ? 2 : 3;
        StringBuilder name = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            name.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return name.toString();
    }
}
