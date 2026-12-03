package dev.elitejar.cli;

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
        version = "elitejar 0.0.0",
        description = "Obfuskator JAR-ów (rename klas) dla modów Fabric.",
        sortOptions = false
)
public final class ObfuscateCommand implements Callable<Integer> {

    @Option(names = {"-file", "-i", "--input"}, required = true, paramLabel = "<mod.jar>",
            description = "Wejściowy jar.")
    private Path input;

    @Option(names = {"-o", "--output"}, paramLabel = "<out.jar>",
            description = "Wyjściowy jar (domyślnie <nazwa>-obf.jar).")
    private Path output;

    @Option(names = {"-m", "--mapping"}, paramLabel = "<mapping.txt>",
            description = "Plik mapowania (domyślnie obok wyjścia).")
    private Path mapping;

    @Option(names = "--keep", paramLabel = "<glob>",
            description = "Zachowaj nazwę klasy (można wielokrotnie).")
    private List<String> keep = new ArrayList<>();

    @Option(names = "--rename", paramLabel = "<glob>",
            description = "Przemianuj klasę mimo autodetekcji (można wielokrotnie).")
    private List<String> rename = new ArrayList<>();

    @Option(names = "--no-autodetect",
            description = "Wyłącz autodetekcję keep z metadanych moda.")
    private boolean noAutodetect;

    @Option(names = "--seed", paramLabel = "<n>",
            description = "Ziarno generatora nazw (domyślnie 0).")
    private long seed;

    @Option(names = "--dry-run",
            description = "Pokaż plan, nie zapisuj plików.")
    private boolean dryRun;

    @Option(names = {"-v", "--verbose"},
            description = "Szczegółowe logi.")
    private boolean verbose;

    @Override
    public Integer call() {
        ObfuscatorOptions options = new ObfuscatorOptions();
        options.input = input;
        options.output = output;
        options.mappingFile = mapping;
        options.keepPatterns.addAll(keep);
        options.renamePatterns.addAll(rename);
        options.autodetect = !noAutodetect;
        options.seed = seed;
        options.dryRun = dryRun;
        options.verbose = verbose;
        options.log = System.out::println;

        try {
            ObfuscationResult result = Obfuscator.run(options);
            for (String warning : result.warnings()) {
                System.out.println("uwaga: " + warning);
            }
            if (result.wroteFiles()) {
                System.out.println("wyjście: " + result.output());
                System.out.println("mapping: " + result.mappingFile());
            } else {
                System.out.println("dry-run: nic nie zapisano");
            }
            return 0;
        } catch (IllegalArgumentException e) {
            System.err.println("błąd: " + e.getMessage());
            return 1;
        } catch (Exception e) {
            System.err.println("błąd: " + e.getMessage());
            if (verbose) {
                e.printStackTrace();
            }
            return 1;
        }
    }
}
