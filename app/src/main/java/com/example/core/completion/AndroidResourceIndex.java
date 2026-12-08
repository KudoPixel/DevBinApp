package com.example.core.completion;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.DefaultHandler;

/** Build-independent resource symbols, shared by Java and XML completion.
 * Disk entries are cached per file; editor snapshots override disk contents.
 * No resource IDs are invented: only the names are needed by completion.
 */
public final class AndroidResourceIndex {
    private static final Pattern ID = Pattern.compile("@\\+id/([A-Za-z_][A-Za-z0-9_]*)");
    private static final Pattern NAMESPACE = Pattern.compile("\\bnamespace\\s*(?:=\\s*)?['\"]([^'\"]+)['\"]");
    private static final Pattern VALUE = Pattern.compile("<([\\w-]+)\\b[^<>]*?\\bname\\s*=\\s*['\"]([^'\"]+)['\"]");
    private static final Set<String> VALUE_TYPES = new HashSet<>(Arrays.asList(
            "string", "color", "dimen", "bool", "integer", "array", "string-array",
            "integer-array", "plurals", "style", "attr", "declare-styleable", "item",
            "drawable", "fraction", "id", "public", "font", "layout", "mipmap", "xml", "anim", "animator", "navigation", "raw"));
    private static final long MAX_XML_BYTES = 8L * 1024 * 1024;

    static final class Attribute {
        final Set<String> formats = new TreeSet<>();
        final Set<String> values = new TreeSet<>();
    }

    static final class Symbols {
        final Map<String, Set<String>> names = new TreeMap<>();
        final Map<String, Attribute> attributes = new TreeMap<>();
        final Map<String, Set<String>> styleables = new TreeMap<>();
        final Map<String, Set<String>> publicNames = new TreeMap<>();

        void add(String type, String name) {
            if (type == null || name == null || type.isEmpty() || name.isEmpty()) return;
            names.computeIfAbsent(type, k -> new TreeSet<>()).add(name);
        }
        void merge(Symbols from) {
            from.names.forEach((k,v) -> names.computeIfAbsent(k, x -> new TreeSet<>()).addAll(v));
            from.styleables.forEach((k,v) -> styleables.computeIfAbsent(k, x -> new TreeSet<>()).addAll(v));
            from.publicNames.forEach((k,v) -> publicNames.computeIfAbsent(k, x -> new TreeSet<>()).addAll(v));
            from.attributes.forEach((k,v) -> {
                Attribute a = attributes.computeIfAbsent(k, x -> new Attribute());
                a.formats.addAll(v.formats);
                a.values.addAll(v.values);
            });
        }
        Set<String> names(String type) {
            return names.getOrDefault(type, Collections.emptySet());
        }
        Set<String> visibleNames(String type) {
            return publicNames.isEmpty() ? names(type) : publicNames.getOrDefault(type, Collections.emptySet());
        }
    }

    public static final class Snapshot {
        final Symbols project, framework;
        final String namespace;
        Snapshot(Symbols project, Symbols framework, String namespace) {
            this.project = project; this.framework = framework; this.namespace = namespace;
        }
    }

    private static final class Entry {
        final long modified, size;
        final Symbols symbols;
        Entry(File file, Symbols symbols) {
            modified = file.lastModified(); size = file.length(); this.symbols = symbols;
        }
    }

    private final File sdkDirectory;
    private final Map<String, Entry> projectCache = new HashMap<>();
    private final Map<String, Entry> sdkCache = new HashMap<>();
    private File lastProject;
    private String lastSdk = "";
    private Symbols framework = new Symbols();

    public AndroidResourceIndex(File sdkDirectory) {
        this.sdkDirectory = sdkDirectory;
    }

