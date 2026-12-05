package dev.elitejar.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Read-only view of a Tiny v2 mapping file, normally a Yarn build
 * ({@code yarn-<version>-v2.jar} with {@code mappings/mappings.tiny} inside).
 *
 * <p>The reader keeps every namespace it finds, so a jar built against official, intermediary or
 * Yarn names is recognised the same way: the class name column decides. The {@code named}
 * namespace, when present, supplies the readable name used in logs and in the mapping file.
 *
 * <p>Only the class, method and field names are needed: the obfuscator uses the mappings to know
 * which classes belong to Minecraft instead of to the mod, never to rewrite references.
 */
public final class TinyMappings {

    private final String source;
    private final List<String> namespaces;
    private final int namedIndex;
    private final List<Node> nodes;
    private final Map<String, Node> byName;
    private final int methodCount;
    private final int fieldCount;

    private TinyMappings(String source, List<String> namespaces, List<Node> nodes) {
        this.source = source;
        this.namespaces = Collections.unmodifiableList(new ArrayList<>(namespaces));
        int named = namespaces.indexOf("named");
        this.namedIndex = named >= 0 ? named : namespaces.size() - 1;
        this.nodes = Collections.unmodifiableList(new ArrayList<>(nodes));
        this.byName = new LinkedHashMap<>();
        int methods = 0;
        int fields = 0;
        for (Node node : nodes) {
            for (String name : node.names) {
                if (name != null) {
                    byName.putIfAbsent(name, node);
                }
            }
            methods += node.methods.size();
            fields += node.fields.size();
        }
        this.methodCount = methods;
        this.fieldCount = fields;
    }

