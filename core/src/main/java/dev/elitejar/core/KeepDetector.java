package dev.elitejar.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds classes that must keep their names: Fabric entrypoints, mixins,
 * access wideners and ServiceLoader implementations.
 */
public final class KeepDetector {

    /** Classes autodetection keeps, plus the warnings it collected. */
    public static final class Scan {

        private final Map<String, String> kept;
        private final List<String> warnings;

        public Scan(Map<String, String> kept, List<String> warnings) {
            this.kept = kept;
            this.warnings = warnings;
        }

        public Map<String, String> kept() {
            return kept;
        }

        public List<String> warnings() {
            return warnings;
        }
    }

    private KeepDetector() {
    }

    public static Scan scan(Map<String, byte[]> entries) {
        Map<String, String> kept = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        Set<String> mixinConfigs = new LinkedHashSet<>();

        byte[] fabricModJson = entries.get("fabric.mod.json");
        if (fabricModJson == null) {
            warnings.add("no fabric.mod.json - autodetection is limited");
        } else {
            try {
                JsonObject root = JsonParser.parseString(text(fabricModJson)).getAsJsonObject();
                readEntrypoints(root, kept);
                readMixinList(root, mixinConfigs);
                readAccessWidenerList(root, warnings);
            } catch (RuntimeException e) {
                warnings.add("failed to parse fabric.mod.json: " + e.getMessage());
            }
        }

        for (String name : entries.keySet()) {
            if (name.endsWith(".mixins.json")) {
                mixinConfigs.add(name);
            }
        }
        for (String config : mixinConfigs) {
            readMixinConfig(config, entries.get(config), kept, warnings);
        }

        readServices(entries, kept);
        readAccessWideners(entries, kept);

        return new Scan(kept, warnings);
    }

    private static void readEntrypoints(JsonObject root, Map<String, String> kept) {
        JsonElement entrypoints = root.get("entrypoints");
        if (entrypoints == null || !entrypoints.isJsonObject()) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : entrypoints.getAsJsonObject().entrySet()) {
            collectRefs(entry.getValue(), kept, "entrypoint " + entry.getKey());
        }
    }

    private static void collectRefs(JsonElement element, Map<String, String> kept, String reason) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                collectRefs(child, kept, reason);
            }
            return;
        }
        if (element.isJsonPrimitive()) {
            addClassRef(element.getAsString(), kept, reason);
            return;
        }
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            if (object.has("value")) {
                collectRefs(object.get("value"), kept, reason);
            }
        }
    }

    private static void addClassRef(String raw, Map<String, String> kept, String reason) {
        if (raw == null) {
            return;
        }
        String value = raw.trim();
        int separator = value.indexOf("::");
        if (separator >= 0) {
            value = value.substring(0, separator);
        }
        value = value.trim();
        if (value.isEmpty()) {
            return;
        }
        kept.putIfAbsent(value.replace('.', '/'), reason);
    }

    private static void readMixinList(JsonObject root, Set<String> mixinConfigs) {
        JsonElement mixins = root.get("mixins");
        collectConfigNames(mixins, mixinConfigs);
    }

    private static void collectConfigNames(JsonElement element, Set<String> target) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonPrimitive()) {
            target.add(element.getAsString());
            return;
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                collectConfigNames(child, target);
            }
            return;
        }
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                collectConfigNames(entry.getValue(), target);
            }
        }
    }

    private static void readAccessWidenerList(JsonObject root, List<String> warnings) {
        JsonElement accessWidener = root.get("accessWidener");
        if (accessWidener != null && accessWidener.isJsonPrimitive()) {
            String file = accessWidener.getAsString();
            if (file != null && !file.trim().isEmpty()) {
                warnings.add("access widener: " + file + " (classes from it are kept)");
            }
        }
    }

    private static void readMixinConfig(String configName, byte[] data,
                                        Map<String, String> kept, List<String> warnings) {
        if (data == null) {
            warnings.add("mixin config missing from jar: " + configName);
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(text(data)).getAsJsonObject();
            String pkg = root.has("package") ? root.get("package").getAsString() : "";
            for (String group : Arrays.asList("mixins", "client", "server")) {
                JsonElement element = root.get(group);
                if (element == null || !element.isJsonArray()) {
                    continue;
                }
                for (JsonElement child : element.getAsJsonArray()) {
                    if (!child.isJsonPrimitive()) {
                        continue;
                    }
                    String name = child.getAsString().trim();
                    if (name.isEmpty()) {
                        continue;
                    }
                    String qualified = name.contains(".") ? name : (pkg.isEmpty() ? name : pkg + "." + name);
                    kept.putIfAbsent(qualified.replace('.', '/'), "mixin (" + configName + ")");
                }
            }
            JsonElement plugin = root.get("plugin");
            if (plugin != null && plugin.isJsonPrimitive()) {
                addClassRef(plugin.getAsString(), kept, "mixin plugin (" + configName + ")");
            }
        } catch (RuntimeException e) {
            warnings.add("failed to parse " + configName + ": " + e.getMessage());
        }
    }

    private static void readServices(Map<String, byte[]> entries, Map<String, String> kept) {
        String prefix = "META-INF/services/";
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            if (!entry.getKey().startsWith(prefix)) {
                continue;
            }
            String service = entry.getKey().substring(prefix.length());
            if (service.isEmpty() || service.contains("/")) {
                continue;
            }
            kept.putIfAbsent(service.replace('.', '/'), "service interface");
            for (String line : text(entry.getValue()).split("\\R")) {
                String value = line;
                int hash = value.indexOf('#');
                if (hash >= 0) {
                    value = value.substring(0, hash);
                }
                value = value.trim();
                if (value.isEmpty()) {
                    continue;
                }
                kept.putIfAbsent(value.replace('.', '/'), "service impl (" + service + ")");
            }
        }
    }

    private static void readAccessWideners(Map<String, byte[]> entries, Map<String, String> kept) {
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            if (!entry.getKey().endsWith(".accesswidener")) {
                continue;
            }
            for (String line : text(entry.getValue()).split("\\R")) {
                String value = line;
                int hash = value.indexOf('#');
                if (hash >= 0) {
                    value = value.substring(0, hash);
                }
                value = value.trim();
                if (value.isEmpty()) {
                    continue;
                }
                String[] parts = value.split("\\s+");
                if (parts.length >= 3 && "class".equals(parts[1])) {
                    kept.putIfAbsent(parts[2].replace('.', '/'), "accesswidener (" + entry.getKey() + ")");
                }
            }
        }
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
