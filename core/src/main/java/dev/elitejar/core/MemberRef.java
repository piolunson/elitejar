package dev.elitejar.core;

import java.util.Objects;

/** One method or field of the jar: declaring class, name and descriptor. */
final class MemberRef {

    private final String owner;
    private final String name;
    private final String descriptor;

    MemberRef(String owner, String name, String descriptor) {
        this.owner = owner;
        this.name = name;
        this.descriptor = descriptor;
    }

    String owner() {
        return owner;
    }

    String name() {
        return name;
    }

    String descriptor() {
        return descriptor;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof MemberRef)) {
            return false;
        }
        MemberRef that = (MemberRef) other;
        return owner.equals(that.owner)
                && name.equals(that.name)
                && descriptor.equals(that.descriptor);
    }

    @Override
    public int hashCode() {
        return Objects.hash(owner, name, descriptor);
    }

    @Override
    public String toString() {
        return ClassNames.dotted(owner) + "#" + name + descriptor;
    }
}
