package dev.elitejar.core;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** What one obfuscation run produced. */
public final class ObfuscationResult {

    private final Path output;
    private final Path mappingFile;
    private final int classCount;
    private final int renamedCount;
    private final boolean wroteFiles;
    private final Map<String, String> mappings;
    private final List<String> warnings;

    public ObfuscationResult(Path output, Path mappingFile, int classCount, int renamedCount,
                             boolean wroteFiles, Map<String, String> mappings,
                             List<String> warnings) {
        this.output = output;
        this.mappingFile = mappingFile;
        this.classCount = classCount;
        this.renamedCount = renamedCount;
        this.wroteFiles = wroteFiles;
        this.mappings = mappings;
        this.warnings = warnings;
    }

    public Path output() {
        return output;
    }

    public Path mappingFile() {
        return mappingFile;
    }

    public int classCount() {
        return classCount;
    }

    public int renamedCount() {
        return renamedCount;
    }

    public boolean wroteFiles() {
        return wroteFiles;
    }

    public Map<String, String> mappings() {
        return mappings;
    }

    public List<String> warnings() {
        return warnings;
    }
}