    /** Loads a {@code .tiny} file or any jar that contains one, e.g. a Yarn {@code -v2} jar. */
    public static TinyMappings load(Path file) throws IOException {
        if (file == null) {
            throw new IllegalArgumentException("missing mappings file");
        }
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("no such mappings file: " + file);
        }
        byte[] bytes = Files.readAllBytes(file);
        String label = file.getFileName().toString();
        if (isZip(bytes)) {
            String tiny = firstTinyEntry(bytes, label);
            return parse(tiny, label);
        }
        return parse(new String(bytes, StandardCharsets.UTF_8), label);
    }

    /** Parses Tiny v2 text. Package-private tests use this with inline mappings. */
    public static TinyMappings parse(String text, String source) {
        String[] lines = text.split("\\R", -1);
        String header = null;
        int start = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = stripBom(lines[i]);
            if (line.trim().isEmpty()) {
                continue;
            }
            header = line;
            start = i + 1;
            break;
        }
        if (header == null) {
            throw new IllegalArgumentException("empty mappings file: " + source);
        }
        String[] columns = header.split("\t", -1);
        if ("v1".equals(columns[0])) {
            throw new IllegalArgumentException("Tiny v1 mappings are not supported; "
                    + "use the Yarn -v2 jar: " + source);
        }
        if (!"tiny".equals(columns[0])) {
            throw new IllegalArgumentException("not a Tiny mapping file: " + source);
        }
        if (columns.length < 2 || !"2".equals(columns[1])) {
            if (columns.length >= 2 && "1".equals(columns[1])) {
                throw new IllegalArgumentException("Tiny v1 mappings are not supported; "
                        + "use the Yarn -v2 jar: " + source);
            }
            throw new IllegalArgumentException("unsupported Tiny version in " + source);
        }
        if (columns.length < 4) {
            throw new IllegalArgumentException("Tiny v2 file without namespaces: " + source);
        }
        List<String> namespaces = new ArrayList<>();
        namespaces.addAll(Arrays.asList(columns).subList(3, columns.length));
        int width = namespaces.size();

        List<Node> nodes = new ArrayList<>();
        Node current = null;
        for (int i = start; i < lines.length; i++) {
            String line = stripBom(lines[i]);
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("c\t")) {
                current = new Node(readNames(line.split("\t", -1), 1, width));
                nodes.add(current);
            } else if (line.startsWith("\t") && current != null) {
                String[] parts = line.substring(1).split("\t", -1);
                if (parts.length < 2) {
                    continue;
                }
                if ("m".equals(parts[0])) {
                    current.methods.add(readMember(parts, width));
                } else if ("f".equals(parts[0])) {
                    current.fields.add(readMember(parts, width));
                }
                // "p" (parameters) and "c" (comments) are not needed
            }
        }
        if (nodes.isEmpty()) {
            throw new IllegalArgumentException("no classes in the mappings: " + source);
        }
        return new TinyMappings(source, namespaces, nodes);
    }

    private static String[] readNames(String[] columns, int offset, int width) {
        String[] names = new String[width];
        for (int i = 0; i < width; i++) {
            int index = offset + i;
            if (index < columns.length) {
                String value = columns[index].trim();
                names[i] = value.isEmpty() ? null : value;
            }
        }
        return names;
    }

    /** A {@code m}/{@code f} line: descriptor and name pairs, one pair per namespace. */
    private static Member readMember(String[] parts, int width) {
        String[] names = new String[width];
        String[] descriptors = new String[width];
        for (int i = 0; i < width; i++) {
            int index = 1 + i * 2;
            if (index + 1 < parts.length) {
                String descriptor = parts[index].trim();
                String name = parts[index + 1].trim();
                descriptors[i] = descriptor.isEmpty() ? null : descriptor;
                names[i] = name.isEmpty() ? null : name;
            }
        }
        return new Member(names, descriptors);
    }

    private static boolean isZip(byte[] bytes) {
        return bytes.length > 3 && bytes[0] == 'P' && bytes[1] == 'K';
    }

    private static String firstTinyEntry(byte[] bytes, String label) throws IOException {
        String fallback = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory() || !entry.getName().endsWith(".tiny")) {
                    continue;
                }
                String text = new String(readAll(zip), StandardCharsets.UTF_8);
                if (entry.getName().endsWith("mappings/mappings.tiny")) {
                    return text;
                }
                if (fallback == null) {
                    fallback = text;
                }
            }
        }
        if (fallback != null) {
            return fallback;
        }
        throw new IllegalArgumentException("no mappings/*.tiny inside " + label);
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static String stripBom(String line) {
        return !line.isEmpty() && line.charAt(0) == '\uFEFF' ? line.substring(1) : line;
    }

    public String source() {
        return source;
    }

    public List<String> namespaces() {
        return namespaces;
    }

    public int classCount() {
        return nodes.size();
    }

    public int methodCount() {
        return methodCount;
    }

    public int fieldCount() {
        return fieldCount;
    }

    /** True when the mappings declare this class in any namespace. */
    public boolean knows(String internalName) {
        return internalName != null && byName.containsKey(internalName);
    }

    /** The readable {@code named} name, dotted, or {@code null} when the class is not mapped. */
    public String namedClass(String internalName) {
        Node node = internalName == null ? null : byName.get(internalName);
        if (node == null) {
            return null;
        }
        String name = node.names[namedIndex];
        return name == null ? null : ClassNames.dotted(name);
    }

    /** True when the class declares this method in any namespace. */
    public boolean knowsMethod(String internalName, String name, String descriptor) {
        Node node = internalName == null ? null : byName.get(internalName);
        if (node == null) {
            return false;
        }
        for (Member member : node.methods) {
            if (member.declares(internalName, node.names, name, descriptor)) {
                return true;
            }
        }
        return false;
    }

    /** True when the class declares this field in any namespace. */
    public boolean knowsField(String internalName, String name, String descriptor) {
        Node node = internalName == null ? null : byName.get(internalName);
        if (node == null) {
            return false;
        }
        for (Member member : node.fields) {
            if (member.declares(internalName, node.names, name, descriptor)) {
                return true;
            }
        }
        return false;
    }

    private static final class Node {

        private final String[] names;
        private final List<Member> methods = new ArrayList<>();
        private final List<Member> fields = new ArrayList<>();

        Node(String[] names) {
            this.names = names;
        }
    }

    private static final class Member {

        private final String[] names;
        private final String[] descriptors;

        Member(String[] names, String[] descriptors) {
            this.names = names;
            this.descriptors = descriptors;
        }

        /** Matches a reference against every namespace the class is mapped in. */
        boolean declares(String owner, String[] classNames, String name, String descriptor) {
            for (int i = 0; i < classNames.length; i++) {
                if (!owner.equals(classNames[i])) {
                    continue;
                }
                if (name.equals(names[i]) && (descriptors[i] == null
                        || descriptor.equals(descriptors[i]))) {
                    return true;
                }
            }
            return false;
        }
    }
}
