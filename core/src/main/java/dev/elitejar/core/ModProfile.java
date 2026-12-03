package dev.elitejar.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads a jar once and reports what kind of module it is, so the GUI and the
 * Android app can choose defaults without asking the user.
 */
public final class ModProfile {

    public record Profile(
            String loader,
            String modId,
            String modName,
            String version,
            int classCount,
            int entrypointCount,
            int mixinCount,
            String accessWidener,
            Map<String, String> kept,
            List<String> warnings) {

        /** True when the jar carries loader metadata. */
        public boolean isMod() {
            return !"Plain JAR".equals(loader);
        }
    }

    private static final Pattern MOD_ID = Pattern.compile("(?m)^\\s*modId\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern DISPLAY_NAME = Pattern.compile("(?m)^\\s*displayName\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern VERSION = Pattern.compile("(?m)^\\s*version\\s*=\\s*[\"']([^\"']+)[\"']");

    private ModProfile() {
    }

    public static Profile scan(Path jar) throws IOException {
        Map<String, byte[]> meta = new LinkedHashMap<>();
        int classCount = 0;

        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (name.endsWith(".class")) {
                    classCount++;
                    continue;
                }
                if (isMetadata(name)) {
                    try (InputStream in = zip.getInputStream(entry)) {
                        meta.put(name, in.readAllBytes());
                    }
                }
            }
        }

        KeepDetector.Scan scan = KeepDetector.scan(meta);
        List<String> warnings = new ArrayList<>(scan.warnings());

        String loader = "Plain JAR";
        String modId = "";
        String modName = "";
        String version = "";
        int entrypoints = 0;
        String accessWidener = "";
        Set<String> mixins = new LinkedHashSet<>();

        for (String name : meta.keySet()) {
            if (name.endsWith(".mixins.json")) {
                mixins.add(name);
            }
        }

        byte[] fabric = meta.get("fabric.mod.json");
        byte[] quilt = meta.get("quilt.mod.json");
        byte[] forge = meta.get("META-INF/mods.toml");
        byte[] neoForge = meta.get("META-INF/neoforge.mods.toml");

        if (fabric != null) {
            loader = "Fabric";
            try {
                JsonObject root = JsonParser.parseString(text(fabric)).getAsJsonObject();
                modId = string(root, "id");
                modName = string(root, "name");
                version = string(root, "version");
                accessWidener = string(root, "accessWidener");
                entrypoints = countEntrypoints(root.get("entrypoints"));
                collectNames(root.get("mixins"), mixins);
            } catch (RuntimeException e) {
                warnings.add("failed to parse fabric.mod.json: " + e.getMessage());
            }
        } else if (quilt != null) {
            loader = "Quilt";
            try {
                JsonObject root = JsonParser.parseString(text(quilt)).getAsJsonObject();
                JsonObject loaderBlock = root.has("quilt_loader") && root.get("quilt_loader").isJsonObject()
                        ? root.getAsJsonObject("quilt_loader")
                        : root;
                modId = string(loaderBlock, "id");
                version = string(loaderBlock, "version");
                if (loaderBlock.has("metadata") && loaderBlock.get("metadata").isJsonObject()) {
                    modName = string(loaderBlock.getAsJsonObject("metadata"), "name");
                }
                collectNames(root.get("mixin"), mixins);
            } catch (RuntimeException e) {
                warnings.add("failed to parse quilt.mod.json: " + e.getMessage());
            }
        } else if (neoForge != null || forge != null) {
            boolean neo = neoForge != null;
            loader = neo ? "NeoForge" : "Forge";
            String toml = text(neo ? neoForge : forge);
            modId = firstGroup(MOD_ID, toml);
            modName = firstGroup(DISPLAY_NAME, toml);
            version = firstGroup(VERSION, toml);
        }

        if (modName.isBlank()) {
            modName = modId;
        }

        return new Profile(loader, modId, modName, version, classCount, entrypoints,
                mixins.size(), accessWidener, scan.kept(), List.copyOf(warnings));
    }

    private static boolean isMetadata(String name) {
        return name.equals("fabric.mod.json")
                || name.equals("quilt.mod.json")
                || name.equals("META-INF/mods.toml")
                || name.equals("META-INF/neoforge.mods.toml")
                || name.endsWith(".mixins.json")
                || name.endsWith(".accesswidener")
                || name.startsWith("META-INF/services/");
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive()) {
            return "";
        }
        String value = element.getAsString();
        return value == null ? "" : value.trim();
    }

    private static int countEntrypoints(JsonElement element) {
        Set<String> refs = new LinkedHashSet<>();
        if (element != null && element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                collectEntrypoints(entry.getValue(), refs);
            }
        }
        return refs.size();
    }

    private static void collectEntrypoints(JsonElement element, Set<String> refs) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonPrimitive()) {
            String value = element.getAsString().trim();
            int separator = value.indexOf("::");
            if (separator >= 0) {
                value = value.substring(0, separator).trim();
            }
            if (!value.isEmpty()) {
                refs.add(value);
            }
            return;
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                collectEntrypoints(child, refs);
            }
            return;
        }
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            if (object.has("value")) {
                collectEntrypoints(object.get("value"), refs);
            }
        }
    }

    private static void collectNames(JsonElement element, Set<String> target) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonPrimitive()) {
            String value = element.getAsString().trim();
            if (!value.isEmpty()) {
                target.add(value);
            }
            return;
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                collectNames(child, target);
            }
            return;
        }
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                collectNames(entry.getValue(), target);
            }
        }
    }

    private static String firstGroup(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
