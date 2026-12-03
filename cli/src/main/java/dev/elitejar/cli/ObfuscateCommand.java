package dev.elitejar.cli;

import dev.elitejar.core.ClassLayer;
import dev.elitejar.core.ObfuscationResult;
import dev.elitejar.core.Obfuscator;
import dev.elitejar.core.ObfuscatorOptions;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

@Command(
        name = "elitejar",
        mixinStandardHelpOptions = true,
        version = "elitejar 0.0.4",
        description = "JAR obfuscator (class renaming) for Fabric mods.",
        sortOptions = false
)
public final class ObfuscateCommand implements Callable<Integer> {

    @Option(names = {"-file", "-i", "--input"}, required = true, paramLabel = "<mod.jar>",
            description = "Input jar.")
    private Path input;

    @Option(names = {"-o", "--output"}, paramLabel = "<out.jar>",
            description = "Output jar (default: <name>-obf.jar).")
    private Path output;

    @Option(names = {"-m", "--mapping"}, paramLabel = "<mapping.txt>",
            description = "Mapping file (default: next to the output).")
    private Path mapping;

    @Option(names = "--keep", paramLabel = "<glob>",
            description = "Keep a class name (repeatable).")
    private List<String> keep = new ArrayList<>();

    @Option(names = "--rename", paramLabel = "<glob>",
            description = "Rename a class anyway (repeatable).")
    private List<String> rename = new ArrayList<>();

    @Option(names = "--no-autodetect",
            description = "Disable keep autodetection from mod metadata.")
    private boolean noAutodetect;

    @Option(names = "--layer", paramLabel = "<off|1|2>", defaultValue = "1",
            description = "Class encryption layer: 1 = SHA-256 package paths, "
                    + "2 = SHA-256 of the class bytes as the class name, off = original packages.")
    private String layer = "1";

    @Option(names = "--no-hash-packages", hidden = true,
            description = "Deprecated alias for --layer off.")
    private boolean noHashPackages;

    @Option(names = "--seed", paramLabel = "<n>",
            description = "Name generator seed (default 0).")
    private long seed;

    @Option(names = "--dry-run",
            description = "Print the plan, write nothing.")
    private boolean dryRun;

    @Option(names = {"-v", "--verbose"},
            description = "Verbose logs.")
    private boolean verbose;

    @Override
    public Integer call() {
        ClassLayer classLayer;
        try {
            classLayer = noHashPackages ? ClassLayer.OFF : ClassLayer.fromId(layer);
        } catch (IllegalArgumentException e) {
            System.err.println("error: " + e.getMessage());
            return 2;
        }

        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = input;
        options.output = output;
        options.mappingFile = mapping;
        options.keepPatterns.addAll(keep);
        options.renamePatterns.addAll(rename);
        options.autodetect = !noAutodetect;
        options.layer = classLayer;
        options.seed = seed;
        options.dryRun = dryRun;
        options.verbose = verbose;
        options.log = System.out::println;

        try {
            ObfuscationResult result = Obfuscator.run(options);
            for (String warning : result.warnings()) {
                System.out.println("warning: " + warning);
            }
            if (result.wroteFiles()) {
                System.out.println("output:  " + result.output());
                System.out.println("mapping: " + result.mappingFile());
            } else {
                System.out.println("dry run: nothing written");
            }
            return 0;
        } catch (IllegalArgumentException e) {
            System.err.println("error: " + e.getMessage());
            return 1;
        } catch (Exception e) {
            System.err.println("error: " + e.getMessage());
            if (verbose) {
                e.printStackTrace();
            }
            return 1;
        }
    }
}
