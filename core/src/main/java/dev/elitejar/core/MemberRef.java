package dev.elitejar.core;

/** One method or field of the jar: declaring class, name and descriptor. */
record MemberRef(String owner, String name, String descriptor) {

    @Override
    public String toString() {
        return ClassNames.dotted(owner) + "#" + name + descriptor;
    }
}
