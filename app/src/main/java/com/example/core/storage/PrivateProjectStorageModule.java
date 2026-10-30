package com.example.core.storage;

import com.example.core.templates.ProjectTemplateBlueprint;
import com.example.core.templates.TemplateFileEntry;
import com.example.core.vfs.VfsNode;
import com.example.core.vfs.VfsNodeType;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Isolated Private-Storage Project Persistence Module.
 * Responsibility: Persist the single active Android project inside the app's private storage directory,
 * remember which project is currently active across sessions, and provide direct folder-by-folder listing.
 */
public final class PrivateProjectStorageModule {

    private static final String WORKSPACE_DIR_NAME = "devbin_workspace";
    private static final String PROJECTS_DIR_NAME = "projects";
    private static final String STATE_FILE_NAME = "active_project.properties";

    private static final String KEY_PROJECT_NAME = "project_name";
    private static final String KEY_PACKAGE_NAME = "package_name";
    private static final String KEY_LAST_OPEN_FILE = "last_open_file";

    private final File workspaceRoot;
    private final File projectsRoot;
    private final File stateFile;

    private String activeProjectName = "";
    private String activePackageName = "";
    private String lastOpenFileRelativePath = "";

    public PrivateProjectStorageModule(File appFilesDir) {
        this.workspaceRoot = new File(appFilesDir, WORKSPACE_DIR_NAME);
        this.projectsRoot = new File(this.workspaceRoot, PROJECTS_DIR_NAME);
        this.stateFile = new File(this.workspaceRoot, STATE_FILE_NAME);
        if (!this.projectsRoot.exists()) {
            this.projectsRoot.mkdirs();
        }
        loadActiveProjectMetadata();
    }

    public boolean hasActiveProject() {
        if (activeProjectName.isEmpty()) {
            return false;
        }
        File dir = getActiveProjectRootDir();
        return dir != null && dir.exists() && dir.isDirectory();
    }

    public String getActiveProjectName() {
        return activeProjectName;
    }

    public String getActivePackageName() {
        return activePackageName;
    }

    public String getLastOpenFileRelativePath() {
        return lastOpenFileRelativePath;
    }

    public File getActiveProjectRootDir() {
        if (activeProjectName.isEmpty()) {
            return null;
        }
        return new File(projectsRoot, activeProjectName);
    }

    public File initializeAndActivateProject(
            ProjectTemplateBlueprint blueprint,
            List<TemplateFileEntry> entries,
            String defaultOpenFileRelativePath
    ) {
        deleteChildrenRecursively(projectsRoot);

        File projectRoot = new File(projectsRoot, blueprint.getProjectName());
        projectRoot.mkdirs();

        for (TemplateFileEntry entry : entries) {
            String rel = normalizeRelativePath(entry.getRelativePath());
            if (rel.isEmpty()) continue;
            File target = new File(projectRoot, rel);
            if (entry.isDirectory()) {
                target.mkdirs();
            } else {
                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                writeStringToFile(target, entry.getContent());
            }
        }

        this.activeProjectName = blueprint.getProjectName();
        this.activePackageName = blueprint.getPackageName();
        this.lastOpenFileRelativePath = normalizeRelativePath(defaultOpenFileRelativePath);
        saveActiveProjectMetadata();
        return projectRoot;
    }

    public void setLastOpenFileRelativePath(String relativePath) {
        this.lastOpenFileRelativePath = normalizeRelativePath(relativePath);
        saveActiveProjectMetadata();
    }

    public List<VfsNode> listDirectChildren(String relativeDirPath, String searchQuery) {
        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null || !projectRoot.exists()) {
            return Collections.emptyList();
        }

        String filter = searchQuery != null ? searchQuery.trim().toLowerCase(Locale.US) : "";
        if (!filter.isEmpty()) {
            List<VfsNode> matched = new ArrayList<>();
            collectMatchingFilesRecursive(projectRoot, "", filter, matched);
            return matched;
        }

        String normDir = normalizeRelativePath(relativeDirPath);
        File targetDir = normDir.isEmpty() ? projectRoot : new File(projectRoot, normDir);
        if (!targetDir.exists() || !targetDir.isDirectory()) {
            return Collections.emptyList();
        }

        File[] rawChildren = targetDir.listFiles();
        if (rawChildren == null || rawChildren.length == 0) {
            return Collections.emptyList();
        }

        List<VfsNode> nodes = new ArrayList<>(rawChildren.length);
        int depth = computeDepth(normDir);
        for (File child : rawChildren) {
            String name = child.getName();
            String childRelPath = normDir.isEmpty() ? name : (normDir + "/" + name);
            if (child.isDirectory()) {
                nodes.add(new VfsNode(
                        childRelPath,
                        normDir,
                        name,
                        VfsNodeType.DIRECTORY,
                        "",
                        depth,
                        0
                ));
            } else {
                nodes.add(new VfsNode(
                        childRelPath,
                        normDir,
                        name,
                        VfsNodeType.FILE,
                        extractExtension(name),
                        depth,
                        (int) Math.min(Integer.MAX_VALUE, child.length())
                ));
            }
        }

