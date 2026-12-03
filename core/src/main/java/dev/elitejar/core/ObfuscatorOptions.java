package dev.elitejar.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Ustawienia jednego przebiegu obfuskacji. Wszystko, co da się ustawić, jest tutaj —
 * CLI i GUI tylko wypełniają ten obiekt.
 */
public final class ObfuscatorOptions {

    /** Pakiety, których nigdy nie ruszamy. */
    public static final List<String> DEFAULT_PROTECTED = List.of(
            "java/", "javax/", "jdk/", "sun/", "com/sun/", "com/mojang/",
            "net/minecraft/", "net/fabricmc/", "net/minecraftforge/", "net/neoforged/",
            "org/spongepowered/", "org/apache/", "com/google/", "org/jetbrains/", "kotlin/"
    );

    public Path input;
    public Path output;
    public Path mappingFile;

    /** Globy klas, które mają zostać z oryginalną nazwą. */
    public final List<String> keepPatterns = new ArrayList<>();

    /** Globy klas, które mają zostać przemianowane mimo autodetekcji. */
    public final List<String> renamePatterns = new ArrayList<>();

    public final List<String> protectedPrefixes = new ArrayList<>(DEFAULT_PROTECTED);

    public boolean autodetect = true;
    public long seed = 0L;
    public boolean dryRun = false;
    public boolean verbose = false;

    public Consumer<String> log = message -> {
    };
}
