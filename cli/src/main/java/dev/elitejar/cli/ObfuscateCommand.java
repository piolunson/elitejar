package dev.elitejar.cli;

import dev.elitejar.core.ClassLayer;
import dev.elitejar.core.EnumLayer;
import dev.elitejar.core.JunkLayer;
import dev.elitejar.core.KeyMode;
import dev.elitejar.core.MathLayer;
import dev.elitejar.core.MemberLayer;
import dev.elitejar.core.ObfuscationResult;
import dev.elitejar.core.Obfuscator;
import dev.elitejar.core.ObfuscatorOptions;
import dev.elitejar.core.StringLayer;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

@Command(
        name = "elitejar",
        mixinStandardHelpOptions = true,
        version = "elitejar 0.3.3",
        description = "JAR obfuscator (class, method, field and enum constant renaming, "
                + "string/math encryption, junk code) for Fabric mods.",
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

    @Option(names = "--strings", paramLabel = "<off|light|strong|insane>", defaultValue = "strong",
            description = "String encryption strength (stage 4): light = one key, "
                    + "strong = index-keyed, insane = two-stage key schedule, off = readable.")
    private String strings = "strong";

    @Option(names = "--string-key", paramLabel = "<seed|separate|category|name>",
            defaultValue = "separate",
            description = "Key mode of the string decryptors: seed = one key for the jar, "
                    + "separate = one per group, category = one per package, "
                    + "name = from the obfuscated file names.")
    private String stringKey = "separate";

    @Option(names = "--string-group", paramLabel = "<n>", defaultValue = "8",
            description = "How many class files share one decryptor (default 8).")
    private int stringGroup = 8;

    @Option(names = "--math", paramLabel = "<off|light|strong|insane>", defaultValue = "strong",
            description = "Math encryption strength (stage 5): int/long constants become an "
                    + "equivalent arithmetic expression; off leaves the numbers readable.")
    private String math = "strong";

    @Option(names = "--math-pin", paramLabel = "<code>",
            description = "PIN mode for math encryption (stage 5): operands are derived from "
                    + "the code plus the number, class file and project size; leave out to "
                    + "disable.")
    private String mathPin = "";

    @Option(names = "--junk", paramLabel = "<off|light|strong|insane>", defaultValue = "strong",
            description = "Junk code (stage 6): straight-line dead arithmetic at the start of "
                    + "every method; off leaves the methods alone.")
    private String junk = "strong";

    @Option(names = "--methods", paramLabel = "<off|safe|full>", defaultValue = "off",
            description = "Method renaming (stage 7): safe = private methods only, "
                    + "full = every method whose whole hierarchy is in the jar, off = unchanged.")
    private String methods = "off";

    @Option(names = "--fields", paramLabel = "<off|safe|full>", defaultValue = "off",
            description = "Field renaming (stage 8): safe = private fields only, "
                    + "full = every field of a renamed class, off = unchanged.")
    private String fields = "off";

    @Option(names = "--enums", paramLabel = "<off|safe|full>", defaultValue = "off",
            description = "Enum constant encryption (stage 9): safe = constants of renamed "
                    + "enums only, full = constants of every enum in the jar, off = unchanged. "
                    + "name(), valueOf() and ordinal() keep working.")
    private String enums = "off";

    @Option(names = "--yarn", paramLabel = "<yarn-v2.jar|mappings.tiny>",
            description = "Yarn (Tiny v2) mappings: every class and member they know belongs "
                    + "to Minecraft and keeps its name, and the readable name is noted in the "
                    + "mapping file.")
    private Path yarn;

    @Option(names = "--keep-members", paramLabel = "<owner#name>",
            description = "Keep a method or field name, e.g. com.example.Mod#setup (repeatable).")
    private List<String> keepMembers = new ArrayList<>();

    @Option(names = "--seed", paramLabel = "<n>",
            description = "Name generator and key seed (default 0).")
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
        StringLayer stringLayer;
        KeyMode keyMode;
        MathLayer mathLayer;
        JunkLayer junkLayer;
        MemberLayer methodLayer;
        MemberLayer fieldLayer;
        EnumLayer enumLayer;
        try {
            classLayer = noHashPackages ? ClassLayer.OFF : ClassLayer.fromId(layer);
            stringLayer = StringLayer.fromId(strings);
            keyMode = KeyMode.fromId(stringKey);
            mathLayer = MathLayer.fromId(math);
            junkLayer = JunkLayer.fromId(junk);
            methodLayer = MemberLayer.fromId(methods);
            fieldLayer = MemberLayer.fromId(fields);
            enumLayer = EnumLayer.fromId(enums);
        } catch (IllegalArgumentException e) {
            System.err.println("error: " + e.getMessage());
            return 2;
        }
        if (stringGroup < 1) {
            System.err.println("error: --string-group must be 1 or more");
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
        options.strings = stringLayer;
        options.stringKey = keyMode;
        options.stringGroupSize = stringGroup;
        options.math = mathLayer;
        options.mathPin = mathPin;
        options.junk = junkLayer;
        options.methods = methodLayer;
        options.fields = fieldLayer;
        options.enums = enumLayer;
        options.keepMemberPatterns.addAll(keepMembers);
        options.yarn = yarn;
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