    /** overlays use project-relative or absolute paths, and include unsaved XML and Gradle buffers. */
    public synchronized Snapshot snapshot(File root, Map<String, String> overlays, String fallbackNamespace) {
        if (!Objects.equals(root, lastProject)) {
            projectCache.clear();
            lastProject = root;
        }
        Map<String, String> buffers = new HashMap<>();
        if (root != null && overlays != null) {
            overlays.forEach((p,s) -> buffers.put(new File(p).isAbsolute()
                    ? new File(p).getAbsolutePath() : new File(root, p).getAbsolutePath(), s));
        }
        Symbols project = new Symbols();
        Set<String> visited = new HashSet<>();
        File module = root == null ? null : new File(root, "app");
        if (module != null && !module.isDirectory()) module = root;
        if (module != null) {
            File res = new File(module, "src/main/res");
            File[] dirs = res.listFiles(File::isDirectory);
            if (dirs != null) for (File dir : dirs) {
                File[] files = dir.listFiles(File::isFile);
                if (files != null) for (File file : files) {
                    String path = file.getAbsolutePath();
                    visited.add(path);
                    String overlay = buffers.get(path);
                    project.merge(overlay == null ? cached(projectCache, file, false)
                            : parseResource(file, overlay));
                }
            }
            final String resPrefix = res.getAbsolutePath() + File.separator;
            buffers.forEach((p,s) -> {
                if (p.startsWith(resPrefix) && !visited.contains(p)) {
                    File file = new File(p);
                    if (file.getParentFile() != null && res.equals(file.getParentFile().getParentFile())) {
                        project.merge(parseResource(file, s));
                    }
                }
            });
        }
        projectCache.keySet().retainAll(visited);
        String namespace = resolveNamespace(module, buffers, fallbackNamespace);
        return new Snapshot(project, loadFramework(), namespace);
    }

    private String resolveNamespace(File module, Map<String,String> buffers, String fallback) {
        if (module != null) {
            for (String name : Arrays.asList("build.gradle.kts", "build.gradle")) {
                File file = new File(module, name);
                Matcher m = NAMESPACE.matcher(buffers.containsKey(file.getAbsolutePath()) ? buffers.get(file.getAbsolutePath()) : read(file));
                if (m.find()) return m.group(1);
            }
            File mf = new File(module, "src/main/AndroidManifest.xml");
            Element root = parseXml(buffers.containsKey(mf.getAbsolutePath()) ? buffers.get(mf.getAbsolutePath()) : read(mf));
            if (root != null && !root.getAttribute("package").isEmpty()) return root.getAttribute("package");
        }
        return fallback == null ? "" : fallback;
    }

    private Symbols loadFramework() {
        File platforms = sdkDirectory == null ? null : new File(sdkDirectory, "platforms");
        File[] dirs = platforms == null ? null : platforms.listFiles(File::isDirectory);
        File selected = null;
        int best = -1;
        if (dirs != null) for (File dir : dirs) {
            try {
                int version = Integer.parseInt(dir.getName().replaceFirst("^android-", ""));
                if (version > best && new File(dir, "data/res/values/attrs.xml").isFile()) {
                    best = version; selected = dir;
                }
            } catch (NumberFormatException ignored) {}
        }
        String key = selected == null ? "" : selected.getAbsolutePath();
        if (!key.equals(lastSdk)) { sdkCache.clear(); lastSdk = key; }
        if (selected == null) { framework = new Symbols(); return framework; }
        File values = new File(selected, "data/res/values");
        List<File> files = Arrays.asList(new File(values,"attrs.xml"), new File(values,"attrs_manifest.xml"),
                new File(values,"public.xml"), new File(values,"public-final.xml"));
        boolean changed = sdkCache.size() != files.size();
        for (File file : files) {
            Entry e = sdkCache.get(file.getAbsolutePath());
            if (e == null || e.modified != file.lastModified() || e.size != file.length()) changed = true;
        }
        if (changed) {
            Symbols next = new Symbols();
            for (File file : files) next.merge(cached(sdkCache, file, true));
            framework = next;
        }
        return framework;
    }

    private static Symbols cached(Map<String, Entry> cache, File file, boolean sdk) {
        String path = file.getAbsolutePath();
        Entry entry = cache.get(path);
        if (entry != null && entry.modified == file.lastModified() && entry.size == file.length()) return entry.symbols;
        Symbols parsed = sdk ? parseValues(read(file)) : parseResource(file, file.getName().endsWith(".xml") ? read(file) : "");
        cache.put(path, new Entry(file, parsed));
        return parsed;
    }

