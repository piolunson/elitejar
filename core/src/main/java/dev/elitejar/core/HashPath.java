package dev.elitejar.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Set;

/**
 * Package paths for renamed classes.
 *
 * <p>A class is renamed to a short name first ({@code Helper} → {@code bs}), then the package path
 * is derived from SHA-256 of the emitted class file names of its original package
 * ({@code bs.java}, ...). The original package never shows up in the jar, and because every
 * original package maps to exactly one new package, package-private and protected access between
 * the renamed classes of that package keeps working.
 */
final class HashPath {

    private HashPath() {
    }

    /** Lowercase hex SHA-256 over the given file names, one per line. */
    static String sha256(List<String> fileNames) {
        MessageDigest digest = newDigest();
        for (String fileName : fileNames) {
            digest.update(fileName.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) '\n');
        }
        return hex(digest.digest());
    }

    /** Lowercase hex SHA-256 of raw bytes, for example one class file. */
    static String sha256(byte[] content) {
        return hex(newDigest().digest(content));
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required but missing", e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            hex.append(Character.forDigit((b >> 4) & 0xF, 16));
            hex.append(Character.forDigit(b & 0xF, 16));
        }
        return hex.toString();
    }

    /** {@code ab/cd} from the first 4 hex chars, extended by 2 chars per collision. */
    static String packagePath(String hex, Set<String> taken) {
        for (int segments = 2; segments * 2 <= hex.length(); segments++) {
            StringBuilder path = new StringBuilder();
            for (int i = 0; i < segments; i++) {
                if (i > 0) {
                    path.append('/');
                }
                path.append(hex, i * 2, i * 2 + 2);
            }
            if (taken.add(path.toString())) {
                return path.toString();
            }
        }
        throw new IllegalStateException("could not find a free package path");
    }
}
