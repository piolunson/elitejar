package dev.elitejar.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Settings for a single obfuscation run. CLI and GUI only fill this object.
 */
public final class ObfuscatorOptions {

    /** Packages we never rename. */
    public static final List<String> DEFAULT_PROTECTED = List.of(
            "java/", "javax/", "jdk/", "sun/", "com/sun/", "com/mojang/",
            "net/minecraft/", "net/fabricmc/", "net/minecraftforge/", "net/neoforged/",
            "org/spongepowered/", "org/apache/", "com/google/", "org/jetbrains/", "kotlin/"
    );

    public Path input;
    public Path output;
    public Path mappingFile;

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

    public long seed = 0L;
    public boolean dryRun = false;
    public boolean verbose = false;

    public Consumer<String> log = message -> {
    };
}