    private static String read(File file) {
        if (!file.isFile() || file.length() > MAX_XML_BYTES) return "";
        try (FileInputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (out.size() + count > MAX_XML_BYTES) return "";
                out.write(buffer, 0, count);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException | SecurityException e) { return ""; }
    }

    private static Symbols parseResource(File file, String content) {
        String type = file.getParentFile().getName().split("-", 2)[0];
        if ("values".equals(type)) return parseValues(content);
        Symbols result = new Symbols();
        if (file.getName().startsWith(".")) return result;
        String name = file.getName().replaceFirst("\\.9\\.png$", "").replaceFirst("\\.[^.]+$", "");
        if (!name.isEmpty()) result.add(type, name);
        Matcher ids = ID.matcher(content);
        while (ids.find()) result.add("id", ids.group(1));
        return result;
    }

    private static Symbols parseValues(String content) {
        Symbols result = new Symbols();
        Element root = parseXml(content);
        if (root == null) {
            // Tolerate temporarily incomplete values buffers; metadata needs well-formed XML.
            Matcher m = VALUE.matcher(content);
            while (m.find()) if (VALUE_TYPES.contains(m.group(1)) && !"item".equals(m.group(1)) && !"public".equals(m.group(1)))
                result.add(normalizeType(m.group(1)), m.group(2));
            return result;
        }
        for (Element e : children(root)) {
            String tag = e.getTagName(), name = e.getAttribute("name");
            if ("public".equals(tag)) {
                String type = e.getAttribute("type");
                result.add(type, name);
                result.publicNames.computeIfAbsent(type,k -> new TreeSet<>()).add(name);
            } else if ("declare-styleable".equals(tag)) {
                result.add("styleable", name);
                Set<String> attrs = result.styleables.computeIfAbsent(name, k -> new TreeSet<>());
                for (Element child : children(e)) if ("attr".equals(child.getTagName())) {
                    String attr = child.getAttribute("name");
                    if (attr.isEmpty()) continue;
                    attrs.add(attr);
                    result.add("styleable", name + "_" + attr.replace(':','_'));
                    if (!attr.contains(":")) parseAttribute(result, child);
                }
            } else if ("attr".equals(tag)) parseAttribute(result, e);
            else if (VALUE_TYPES.contains(tag)) result.add("item".equals(tag) ? e.getAttribute("type") : normalizeType(tag), name);
        }
        Matcher ids = ID.matcher(content);
        while (ids.find()) result.add("id", ids.group(1));
        return result;
    }

    private static String normalizeType(String type) {
        if ("declare-styleable".equals(type)) return "styleable";
        if ("string-array".equals(type) || "integer-array".equals(type)) return "array";
        return type;
    }

    private static void parseAttribute(Symbols result, Element e) {
        String name = e.getAttribute("name");
        if (name.isEmpty()) return;
        result.add("attr", name);
        Attribute a = result.attributes.computeIfAbsent(name, k -> new Attribute());
        for (String format : e.getAttribute("format").split("\\|")) if (!format.isEmpty()) a.formats.add(format);
        for (Element child : children(e)) {
            if ("enum".equals(child.getTagName()) || "flag".equals(child.getTagName())) {
                a.formats.add(child.getTagName());
                String value = child.getAttribute("name");
                if (!value.isEmpty()) a.values.add(value);
            }
        }
    }

    private static List<Element> children(Element e) {
        List<Element> list = new ArrayList<>();
        NodeList nodes = e.getChildNodes();
        for (int i=0;i<nodes.getLength();i++) if (nodes.item(i) instanceof Element) list.add((Element) nodes.item(i));
        return list;
    }

    private static Element parseXml(String text) {
        if (text.isEmpty() || text.contains("<!DOCTYPE") || text.length() > MAX_XML_BYTES) return null;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setExpandEntityReferences(false);
            javax.xml.parsers.DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
            builder.setErrorHandler(new DefaultHandler());
            return builder.parse(new InputSource(new StringReader(text))).getDocumentElement();
        } catch (Exception ignored) { return null; }
    }
}