        Collections.sort(nodes, new Comparator<VfsNode>() {
            @Override
            public int compare(VfsNode a, VfsNode b) {
                if (a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });

        return nodes;
    }

    public VfsNode getNode(String relativePath) {
        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return null;
        String norm = normalizeRelativePath(relativePath);
        if (norm.isEmpty()) return null;
        File file = new File(projectRoot, norm);
        if (!file.exists()) return null;
        String parent = extractParentPath(norm);
        String name = file.getName();
        return new VfsNode(
                norm,
                parent,
                name,
                file.isDirectory() ? VfsNodeType.DIRECTORY : VfsNodeType.FILE,
                file.isDirectory() ? "" : extractExtension(name),
                computeDepth(norm),
                file.isDirectory() ? 0 : (int) Math.min(Integer.MAX_VALUE, file.length())
        );
    }

    public String readFile(String relativePath) {
        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return "";
        String norm = normalizeRelativePath(relativePath);
        File file = new File(projectRoot, norm);
        if (!file.exists() || !file.isFile()) return "";
        return readFileToString(file);
    }

    public VfsNode writeFile(String relativePath, String content) {
        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return null;
        String norm = normalizeRelativePath(relativePath);
        if (norm.isEmpty()) return null;
        File file = new File(projectRoot, norm);
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        writeStringToFile(file, content != null ? content : "");
        return getNode(norm);
    }

    public boolean deletePath(String relativePath) {
        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return false;
        String norm = normalizeRelativePath(relativePath);
        if (norm.isEmpty()) return false;
        File target = new File(projectRoot, norm);
        if (!target.exists()) return false;
        if (target.isDirectory()) {
            deleteChildrenRecursively(target);
        }
        return target.delete();
    }

    private void collectMatchingFilesRecursive(
            File currentDir,
            String currentRelPath,
            String lowerQuery,
            List<VfsNode> out
    ) {
        File[] children = currentDir.listFiles();
        if (children == null) return;
        for (File child : children) {
            String name = child.getName();
            String rel = currentRelPath.isEmpty() ? name : (currentRelPath + "/" + name);
            if (child.isDirectory()) {
                collectMatchingFilesRecursive(child, rel, lowerQuery, out);
            } else if (name.toLowerCase(Locale.US).contains(lowerQuery)
                    || rel.toLowerCase(Locale.US).contains(lowerQuery)) {
                out.add(new VfsNode(
                        rel,
                        currentRelPath,
                        name,
                        VfsNodeType.FILE,
                        extractExtension(name),
                        computeDepth(rel),
                        (int) Math.min(Integer.MAX_VALUE, child.length())
                ));
            }
        }
    }

    private void loadActiveProjectMetadata() {
        if (!stateFile.exists()) {
            return;
        }
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(stateFile)) {
            props.load(fis);
            String savedProject = props.getProperty(KEY_PROJECT_NAME, "").trim();
            String savedPkg = props.getProperty(KEY_PACKAGE_NAME, "").trim();
            String savedFile = props.getProperty(KEY_LAST_OPEN_FILE, "").trim();
            File projectDir = new File(projectsRoot, savedProject);
            if (!savedProject.isEmpty() && projectDir.exists() && projectDir.isDirectory()) {
                this.activeProjectName = savedProject;
                this.activePackageName = savedPkg;
                this.lastOpenFileRelativePath = savedFile;
            }
        } catch (IOException ignored) {
        }
    }

    private void saveActiveProjectMetadata() {
        if (!workspaceRoot.exists()) {
            workspaceRoot.mkdirs();
        }
        Properties props = new Properties();
        props.setProperty(KEY_PROJECT_NAME, activeProjectName);
        props.setProperty(KEY_PACKAGE_NAME, activePackageName);
        props.setProperty(KEY_LAST_OPEN_FILE, lastOpenFileRelativePath);
        try (FileOutputStream fos = new FileOutputStream(stateFile)) {
            props.store(fos, "DevBin Active Project State");
        } catch (IOException ignored) {
        }
    }

    private static void deleteChildrenRecursively(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                deleteChildrenRecursively(f);
            }
            f.delete();
        }
    }

    private static void writeStringToFile(File file, String content) {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } catch (IOException ignored) {
        }
    }

    private static String readFileToString(File file) {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int read;
            while ((read = fis.read(buf)) != -1) {
                bos.write(buf, 0, read);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    public static String normalizeRelativePath(String path) {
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

    public static String extractParentPath(String normalizedPath) {
        String norm = normalizeRelativePath(normalizedPath);
        int lastSlash = norm.lastIndexOf('/');
        return lastSlash > 0 ? norm.substring(0, lastSlash) : "";
    }

    private static String extractExtension(String name) {
        int lastDot = name.lastIndexOf('.');
        return (lastDot > 0 && lastDot < name.length() - 1)
                ? name.substring(lastDot + 1).toLowerCase(Locale.US)
                : "";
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
