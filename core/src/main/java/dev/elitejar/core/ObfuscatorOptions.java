package dev.elitejar.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Settings for a single obfuscation run. CLI and GUI only fill this object.
 */
public final class ObfuscatorOptions {

    /** Packages we never rename. */
    public static final List<String> DEFAULT_PROTECTED = Collections.unmodifiableList(
            Arrays.asList(
                    "java/", "javax/", "jdk/", "sun/", "com/sun/", "com/mojang/",
                    "net/minecraft/", "net/fabricmc/", "net/minecraftforge/", "net/neoforged/",
                    "org/spongepowered/", "org/apache/", "com/google/", "org/jetbrains/",
                    "kotlin/"
            ));

    public Path input;
    public Path output;
    public Path mappingFile;

    /**
     * Optional Tiny v2 mappings (a Yarn {@code -v2} jar or a {@code .tiny} file). Classes and
     * members the mappings know belong to Minecraft, not to the mod, so they are never renamed;
     * the readable {@code named} name is noted in the mapping file.
     */
    public Path yarn;

    /** Globs of classes that keep their original names. */
    public final List<String> keepPatterns = new ArrayList<>();

    /** Globs of classes renamed even if autodetection would keep them. */
    public final List<String> renamePatterns = new ArrayList<>();

    public final List<String> protectedPrefixes = new ArrayList<>(DEFAULT_PROTECTED);

    public boolean autodetect = true;

    /**
     * Class encryption layer: {@link ClassLayer#LAYER_1} hashes the package paths from the new
     * class file names, {@link ClassLayer#LAYER_2} names classes with the SHA-256 of their original
     * class file bytes, {@link ClassLayer#OFF} keeps the original packages.
     */
    public ClassLayer layer = ClassLayer.LAYER_1;

    /**
     * Stage 4: string encryption strength. {@link StringLayer#OFF} leaves every string readable.
     */
    public StringLayer strings = StringLayer.OFF;

    /** How the key of a decryptor group is derived. */
    public KeyMode stringKey = KeyMode.SEPARATE;

    /**
     * Number of class files that share one decryptor. Each group still gets its own copy of the
     * decryptor, in its own hashed package and under its own hashed name.
     */
    public int stringGroupSize = 8;

    /**
     * Stage 5: math encryption strength. Every {@code int}/{@code long} constant becomes an
     * equivalent arithmetic expression; {@link MathLayer#OFF} leaves the numbers readable.
     */
    public MathLayer math = MathLayer.STRONG;

    /**
     * Optional PIN code for stage 5. When set, the operands of every constant are derived from
     * the code and the project shape (digits of the number, class file length, class count)
     * instead of the run seed. Empty disables PIN mode.
     */
    public String mathPin = "";

    /**
     * Stage 6: junk code strength. Straight-line dead arithmetic is inserted at the start of
     * every method; {@link JunkLayer#OFF} leaves the methods alone.
     */
    public JunkLayer junk = JunkLayer.STRONG;

    /**
     * Stage 7: method renaming strength. {@link MemberLayer#OFF} leaves every method name as it
     * is, {@link MemberLayer#SAFE} renames private methods, {@link MemberLayer#FULL} also renames
     * non-private methods whose whole type hierarchy is inside the jar.
     */
    public MemberLayer methods = MemberLayer.OFF;

    /**
     * Stage 8: field renaming strength, with the same three levels as {@link #methods}.
     */
    public MemberLayer fields = MemberLayer.OFF;

    /**
     * Stage 9: enum constant encryption. {@link EnumLayer#SAFE} renames the constant fields of
     * enums whose class is renamed, {@link EnumLayer#FULL} also does it for kept enum classes.
     * The runtime names ({@code name()}, {@code valueOf()}) never change.
     */
    public EnumLayer enums = EnumLayer.OFF;

    /** Globs of members that keep their names, written as {@code fully.qualified.Owner#name}. */
    public final List<String> keepMemberPatterns = new ArrayList<>();

    /** Class file version of generated decryptors (52 = Java 8, runs everywhere). */
    public int classVersion = 52;

    public long seed = 0L;
    public boolean dryRun = false;
    public boolean verbose = false;

    public Consumer<String> log = message -> {
    };
}
