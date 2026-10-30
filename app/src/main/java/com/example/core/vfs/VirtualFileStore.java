package com.example.core.vfs;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Self-contained hierarchical Virtual File Store.
 * Responsibility: Store, query, filter, create, rename, and update project directories and files.
 * Zero knowledge of UI sheets, tabs, or syntax highlighting.
 */
public final class VirtualFileStore {

    private final Map<String, VfsNode> nodesByPath = new LinkedHashMap<>();
    private final Map<String, String> fileContentsByPath = new LinkedHashMap<>();

    public void clear() {
        nodesByPath.clear();
        fileContentsByPath.clear();
    }

    public void registerDirectory(String path) {
        String normalized = normalizePath(path);
        if (nodesByPath.containsKey(normalized)) {
            return;
        }
        String parent = extractParentPath(normalized);
        if (!parent.isEmpty() && !nodesByPath.containsKey(parent)) {
            registerDirectory(parent);
        }
        String name = extractName(normalized);
        int depth = computeDepth(normalized);
        nodesByPath.put(normalized, new VfsNode(normalized, parent, name, VfsNodeType.DIRECTORY, "", depth, 0));
    }

    public VfsNode putFile(String path, String content) {
        String normalized = normalizePath(path);
        String safeContent = content != null ? content : "";
        String parent = extractParentPath(normalized);
        if (!parent.isEmpty() && !nodesByPath.containsKey(parent)) {
            registerDirectory(parent);
        }
        String name = extractName(normalized);
        String ext = extractExtension(name);
        int depth = computeDepth(normalized);
        int byteSize = safeContent.getBytes(StandardCharsets.UTF_8).length;
        VfsNode node = new VfsNode(normalized, parent, name, VfsNodeType.FILE, ext, depth, byteSize);
        nodesByPath.put(normalized, node);
        fileContentsByPath.put(normalized, safeContent);
        return node;
    }

    public String readFile(String path) {
        String content = fileContentsByPath.get(normalizePath(path));
        return content != null ? content : "";
    }

    public VfsNode getNode(String path) {
        return nodesByPath.get(normalizePath(path));
    }

    public boolean deletePath(String path) {
        String normalized = normalizePath(path);
        if (!nodesByPath.containsKey(normalized)) {
            return false;
        }
        List<String> toRemove = new ArrayList<>();
        for (String key : nodesByPath.keySet()) {
            if (key.equals(normalized) || key.startsWith(normalized + "/")) {
                toRemove.add(key);
            }
        }
        for (String key : toRemove) {
            nodesByPath.remove(key);
            fileContentsByPath.remove(key);
        }
        return !toRemove.isEmpty();
    }

    public List<VfsNode> buildVisibleTree(Set<String> expandedDirectories, String searchFilter) {
        String filter = searchFilter != null ? searchFilter.trim().toLowerCase(Locale.US) : "";
        List<VfsNode> allNodes = new ArrayList<>(nodesByPath.values());

        if (!filter.isEmpty()) {
            List<VfsNode> matched = new ArrayList<>();
            for (VfsNode node : allNodes) {
                if (!node.isDirectory() && (node.getName().toLowerCase(Locale.US).contains(filter)
                        || node.getPath().toLowerCase(Locale.US).contains(filter))) {
                    matched.add(node);
                }
            }
            return matched;
        }

        List<VfsNode> result = new ArrayList<>();
        collectVisibleChildren("", expandedDirectories, result);
        return result;
    }

    public List<VfsNode> listAllFiles() {
        List<VfsNode> files = new ArrayList<>();
        for (VfsNode node : nodesByPath.values()) {
            if (!node.isDirectory()) {
                files.add(node);
            }
        }
        return files;
    }

    private void collectVisibleChildren(
            String parentPath,
            Set<String> expandedDirs,
            List<VfsNode> out
    ) {
        List<VfsNode> children = new ArrayList<>();
        for (VfsNode node : nodesByPath.values()) {
            if (node.getParentPath().equals(parentPath)) {
                children.add(node);
            }
        }
        Collections.sort(children, new Comparator<VfsNode>() {
            @Override
            public int compare(VfsNode a, VfsNode b) {
                if (a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });

        for (VfsNode child : children) {
            out.add(child);
            if (child.isDirectory() && (expandedDirs == null || expandedDirs.contains(child.getPath()))) {
                collectVisibleChildren(child.getPath(), expandedDirs, out);
            }
        }
    }

    private static String normalizePath(String path) {
        if (path == null) return "";
        String trimmed = path.trim().replace('\\', '/');
        while (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1);
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String extractParentPath(String normalizedPath) {
        int lastSlash = normalizedPath.lastIndexOf('/');
        return lastSlash > 0 ? normalizedPath.substring(0, lastSlash) : "";
    }

    private static String extractName(String normalizedPath) {
        int lastSlash = normalizedPath.lastIndexOf('/');
        return lastSlash >= 0 ? normalizedPath.substring(lastSlash + 1) : normalizedPath;
    }

    private static String extractExtension(String name) {
        int lastDot = name.lastIndexOf('.');
        return (lastDot > 0 && lastDot < name.length() - 1) ? name.substring(lastDot + 1).toLowerCase(Locale.US) : "";
    }

    private static int computeDepth(String normalizedPath) {
        if (normalizedPath.isEmpty()) return 0;
        int slashes = 0;
        for (int i = 0; i < normalizedPath.length(); i++) {
            if (normalizedPath.charAt(i) == '/') {
                slashes++;
            }
        }
        return slashes;
    }
}
