package dev.elitejar.core;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public record ObfuscationResult(
        Path output,
        Path mappingFile,
        int classCount,
        int renamedCount,
        boolean wroteFiles,
        Map<String, String> mappings,
        List<String> warnings) {
}
