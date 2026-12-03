package dev.elitejar.core;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** File-name helpers shared by the apps that write jars into a user folder. */
public final class FileNames {

    private FileNames() {
    }

    /**
     * Returns {@code name} when it is free, otherwise a numeric prefix is added so nothing is
     * overwritten: {@code 2name}, then {@code 3name}, and so on.
     */
    public static String freeName(String name, Collection<String> taken) {
        Set<String> used = new HashSet<>(taken);
        if (!used.contains(name)) {
            return name;
        }
        for (int index = 2; index < 10_000; index++) {
            String candidate = index + name;
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("no free name for " + name);
    }
}
