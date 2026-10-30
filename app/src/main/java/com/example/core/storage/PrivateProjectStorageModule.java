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
        if (relativePath != null && relativePath.trim().startsWith("/")) {
            File candidate = new File(relativePath.trim());
            this.lastOpenFileRelativePath = toEditorTabPath(candidate);
        } else {
            this.lastOpenFileRelativePath = normalizeRelativePath(relativePath);
        }
        saveActiveProjectMetadata();
    }

    public void closeActiveProject() {
        this.activeProjectName = "";
        this.activePackageName = "";
        this.lastOpenFileRelativePath = "";
        saveActiveProjectMetadata();
    }

    /**
     * Resolves a user-supplied terminal file path (supporting {@code ~}, {@code ~/...},
     * {@code .}, {@code ..}, relative subdirectories/filenames, and absolute paths)
     * against the given {@code currentWorkingDir} and {@code userHomeDir}.
     */
    public File resolveTerminalPathToFile(String rawPath, File currentWorkingDir, File userHomeDir) {
        if (rawPath == null) {
            return null;
        }
        String cleaned = rawPath.trim();
        if (cleaned.length() >= 2
                && ((cleaned.startsWith("\"") && cleaned.endsWith("\""))
                || (cleaned.startsWith("'") && cleaned.endsWith("'")))) {
            cleaned = cleaned.substring(1, cleaned.length() - 1).trim();
        }
        if (cleaned.isEmpty()) {
            return null;
        }
        cleaned = cleaned.replace('\\', '/');

        File effectiveHome = userHomeDir != null ? userHomeDir : new File(workspaceRoot.getParentFile(), "home");
        File effectiveCwd = currentWorkingDir != null
                ? currentWorkingDir
                : (getActiveProjectRootDir() != null ? getActiveProjectRootDir() : effectiveHome);

        File unresolved;
        if (cleaned.equals("~")) {
            unresolved = effectiveHome;
        } else if (cleaned.startsWith("~/")) {
            unresolved = new File(effectiveHome, cleaned.substring(2));
        } else if (cleaned.startsWith("/")) {
            unresolved = new File(cleaned);
        } else {
            unresolved = new File(effectiveCwd, cleaned);
        }

        try {
            return unresolved.getCanonicalFile();
        } catch (IOException e) {
            return unresolved.toPath().normalize().toFile();
        }
    }

    /**
     * Converts a resolved {@link File} into the canonical editor tab ID:
     * - If the file resides inside the active project root, returns its normalized relative path.
     * - Otherwise returns its canonical absolute path starting with {@code /}.
     */
    public String toEditorTabPath(File file) {
        if (file == null) {
            return "";
        }
        File canonicalTarget;
        try {
            canonicalTarget = file.getCanonicalFile();
        } catch (IOException e) {
            canonicalTarget = file.toPath().normalize().toFile();
        }
        File projectRoot = getActiveProjectRootDir();
        if (projectRoot != null && projectRoot.exists()) {
            File canonicalProject;
            try {
                canonicalProject = projectRoot.getCanonicalFile();
            } catch (IOException e) {
                canonicalProject = projectRoot.toPath().normalize().toFile();
            }
            String projPrefix = canonicalProject.getAbsolutePath();
            if (!projPrefix.endsWith("/")) {
                projPrefix = projPrefix + "/";
            }
            String targetAbs = canonicalTarget.getAbsolutePath();
            if (targetAbs.startsWith(projPrefix) && targetAbs.length() > projPrefix.length()) {
                return normalizeRelativePath(targetAbs.substring(projPrefix.length()));
            }
        }
        return canonicalTarget.getAbsolutePath();
    }

    /**
     * Inspects extension, binary magic headers, NUL bytes, and control character ratio
     * to determine whether {@code file} is a binary file that should not be opened in the text editor.
     */
    public static boolean isBinaryFile(File file) {
        if (file == null || !file.exists() || !file.isFile()) {
            return false;
        }
        String ext = extractExtension(file.getName());
        if (isKnownBinaryExtension(ext)) {
            return true;
        }
        long length = file.length();
        if (length == 0L) {
            return false;
        }
        byte[] sample = new byte[8192];
        int bytesRead = 0;
        try (FileInputStream fis = new FileInputStream(file)) {
            while (bytesRead < sample.length) {
                int r = fis.read(sample, bytesRead, sample.length - bytesRead);
                if (r == -1) {
                    break;
                }
                bytesRead += r;
            }
        } catch (IOException e) {
            return true;
        }
        if (bytesRead <= 0) {
            return false;
        }

        // Check common binary magic numbers (ELF, Java class, DEX, ZIP/APK/JAR, GZIP, PNG, PDF)
        if (bytesRead >= 4) {
            int b0 = sample[0] & 0xFF;
            int b1 = sample[1] & 0xFF;
            int b2 = sample[2] & 0xFF;
            int b3 = sample[3] & 0xFF;
            // ELF: 0x7F 'E' 'L' 'F'
            if (b0 == 0x7F && b1 == 'E' && b2 == 'L' && b3 == 'F') return true;
            // Java class: 0xCA 0xFE 0xBA 0xBE
            if (b0 == 0xCA && b1 == 0xFE && b2 == 0xBA && b3 == 0xBE) return true;
            // Android DEX: 'd' 'e' 'x' '\n'
            if (b0 == 'd' && b1 == 'e' && b2 == 'x' && b3 == '\n') return true;
            // ZIP / JAR / APK: 'P' 'K' 0x03 0x04 or 'P' 'K' 0x05 0x06
            if (b0 == 'P' && b1 == 'K' && ((b2 == 0x03 && b3 == 0x04) || (b2 == 0x05 && b3 == 0x06))) return true;
            // PNG: 0x89 'P' 'N' 'G'
            if (b0 == 0x89 && b1 == 'P' && b2 == 'N' && b3 == 'G') return true;
            // PDF: '%' 'P' 'D' 'F'
            if (b0 == '%' && b1 == 'P' && b2 == 'D' && b3 == 'F') return true;
        }
        if (bytesRead >= 2) {
            int b0 = sample[0] & 0xFF;
            int b1 = sample[1] & 0xFF;
            // GZIP: 0x1F 0x8B
            if (b0 == 0x1F && b1 == 0x8B) return true;
        }

        int suspiciousControlBytes = 0;
        for (int i = 0; i < bytesRead; i++) {
            int b = sample[i] & 0xFF;
            if (b == 0x00) {
                // NUL byte indicates binary payload
                return true;
            }
            if ((b < 0x08) || (b >= 0x0E && b < 0x20 && b != 0x1B)) {
                suspiciousControlBytes++;
            }
        }
        return suspiciousControlBytes * 20 > bytesRead;
    }

    public static boolean isTextFile(File file) {
        return file != null && file.exists() && file.isFile() && !isBinaryFile(file);
    }

    private static boolean isKnownBinaryExtension(String ext) {
        if (ext == null || ext.isEmpty()) {
            return false;
        }
        switch (ext.toLowerCase(Locale.US)) {
            case "apk":
            case "jar":
            case "aar":
            case "dex":
            case "class":
            case "so":
            case "o":
            case "a":
            case "elf":
            case "bin":
            case "dat":
            case "png":
            case "jpg":
            case "jpeg":
            case "webp":
            case "gif":
            case "bmp":
            case "ico":
            case "pdf":
            case "zip":
            case "tar":
            case "gz":
            case "tgz":
            case "bz2":
            case "xz":
            case "7z":
            case "rar":
            case "ttf":
            case "otf":
            case "woff":
            case "woff2":
            case "mp3":
            case "mp4":
            case "wav":
            case "ogg":
            case "webm":
            case "der":
            case "pk8":
            case "keystore":
            case "jks":
            case "bks":
            case "db":
            case "sqlite":
            case "sqlite3":
            case "prof":
            case "profm":
                return true;
            default:
                return false;
        }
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

    public VfsNode getNode(String relativeOrAbsolutePath) {
        if (relativeOrAbsolutePath == null || relativeOrAbsolutePath.trim().isEmpty()) {
            return null;
        }
        String trimmed = relativeOrAbsolutePath.trim().replace('\\', '/');
        if (trimmed.startsWith("/")) {
            File candidate = new File(trimmed);
            if (!candidate.exists()) return null;
            String tabPath = toEditorTabPath(candidate);
            if (!tabPath.startsWith("/")) {
                return getNode(tabPath);
            }
            String name = candidate.getName();
            String parent = candidate.getParent() != null ? candidate.getParent() : "";
            return new VfsNode(
                    tabPath,
                    parent,
                    name,
                    candidate.isDirectory() ? VfsNodeType.DIRECTORY : VfsNodeType.FILE,
                    candidate.isDirectory() ? "" : extractExtension(name),
                    computeDepth(tabPath),
                    candidate.isDirectory() ? 0 : (int) Math.min(Integer.MAX_VALUE, candidate.length())
            );
        }
        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return null;
        String norm = normalizeRelativePath(trimmed);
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

    public String readFile(String relativeOrAbsolutePath) {
        if (relativeOrAbsolutePath == null || relativeOrAbsolutePath.trim().isEmpty()) {
            return "";
        }
        String trimmed = relativeOrAbsolutePath.trim().replace('\\', '/');
        if (trimmed.startsWith("/")) {
            File file = new File(trimmed);
            if (!file.exists() || !file.isFile()) return "";
            return readFileToString(file);
        }
        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return "";
        String norm = normalizeRelativePath(trimmed);
        File file = new File(projectRoot, norm);
        if (!file.exists() || !file.isFile()) return "";
        return readFileToString(file);
    }

    public VfsNode writeFile(String relativeOrAbsolutePath, String content) {
        if (relativeOrAbsolutePath == null || relativeOrAbsolutePath.trim().isEmpty()) {
            return null;
        }
        String trimmed = relativeOrAbsolutePath.trim().replace('\\', '/');
        if (trimmed.startsWith("/")) {
            File file = new File(trimmed);
            String tabPath = toEditorTabPath(file);
            if (!tabPath.startsWith("/")) {
                return writeFile(tabPath, content);
            }
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            writeStringToFile(file, content != null ? content : "");
            return getNode(tabPath);
        }
        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return null;
        String norm = normalizeRelativePath(trimmed);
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
