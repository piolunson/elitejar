package dev.elitejar.core;

final class ClassNames {

    private ClassNames() {
    }

    static String dotted(String internalName) {
        return internalName.replace('/', '.');
    }

    static String simple(String internalName) {
        int slash = internalName.lastIndexOf('/');
        return slash < 0 ? internalName : internalName.substring(slash + 1);
    }

    static String packageOf(String internalName) {
        int slash = internalName.lastIndexOf('/');
        return slash < 0 ? "" : internalName.substring(0, slash);
    }
}
