package com.example.core.storage;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import com.example.core.templates.ProjectTemplateBlueprint;
import com.example.core.templates.TemplateFileEntry;
import com.example.core.vfs.VfsNode;
import com.example.core.vfs.VfsNodeType;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import android.webkit.MimeTypeMap;

/**
 * Isolated Private-Storage & SAF Workspace Project Persistence Module.
 * Responsibility: Persist workspaces (default private storage workspace + persistent SAF device folders),
 * browse workspace directories, activate any selected directory as Project Home, and provide
 * direct folder-by-folder listing and file I/O.
 */
public final class PrivateProjectStorageModule {

    public static final String DEFAULT_WORKSPACE_ID = "default_private_workspace";

    private static final String WORKSPACE_DIR_NAME = "devbin_workspace";
    private static final String PROJECTS_DIR_NAME = "projects";
    private static final String STATE_FILE_NAME = "active_project.properties";
    private static final String WORKSPACES_FILE_NAME = "saf_workspaces.properties";

    private static final String SOURCE_FILE = "file";
    private static final String SOURCE_SAF = "saf";

    private static final String KEY_PROJECT_SOURCE = "project_source";
    private static final String KEY_PROJECT_ROOT_PATH = "project_root_path";
    private static final String KEY_SAF_TREE_URI = "saf_tree_uri";
    private static final String KEY_SAF_ROOT_DOC_ID = "saf_root_doc_id";
    private static final String KEY_PROJECT_NAME = "project_name";
    private static final String KEY_PACKAGE_NAME = "package_name";
    private static final String KEY_LAST_OPEN_FILE = "last_open_file";
    private static final String KEY_SAF_URI_COUNT = "saf_uri_count";
    private static final String KEY_SAF_URI_PREFIX = "saf_uri_";

    private static final Pattern APPLICATION_ID_PATTERN =
            Pattern.compile("(?:applicationId|namespace)\\s*[=]?\\s*['\"]([^'\"]+)['\"]");
    private static final Pattern MANIFEST_PACKAGE_PATTERN =
            Pattern.compile("package\\s*=\\s*['\"]([^'\"]+)['\"]");

    public static final class WorkspaceItem {
        private final String id;
        private final String name;
        private final String subtitle;
        private final boolean isSaf;
        private final String uriString;
        private final File rootFile;

        public WorkspaceItem(
                String id,
                String name,
                String subtitle,
                boolean isSaf,
                String uriString,
                File rootFile
        ) {
            this.id = id != null ? id : "";
            this.name = name != null ? name : "";
            this.subtitle = subtitle != null ? subtitle : "";
            this.isSaf = isSaf;
            this.uriString = uriString != null ? uriString : "";
            this.rootFile = rootFile;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public String getSubtitle() {
            return subtitle;
        }

        public boolean isSaf() {
            return isSaf;
        }

        public String getUriString() {
            return uriString;
        }

        public File getRootFile() {
            return rootFile;
        }
    }

    private final File workspaceRoot;
    private final File projectsRoot;
    private final File stateFile;
    private final File workspacesFile;
    private Context appContext;

    private String activeProjectSource = SOURCE_FILE;
    private String activeProjectRootPath = "";
    private String activeSafTreeUri = "";
    private String activeSafRootDocId = "";
    private String activeProjectName = "";
    private String activePackageName = "";
    private String lastOpenFileRelativePath = "";

    private final Set<String> savedSafTreeUris = Collections.synchronizedSet(new LinkedHashSet<>());
    private final Map<String, String> safDocIdCache = new ConcurrentHashMap<>();

    public PrivateProjectStorageModule(File appFilesDir) {
        this(null, appFilesDir);
    }

    public PrivateProjectStorageModule(Context context, File appFilesDir) {
        this.appContext = context != null ? context.getApplicationContext() : null;
        this.workspaceRoot = new File(appFilesDir, WORKSPACE_DIR_NAME);
        this.projectsRoot = new File(this.workspaceRoot, PROJECTS_DIR_NAME);
        this.stateFile = new File(this.workspaceRoot, STATE_FILE_NAME);
        this.workspacesFile = new File(this.workspaceRoot, WORKSPACES_FILE_NAME);
        if (!this.projectsRoot.exists()) {
            this.projectsRoot.mkdirs();
        }
        loadSavedWorkspaces();
        syncPersistedOsUriPermissions();
        loadActiveProjectMetadata();
    }

    public void setAppContext(Context context) {
        if (context != null) {
            this.appContext = context.getApplicationContext();
            syncPersistedOsUriPermissions();
        }
    }

    public File getProjectsRootDir() {
        return projectsRoot;
    }

    public boolean hasActiveProject() {
        if (activeProjectName.isEmpty()) {
            return false;
        }
        if (SOURCE_SAF.equals(activeProjectSource) && !activeSafTreeUri.isEmpty()) {
            return true;
        }
        File dir = getActiveProjectRootDir();
        return dir != null && dir.exists() && dir.isDirectory();
    }

    public boolean isSafActiveProject() {
        return SOURCE_SAF.equals(activeProjectSource) && !activeSafTreeUri.isEmpty();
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
        if (isSafActiveProject()) {
            File fallbackMirror = new File(projectsRoot, activeProjectName);
            if (!fallbackMirror.exists()) {
                fallbackMirror.mkdirs();
            }
            return fallbackMirror;
        }
        if (!activeProjectRootPath.isEmpty()) {
            File explicitDir = new File(activeProjectRootPath);
            if (explicitDir.exists() && explicitDir.isDirectory()) {
                return explicitDir;
            }
        }
        return new File(projectsRoot, activeProjectName);
    }

    public File initializeAndActivateProject(
            ProjectTemplateBlueprint blueprint,
            List<TemplateFileEntry> entries,
            String defaultOpenFileRelativePath
    ) {
        return initializeAndActivateProject(
                DEFAULT_WORKSPACE_ID,
                blueprint,
                entries,
                defaultOpenFileRelativePath
        );
    }

    public File initializeAndActivateProject(
            String workspaceId,
            ProjectTemplateBlueprint blueprint,
            List<TemplateFileEntry> entries,
            String defaultOpenFileRelativePath
    ) {
        WorkspaceItem workspace = findWorkspaceById(workspaceId);
        safDocIdCache.clear();

        if (workspace != null && workspace.isSaf()) {
            Uri treeUri = Uri.parse(workspace.getUriString());
            String treeRootDocId = safeGetTreeDocumentId(treeUri);

            if (!"file".equalsIgnoreCase(treeUri.getScheme()) && appContext != null) {
                String projectDocId = ensureSafDirectoryDocument(treeUri, treeRootDocId, blueprint.getProjectName());
                if (projectDocId != null && !projectDocId.isEmpty()) {
                    File mirrorRoot = new File(projectsRoot, blueprint.getProjectName());
                    if (mirrorRoot.exists()) {
                        deleteChildrenRecursively(mirrorRoot);
                    }
                    mirrorRoot.mkdirs();

                    this.activeProjectSource = SOURCE_SAF;
                    this.activeProjectRootPath = mirrorRoot.getAbsolutePath();
                    this.activeSafTreeUri = treeUri.toString();
                    this.activeSafRootDocId = projectDocId;
                    this.activeProjectName = blueprint.getProjectName();
                    this.activePackageName = blueprint.getPackageName();
                    this.lastOpenFileRelativePath = normalizeRelativePath(defaultOpenFileRelativePath);

                    for (TemplateFileEntry entry : entries) {
                        String rel = normalizeRelativePath(entry.getRelativePath());
                        if (rel.isEmpty()) continue;
                        File mirrorTarget = new File(mirrorRoot, rel);
                        if (entry.isDirectory()) {
                            mirrorTarget.mkdirs();
                            ensureSafDirectoryDocument(treeUri, projectDocId, rel);
                        } else {
                            File parent = mirrorTarget.getParentFile();
                            if (parent != null && !parent.exists()) {
                                parent.mkdirs();
                            }
                            writeStringToFile(mirrorTarget, entry.getContent());
                            writeSafFileContent(treeUri, projectDocId, rel, entry.getContent());
                        }
                    }

                    saveActiveProjectMetadata();
                    return mirrorRoot;
                }
            }

            File safBaseDir = workspace.getRootFile() != null
                    ? workspace.getRootFile()
                    : tryResolveSafDocIdToFile(treeUri, treeRootDocId);
            if (safBaseDir != null && "file".equalsIgnoreCase(treeUri.getScheme())) {
                File projectRoot = new File(safBaseDir, blueprint.getProjectName());
                if (projectRoot.exists()) {
                    deleteChildrenRecursively(projectRoot);
                }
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

                this.activeProjectSource = SOURCE_FILE;
                this.activeProjectRootPath = projectRoot.getAbsolutePath();
                this.activeSafTreeUri = treeUri.toString();
                this.activeSafRootDocId = treeRootDocId.isEmpty()
                        ? blueprint.getProjectName()
                        : (treeRootDocId + "/" + blueprint.getProjectName());
                this.activeProjectName = blueprint.getProjectName();
                this.activePackageName = blueprint.getPackageName();
                this.lastOpenFileRelativePath = normalizeRelativePath(defaultOpenFileRelativePath);
                saveActiveProjectMetadata();
                return projectRoot;
            }
        }

        File baseDir = (workspace != null && workspace.getRootFile() != null)
                ? workspace.getRootFile()
                : projectsRoot;
        File projectRoot = new File(baseDir, blueprint.getProjectName());
        if (projectRoot.exists()) {
            deleteChildrenRecursively(projectRoot);
        }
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

        this.activeProjectSource = SOURCE_FILE;
        this.activeProjectRootPath = projectRoot.getAbsolutePath();
        this.activeSafTreeUri = "";
        this.activeSafRootDocId = "";
        this.activeProjectName = blueprint.getProjectName();
        this.activePackageName = blueprint.getPackageName();
        this.lastOpenFileRelativePath = normalizeRelativePath(defaultOpenFileRelativePath);
        safDocIdCache.clear();
        saveActiveProjectMetadata();
        return projectRoot;
    }

    public List<WorkspaceItem> listWorkspaces() {
        syncPersistedOsUriPermissions();
        List<WorkspaceItem> items = new ArrayList<>();
        items.add(new WorkspaceItem(
                DEFAULT_WORKSPACE_ID,
                "Default Workspace",
                "Private Storage",
                false,
                "",
                projectsRoot
        ));

        for (String uriStr : savedSafTreeUris) {
            if (uriStr == null || uriStr.trim().isEmpty()) continue;
            try {
                Uri treeUri = Uri.parse(uriStr);
                String name = extractSafTreeDisplayName(treeUri);
                String subtitle = extractSafTreeSubtitle(treeUri);
                File localFile = tryResolveSafDocIdToFile(treeUri, safeGetTreeDocumentId(treeUri));
                items.add(new WorkspaceItem(
                        "saf:" + uriStr,
                        name,
                        subtitle,
                        true,
                        uriStr,
                        localFile
                ));
            } catch (Exception ignored) {
            }
        }
        return items;
    }

    public WorkspaceItem findWorkspaceById(String workspaceId) {
        if (workspaceId == null || workspaceId.trim().isEmpty()) {
            return null;
        }
        List<WorkspaceItem> all = listWorkspaces();
        for (WorkspaceItem item : all) {
            if (item.getId().equals(workspaceId)) {
                return item;
            }
        }
        return null;
    }

    /**
     * Persists the SAF directory tree permission in the Android OS via {@code takePersistableUriPermission}
     * so the user never has to re-grant access on subsequent app launches, and registers the workspace.
     */
    public WorkspaceItem addSafWorkspace(Context context, Uri treeUri) {
        if (treeUri == null) {
            return null;
        }
        if (context != null) {
            this.appContext = context.getApplicationContext();
            int takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            try {
                this.appContext.getContentResolver().takePersistableUriPermission(treeUri, takeFlags);
            } catch (SecurityException e) {
                try {
                    this.appContext.getContentResolver().takePersistableUriPermission(
                            treeUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                    );
                } catch (Exception ignored) {
                }
            } catch (Exception ignored) {
            }
        }
        String uriStr = treeUri.toString();
        savedSafTreeUris.add(uriStr);
        saveWorkspaces();

        String name = extractSafTreeDisplayName(treeUri);
        String subtitle = extractSafTreeSubtitle(treeUri);
        File localFile = tryResolveSafDocIdToFile(treeUri, safeGetTreeDocumentId(treeUri));
        return new WorkspaceItem(
                "saf:" + uriStr,
                name,
                subtitle,
                true,
                uriStr,
                localFile
        );
    }

    /**
     * Lists direct child directories inside the specified workspace at {@code relativeDirPath}.
     */
    public List<VfsNode> listWorkspaceDirectories(String workspaceId, String relativeDirPath) {
        WorkspaceItem workspace = findWorkspaceById(workspaceId);
        if (workspace == null) {
            return Collections.emptyList();
        }
        String normDir = normalizeRelativePath(relativeDirPath);
        int depth = computeDepth(normDir);

        if (!workspace.isSaf()) {
            File baseDir = workspace.getRootFile() != null ? workspace.getRootFile() : projectsRoot;
            File targetDir = normDir.isEmpty() ? baseDir : new File(baseDir, normDir);
            if (!targetDir.exists() || !targetDir.isDirectory()) {
                return Collections.emptyList();
            }
            File[] rawChildren = targetDir.listFiles();
            if (rawChildren == null || rawChildren.length == 0) {
                return Collections.emptyList();
            }
            List<VfsNode> dirs = new ArrayList<>();
            for (File child : rawChildren) {
                if (child.isDirectory()) {
                    String name = child.getName();
                    String childRel = normDir.isEmpty() ? name : (normDir + "/" + name);
                    dirs.add(new VfsNode(childRel, normDir, name, VfsNodeType.DIRECTORY, "", depth, 0));
                }
            }
            sortNodes(dirs);
            return dirs;
        }

        Uri treeUri = Uri.parse(workspace.getUriString());
        String rootDocId = safeGetTreeDocumentId(treeUri);
        String targetDocId = resolveSafDocumentId(treeUri, rootDocId, normDir);
        List<VfsNode> safDirs = new ArrayList<>();
        if (targetDocId != null && appContext != null) {
            List<SafDocEntry> entries = querySafChildEntries(treeUri, targetDocId);
            for (SafDocEntry entry : entries) {
                if (entry.isDirectory) {
                    String childRel = normDir.isEmpty() ? entry.name : (normDir + "/" + entry.name);
                    safDirs.add(new VfsNode(childRel, normDir, entry.name, VfsNodeType.DIRECTORY, "", depth, 0));
                }
            }
        }
        if (safDirs.isEmpty()) {
            File localDir = tryResolveSafDocIdToFile(treeUri, targetDocId != null ? targetDocId : rootDocId);
            if (localDir != null && localDir.exists() && localDir.isDirectory()) {
                File[] children = localDir.listFiles();
                if (children != null) {
                    for (File child : children) {
                        if (child.isDirectory()) {
                            String name = child.getName();
                            String childRel = normDir.isEmpty() ? name : (normDir + "/" + name);
                            safDirs.add(new VfsNode(childRel, normDir, name, VfsNodeType.DIRECTORY, "", depth, 0));
                        }
                    }
                }
            }
        }
        sortNodes(safDirs);
        return safDirs;
    }

    /**
     * Activates the currently viewed folder inside {@code workspaceId} at {@code relativeDirPath}
     * as the active Project Home in the Project File Manager.
     */
    public boolean openWorkspaceDirectoryAsProject(String workspaceId, String relativeDirPath) {
        WorkspaceItem workspace = findWorkspaceById(workspaceId);
        if (workspace == null) {
            return false;
        }
        String normDir = normalizeRelativePath(relativeDirPath);
        safDocIdCache.clear();

        if (!workspace.isSaf()) {
            File baseDir = workspace.getRootFile() != null ? workspace.getRootFile() : projectsRoot;
            File targetDir = normDir.isEmpty() ? baseDir : new File(baseDir, normDir);
            if (!targetDir.exists()) {
                targetDir.mkdirs();
            }
            if (!targetDir.isDirectory()) {
                return false;
            }
            this.activeProjectSource = SOURCE_FILE;
            this.activeProjectRootPath = targetDir.getAbsolutePath();
            this.activeSafTreeUri = "";
            this.activeSafRootDocId = "";
            this.activeProjectName = normDir.isEmpty() ? workspace.getName() : targetDir.getName();
            this.lastOpenFileRelativePath = "";
            this.activePackageName = detectPackageNameForActiveProject();
            saveActiveProjectMetadata();
            return true;
        }

        Uri treeUri = Uri.parse(workspace.getUriString());
        String treeRootDocId = safeGetTreeDocumentId(treeUri);
        String resolvedDocId = resolveSafDocumentId(treeUri, treeRootDocId, normDir);
        if (resolvedDocId == null || resolvedDocId.isEmpty()) {
            resolvedDocId = normDir.isEmpty() ? treeRootDocId : (treeRootDocId + "/" + normDir);
        }

        String folderName;
        if (normDir.isEmpty()) {
            folderName = workspace.getName();
        } else {
            int lastSlash = normDir.lastIndexOf('/');
            folderName = lastSlash >= 0 ? normDir.substring(lastSlash + 1) : normDir;
        }

        if ("file".equalsIgnoreCase(treeUri.getScheme())) {
            File localResolved = tryResolveSafDocIdToFile(treeUri, resolvedDocId);
            if (localResolved != null && localResolved.exists() && localResolved.isDirectory()) {
                this.activeProjectSource = SOURCE_FILE;
                this.activeProjectRootPath = localResolved.getAbsolutePath();
                this.activeSafTreeUri = treeUri.toString();
                this.activeSafRootDocId = resolvedDocId;
                this.activeProjectName = folderName;
                this.lastOpenFileRelativePath = "";
                this.activePackageName = detectPackageNameForActiveProject();
                saveActiveProjectMetadata();
                return true;
            }
        }

        File mirrorRoot = new File(projectsRoot, folderName);
        if (!mirrorRoot.exists()) {
            mirrorRoot.mkdirs();
        }
        this.activeProjectSource = SOURCE_SAF;
        this.activeProjectRootPath = mirrorRoot.getAbsolutePath();
        this.activeSafTreeUri = treeUri.toString();
        this.activeSafRootDocId = resolvedDocId;
        this.activeProjectName = folderName;
        this.lastOpenFileRelativePath = "";
        this.activePackageName = detectPackageNameForActiveProject();
        saveActiveProjectMetadata();
        return true;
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
        this.activeProjectSource = SOURCE_FILE;
        this.activeProjectRootPath = "";
        this.activeSafTreeUri = "";
        this.activeSafRootDocId = "";
        this.activeProjectName = "";
        this.activePackageName = "";
        this.lastOpenFileRelativePath = "";
        safDocIdCache.clear();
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
        if (!hasActiveProject()) {
            return Collections.emptyList();
        }

        String filter = searchQuery != null ? searchQuery.trim().toLowerCase(Locale.US) : "";
        String normDir = normalizeRelativePath(relativeDirPath);

        if (isSafActiveProject()) {
            Uri treeUri = Uri.parse(activeSafTreeUri);
            if (!filter.isEmpty()) {
                List<VfsNode> matched = new ArrayList<>();
                collectMatchingSafFilesRecursive(treeUri, activeSafRootDocId, "", filter, matched);
                return matched;
            }
            String targetDocId = resolveSafDocumentId(treeUri, activeSafRootDocId, normDir);
            if (targetDocId == null) {
                return Collections.emptyList();
            }
            List<SafDocEntry> entries = querySafChildEntries(treeUri, targetDocId);
            List<VfsNode> nodes = new ArrayList<>(entries.size());
            int depth = computeDepth(normDir);
            for (SafDocEntry entry : entries) {
                String childRel = normDir.isEmpty() ? entry.name : (normDir + "/" + entry.name);
                if (entry.isDirectory) {
                    nodes.add(new VfsNode(childRel, normDir, entry.name, VfsNodeType.DIRECTORY, "", depth, 0));
                } else {
                    nodes.add(new VfsNode(
                            childRel,
                            normDir,
                            entry.name,
                            VfsNodeType.FILE,
                            extractExtension(entry.name),
                            depth,
                            (int) Math.min(Integer.MAX_VALUE, entry.sizeBytes)
                    ));
                }
            }
            sortNodes(nodes);
            return nodes;
        }

        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null || !projectRoot.exists()) {
            return Collections.emptyList();
        }

        if (!filter.isEmpty()) {
            List<VfsNode> matched = new ArrayList<>();
            collectMatchingFilesRecursive(projectRoot, "", filter, matched);
            return matched;
        }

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

        sortNodes(nodes);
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
        String norm = normalizeRelativePath(trimmed);
        if (norm.isEmpty()) return null;

        if (isSafActiveProject()) {
            Uri treeUri = Uri.parse(activeSafTreeUri);
            String docId = resolveSafDocumentId(treeUri, activeSafRootDocId, norm);
            if (docId == null) return null;
            SafDocEntry meta = querySafSingleEntry(treeUri, docId);
            String parent = extractParentPath(norm);
            int lastSlash = norm.lastIndexOf('/');
            String fallbackName = lastSlash >= 0 ? norm.substring(lastSlash + 1) : norm;
            String name = (meta != null && !meta.name.isEmpty()) ? meta.name : fallbackName;
            boolean isDir = meta != null && meta.isDirectory;
            int size = (meta != null && !isDir) ? (int) Math.min(Integer.MAX_VALUE, meta.sizeBytes) : 0;
            return new VfsNode(
                    norm,
                    parent,
                    name,
                    isDir ? VfsNodeType.DIRECTORY : VfsNodeType.FILE,
                    isDir ? "" : extractExtension(name),
                    computeDepth(norm),
                    size
            );
        }

        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return null;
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
        String norm = normalizeRelativePath(trimmed);
        if (norm.isEmpty()) return "";

        if (isSafActiveProject()) {
            if (appContext == null) return "";
            try {
                Uri treeUri = Uri.parse(activeSafTreeUri);
                String docId = resolveSafDocumentId(treeUri, activeSafRootDocId, norm);
                if (docId == null) return "";
                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                String text = readSafUriToString(appContext.getContentResolver(), docUri);
                File mirrorRoot = getActiveProjectRootDir();
                if (mirrorRoot != null) {
                    File mirrorFile = new File(mirrorRoot, norm);
                    File mirrorParent = mirrorFile.getParentFile();
                    if (mirrorParent != null && !mirrorParent.exists()) {
                        mirrorParent.mkdirs();
                    }
                    writeStringToFile(mirrorFile, text);
                }
                return text;
            } catch (Throwable e) {
                return "";
            }
        }

        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return "";
        File file = new File(projectRoot, norm);
        if (!file.exists() || !file.isFile()) return "";
        return readFileToString(file);
    }

    /** Capture the destination before Gradle starts; switching workspaces cannot redirect an export. */
    public static final class BuildArtifactTarget {
        private final File root;
        private final String treeUri;
        private final String rootDocId;

        private BuildArtifactTarget(File root, String treeUri, String rootDocId) {
            this.root = root;
            this.treeUri = treeUri;
            this.rootDocId = rootDocId;
        }

        public boolean isShared() {
            return !treeUri.isEmpty();
        }
    }

    public BuildArtifactTarget captureBuildArtifactTarget() {
        File root = getActiveProjectRootDir();
        if (root == null) return null;
        boolean saf = isSafActiveProject();
        return new BuildArtifactTarget(root, saf ? activeSafTreeUri : "", saf ? activeSafRootDocId : "");
    }

    public boolean isActiveBuildArtifactTarget(BuildArtifactTarget target) {
        BuildArtifactTarget current = captureBuildArtifactTarget();
        return target != null && current != null && target.root.equals(current.root)
                && target.treeUri.equals(current.treeUri) && target.rootDocId.equals(current.rootDocId);
    }

    /**
     * Publish a generated APK to its original SAF project at the same relative path.
     * Ordinary filesystem projects already contain the output and require no copy.
     * A successful return means the shared document was read back and verified.
     */
    public void publishBuildArtifact(BuildArtifactTarget target, File artifact, String relativePath) throws IOException {
        if (target == null || artifact == null || !artifact.isFile() || artifact.length() <= 0) {
            throw new IOException("Build artifact is missing or empty");
        }
        String norm = normalizeRelativePath(relativePath);
        if (norm.isEmpty() || !new File(target.root, norm).getCanonicalFile().equals(artifact.getCanonicalFile())
                || !artifact.getCanonicalPath().startsWith(target.root.getCanonicalPath() + File.separator)) {
            throw new IOException("Build artifact is outside the selected project");
        }
        if (!target.isShared()) return;
        if (appContext == null) throw new IOException("Shared storage is unavailable");

        Uri tree = Uri.parse(target.treeUri);
        ContentResolver resolver = appContext.getContentResolver();
        // A document may have been removed by an external file manager since the previous build.
        safDocIdCache.clear();
        String existing = resolveSafDocumentId(tree, target.rootDocId, norm);
        String docId = ensureSafFileDocument(tree, target.rootDocId, norm);
        if (docId == null || docId.isEmpty()) throw new IOException("Cannot create shared APK: " + norm);
        Uri docUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
        try {
            SafDocEntry meta = querySafSingleEntry(tree, docId);
            String expectedName = norm.substring(norm.lastIndexOf('/') + 1);
            if (meta == null || meta.isDirectory || !expectedName.equals(meta.name)) {
                throw new IOException("Shared storage did not create the requested output file");
            }
            BinaryArtifactTransfer.copyAndVerify(artifact,
                    () -> openTruncatingSafOutput(resolver, docUri),
                    () -> resolver.openInputStream(docUri));
        } catch (IOException | RuntimeException e) {
            // Don't leave a newly-created partial APK visible as a successful build.
            // An existing document is not deleted on failure; the valid local APK remains available.
            if (existing == null) {
                try { DocumentsContract.deleteDocument(resolver, docUri); } catch (Exception ignored) {}
            }
            throw new IOException("Cannot publish APK to shared storage: " + e.getMessage(), e);
        } finally {
            safDocIdCache.clear();
        }
    }

    private static OutputStream openTruncatingSafOutput(ContentResolver resolver, Uri uri) throws IOException {
        IOException first;
        try {
            OutputStream out = resolver.openOutputStream(uri, "rwt");
            if (out != null) return out;
            first = new IOException("Provider returned no output stream");
        } catch (IOException | IllegalArgumentException e) {
            first = new IOException("Provider rejected rwt mode", e);
        }
        try {
            OutputStream out = resolver.openOutputStream(uri, "wt");
            if (out != null) return out;
        } catch (IOException | IllegalArgumentException e) {
            first.addSuppressed(e);
        }
        throw first;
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
        String norm = normalizeRelativePath(trimmed);
        if (norm.isEmpty()) return null;

        if (isSafActiveProject()) {
            if (appContext == null) return null;
            Uri treeUri = Uri.parse(activeSafTreeUri);
            String contentStr = content != null ? content : "";
            String fileDocId = writeSafFileContent(treeUri, activeSafRootDocId, norm, contentStr);
            if (fileDocId == null) return null;

            File mirrorRoot = getActiveProjectRootDir();
            if (mirrorRoot != null) {
                File mirrorFile = new File(mirrorRoot, norm);
                File mirrorParent = mirrorFile.getParentFile();
                if (mirrorParent != null && !mirrorParent.exists()) {
                    mirrorParent.mkdirs();
                }
                writeStringToFile(mirrorFile, contentStr);
            }

            String parent = extractParentPath(norm);
            int lastSlash = norm.lastIndexOf('/');
            String name = lastSlash >= 0 ? norm.substring(lastSlash + 1) : norm;
            int byteLen = contentStr.getBytes(StandardCharsets.UTF_8).length;
            return new VfsNode(
                    norm,
                    parent,
                    name,
                    VfsNodeType.FILE,
                    extractExtension(name),
                    computeDepth(norm),
                    byteLen
            );
        }

        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return null;
        File file = new File(projectRoot, norm);
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        writeStringToFile(file, content != null ? content : "");
        return getNode(norm);
    }

    public boolean deletePath(String relativePath) {
        String norm = normalizeRelativePath(relativePath);
        if (norm.isEmpty()) return false;

        if (isSafActiveProject()) {
            if (appContext == null) return false;
            try {
                Uri treeUri = Uri.parse(activeSafTreeUri);
                String docId = resolveSafDocumentId(treeUri, activeSafRootDocId, norm);
                if (docId == null) return false;
                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                boolean deleted = DocumentsContract.deleteDocument(appContext.getContentResolver(), docUri);
                safDocIdCache.clear();
                File mirrorRoot = getActiveProjectRootDir();
                if (mirrorRoot != null) {
                    File mirrorTarget = new File(mirrorRoot, norm);
                    if (mirrorTarget.exists()) {
                        if (mirrorTarget.isDirectory()) {
                            deleteChildrenRecursively(mirrorTarget);
                        }
                        mirrorTarget.delete();
                    }
                }
                return deleted;
            } catch (Throwable e) {
                return false;
            }
        }

        File projectRoot = getActiveProjectRootDir();
        if (projectRoot == null) return false;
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

    private void collectMatchingSafFilesRecursive(
            Uri treeUri,
            String currentDocId,
            String currentRelPath,
            String lowerQuery,
            List<VfsNode> out
    ) {
        List<SafDocEntry> children = querySafChildEntries(treeUri, currentDocId);
        for (SafDocEntry child : children) {
            String rel = currentRelPath.isEmpty() ? child.name : (currentRelPath + "/" + child.name);
            if (child.isDirectory) {
                collectMatchingSafFilesRecursive(treeUri, child.documentId, rel, lowerQuery, out);
            } else if (child.name.toLowerCase(Locale.US).contains(lowerQuery)
                    || rel.toLowerCase(Locale.US).contains(lowerQuery)) {
                out.add(new VfsNode(
                        rel,
                        currentRelPath,
                        child.name,
                        VfsNodeType.FILE,
                        extractExtension(child.name),
                        computeDepth(rel),
                        (int) Math.min(Integer.MAX_VALUE, child.sizeBytes)
                ));
            }
        }
    }

    private static void sortNodes(List<VfsNode> nodes) {
        Collections.sort(nodes, new Comparator<VfsNode>() {
            @Override
            public int compare(VfsNode a, VfsNode b) {
                if (a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
    }

    private String detectPackageNameForActiveProject() {
        String gradleContent = readFile("app/build.gradle");
        if (gradleContent.isEmpty()) {
            gradleContent = readFile("app/build.gradle.kts");
        }
        if (!gradleContent.isEmpty()) {
            Matcher m = APPLICATION_ID_PATTERN.matcher(gradleContent);
            if (m.find()) {
                return m.group(1);
            }
        }
        String manifestContent = readFile("app/src/main/AndroidManifest.xml");
        if (!manifestContent.isEmpty()) {
            Matcher m = MANIFEST_PACKAGE_PATTERN.matcher(manifestContent);
            if (m.find()) {
                return m.group(1);
            }
        }
        return activeProjectName;
    }

    private void loadSavedWorkspaces() {
        if (!workspacesFile.exists()) {
            return;
        }
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(workspacesFile)) {
            props.load(fis);
            int count = Integer.parseInt(props.getProperty(KEY_SAF_URI_COUNT, "0").trim());
            for (int i = 0; i < count; i++) {
                String uri = props.getProperty(KEY_SAF_URI_PREFIX + i, "").trim();
                if (!uri.isEmpty()) {
                    savedSafTreeUris.add(uri);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void saveWorkspaces() {
        if (!workspaceRoot.exists()) {
            workspaceRoot.mkdirs();
        }
        Properties props = new Properties();
        int idx = 0;
        for (String uri : savedSafTreeUris) {
            if (uri != null && !uri.trim().isEmpty()) {
                props.setProperty(KEY_SAF_URI_PREFIX + idx, uri.trim());
                idx++;
            }
        }
        props.setProperty(KEY_SAF_URI_COUNT, String.valueOf(idx));
        try (FileOutputStream fos = new FileOutputStream(workspacesFile)) {
            props.store(fos, "DevBin Saved SAF Workspaces");
        } catch (IOException ignored) {
        }
    }

    private void syncPersistedOsUriPermissions() {
        if (appContext == null) {
            return;
        }
        try {
            List<UriPermission> permissions = appContext.getContentResolver().getPersistedUriPermissions();
            if (permissions == null) return;
            boolean changed = false;
            for (UriPermission perm : permissions) {
                if (perm != null && perm.isReadPermission() && perm.getUri() != null) {
                    String uriStr = perm.getUri().toString();
                    if (savedSafTreeUris.add(uriStr)) {
                        changed = true;
                    }
                }
            }
            if (changed) {
                saveWorkspaces();
            }
        } catch (Exception ignored) {
        }
    }

    private void loadActiveProjectMetadata() {
        if (!stateFile.exists()) {
            return;
        }
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(stateFile)) {
            props.load(fis);
            String savedSource = props.getProperty(KEY_PROJECT_SOURCE, SOURCE_FILE).trim();
            String savedRootPath = props.getProperty(KEY_PROJECT_ROOT_PATH, "").trim();
            String savedSafUri = props.getProperty(KEY_SAF_TREE_URI, "").trim();
            String savedSafDocId = props.getProperty(KEY_SAF_ROOT_DOC_ID, "").trim();
            String savedProject = props.getProperty(KEY_PROJECT_NAME, "").trim();
            String savedPkg = props.getProperty(KEY_PACKAGE_NAME, "").trim();
            String savedFile = props.getProperty(KEY_LAST_OPEN_FILE, "").trim();

            if (savedProject.isEmpty()) {
                return;
            }

            if ((SOURCE_SAF.equals(savedSource) || !savedSafUri.isEmpty())
                    && !savedSafUri.isEmpty()
                    && !savedSafUri.startsWith("file:")) {
                File mirrorRoot = new File(projectsRoot, savedProject);
                if (!mirrorRoot.exists()) {
                    mirrorRoot.mkdirs();
                }
                this.activeProjectSource = SOURCE_SAF;
                this.activeProjectRootPath = mirrorRoot.getAbsolutePath();
                this.activeSafTreeUri = savedSafUri;
                this.activeSafRootDocId = savedSafDocId;
                this.activeProjectName = savedProject;
                this.activePackageName = savedPkg;
                this.lastOpenFileRelativePath = savedFile;
                return;
            }

            File projectDir = !savedRootPath.isEmpty()
                    ? new File(savedRootPath)
                    : new File(projectsRoot, savedProject);
            if (projectDir.exists() && projectDir.isDirectory()) {
                this.activeProjectSource = SOURCE_FILE;
                this.activeProjectRootPath = projectDir.getAbsolutePath();
                this.activeSafTreeUri = savedSafUri;
                this.activeSafRootDocId = savedSafDocId;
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
        props.setProperty(KEY_PROJECT_SOURCE, activeProjectSource);
        props.setProperty(KEY_PROJECT_ROOT_PATH, activeProjectRootPath);
        props.setProperty(KEY_SAF_TREE_URI, activeSafTreeUri);
        props.setProperty(KEY_SAF_ROOT_DOC_ID, activeSafRootDocId);
        props.setProperty(KEY_PROJECT_NAME, activeProjectName);
        props.setProperty(KEY_PACKAGE_NAME, activePackageName);
        props.setProperty(KEY_LAST_OPEN_FILE, lastOpenFileRelativePath);
        try (FileOutputStream fos = new FileOutputStream(stateFile)) {
            props.store(fos, "DevBin Active Project State");
        } catch (IOException ignored) {
        }
    }

    private static final class SafDocEntry {
        final String documentId;
        final String name;
        final boolean isDirectory;
        final long sizeBytes;

        SafDocEntry(String documentId, String name, boolean isDirectory, long sizeBytes) {
            this.documentId = documentId;
            this.name = name;
            this.isDirectory = isDirectory;
            this.sizeBytes = sizeBytes;
        }
    }

    private static String safeGetTreeDocumentId(Uri treeUri) {
        if (treeUri == null) return "";
        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            if (docId != null && !docId.isEmpty()) {
                return docId;
            }
        } catch (Exception ignored) {
        }
        String lastSeg = treeUri.getLastPathSegment();
        return lastSeg != null ? lastSeg : "";
    }

    private static String extractSafTreeDisplayName(Uri treeUri) {
        String docId = safeGetTreeDocumentId(treeUri);
        if (docId.isEmpty()) {
            return "Device Storage";
        }
        int colonIdx = docId.indexOf(':');
        String pathPart = colonIdx >= 0 ? docId.substring(colonIdx + 1) : docId;
        pathPart = normalizeRelativePath(pathPart);
        if (pathPart.isEmpty()) {
            return "Internal Storage";
        }
        int slashIdx = pathPart.lastIndexOf('/');
        return slashIdx >= 0 ? pathPart.substring(slashIdx + 1) : pathPart;
    }

    private static String extractSafTreeSubtitle(Uri treeUri) {
        String docId = safeGetTreeDocumentId(treeUri);
        if (docId.startsWith("primary:")) {
            String rel = docId.substring("primary:".length());
            return rel.isEmpty() ? "Internal Storage" : ("Internal Storage/" + rel);
        }
        return docId.isEmpty() ? "Device Storage" : docId;
    }

    private static File tryResolveSafDocIdToFile(Uri treeUri, String docId) {
        if (treeUri == null) return null;
        if ("file".equalsIgnoreCase(treeUri.getScheme()) && treeUri.getPath() != null) {
            File base = new File(treeUri.getPath());
            if (docId == null || docId.isEmpty() || docId.equals(treeUri.getLastPathSegment())) {
                return base;
            }
            return new File(base, docId);
        }
        if (docId != null && docId.startsWith("primary:")) {
            String rel = normalizeRelativePath(docId.substring("primary:".length()));
            File extRoot = Environment.getExternalStorageDirectory();
            if (extRoot != null) {
                return rel.isEmpty() ? extRoot : new File(extRoot, rel);
            }
        }
        return null;
    }

    private String resolveSafDocumentId(Uri treeUri, String rootDocId, String relativePath) {
        String norm = normalizeRelativePath(relativePath);
        if (norm.isEmpty()) {
            return rootDocId;
        }
        String cacheKey = treeUri.toString() + "::" + rootDocId + "::" + norm;
        String cached = safDocIdCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        String[] segments = norm.split("/");
        String currentDocId = rootDocId;
        StringBuilder partialPath = new StringBuilder();
        for (String seg : segments) {
            if (seg.isEmpty()) continue;
            if (partialPath.length() > 0) partialPath.append('/');
            partialPath.append(seg);
            String stepCacheKey = treeUri.toString() + "::" + rootDocId + "::" + partialPath;
            String stepCached = safDocIdCache.get(stepCacheKey);
            if (stepCached != null) {
                currentDocId = stepCached;
                continue;
            }
            List<SafDocEntry> children = querySafChildEntries(treeUri, currentDocId);
            String matchedDocId = null;
            for (SafDocEntry entry : children) {
                if (entry.name.equals(seg)) {
                    matchedDocId = entry.documentId;
                    break;
                }
            }
            if (matchedDocId == null) {
                return null;
            }
            safDocIdCache.put(stepCacheKey, matchedDocId);
            currentDocId = matchedDocId;
        }
        return currentDocId;
    }

    private String ensureSafDirectoryDocument(Uri treeUri, String rootDocId, String relativeDirPath) {
        if (appContext == null) return null;
        String norm = normalizeRelativePath(relativeDirPath);
        if (norm.isEmpty()) return rootDocId;

        String existing = resolveSafDocumentId(treeUri, rootDocId, norm);
        if (existing != null) {
            return existing;
        }

        String[] segments = norm.split("/");
        String currentParentDocId = rootDocId;
        ContentResolver resolver = appContext.getContentResolver();
        StringBuilder partialPath = new StringBuilder();

        for (String dirName : segments) {
            if (dirName.isEmpty()) continue;
            if (partialPath.length() > 0) partialPath.append('/');
            partialPath.append(dirName);

            List<SafDocEntry> children = querySafChildEntries(treeUri, currentParentDocId);
            String foundDirDocId = null;
            for (SafDocEntry entry : children) {
                if (entry.isDirectory && entry.name.equals(dirName)) {
                    foundDirDocId = entry.documentId;
                    break;
                }
            }
            if (foundDirDocId == null) {
                try {
                    Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentParentDocId);
                    Uri createdDirUri = DocumentsContract.createDocument(
                            resolver,
                            parentUri,
                            DocumentsContract.Document.MIME_TYPE_DIR,
                            dirName
                    );
                    if (createdDirUri == null) return null;
                    foundDirDocId = DocumentsContract.getDocumentId(createdDirUri);
                } catch (Exception e) {
                    return null;
                }
            }
            safDocIdCache.put(treeUri.toString() + "::" + rootDocId + "::" + partialPath, foundDirDocId);
            currentParentDocId = foundDirDocId;
        }
        return currentParentDocId;
    }

    private String ensureSafFileDocument(Uri treeUri, String rootDocId, String relativeFilePath) {
        if (appContext == null || treeUri == null || rootDocId == null) return null;
        String norm = normalizeRelativePath(relativeFilePath);
        if (norm.isEmpty()) return null;

        String cacheKey = treeUri.toString() + "::" + rootDocId + "::" + norm;
        String cached = safDocIdCache.get(cacheKey);
        if (cached != null && !cached.isEmpty()) {
            return cached;
        }

        String parentPath = extractParentPath(norm);
        String currentParentDocId = parentPath.isEmpty()
                ? rootDocId
                : ensureSafDirectoryDocument(treeUri, rootDocId, parentPath);
        if (currentParentDocId == null || currentParentDocId.isEmpty()) {
            return null;
        }

        int lastSlash = norm.lastIndexOf('/');
        String fileName = lastSlash >= 0 ? norm.substring(lastSlash + 1) : norm;

        List<SafDocEntry> children = querySafChildEntries(treeUri, currentParentDocId);
        for (SafDocEntry entry : children) {
            if (!entry.isDirectory && entry.name.equals(fileName)) {
                safDocIdCache.put(cacheKey, entry.documentId);
                return entry.documentId;
            }
        }

        ContentResolver resolver = appContext.getContentResolver();
        String mimeType = resolveSafMimeTypeForFileName(fileName);
        try {
            Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentParentDocId);
            Uri createdFileUri = null;
            try {
                createdFileUri = DocumentsContract.createDocument(
                        resolver,
                        parentUri,
                        mimeType,
                        fileName
                );
            } catch (Throwable ignored) {
            }
            if (createdFileUri == null && !"application/octet-stream".equals(mimeType)) {
                try {
                    createdFileUri = DocumentsContract.createDocument(
                            resolver,
                            parentUri,
                            "application/octet-stream",
                            fileName
                    );
                } catch (Throwable ignored) {
                }
            }
            if (createdFileUri == null) {
                return null;
            }
            String createdDocId = DocumentsContract.getDocumentId(createdFileUri);
            SafDocEntry createdMeta = querySafSingleEntry(treeUri, createdDocId);
            if (createdMeta != null && !createdMeta.name.isEmpty() && !createdMeta.name.equals(fileName)) {
                try {
                    Uri renamedUri = DocumentsContract.renameDocument(resolver, createdFileUri, fileName);
                    if (renamedUri != null) {
                        String renamedDocId = DocumentsContract.getDocumentId(renamedUri);
                        if (renamedDocId != null && !renamedDocId.isEmpty()) {
                            createdDocId = renamedDocId;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            safDocIdCache.put(cacheKey, createdDocId);
            return createdDocId;
        } catch (Throwable e) {
            return null;
        }
    }

    private String writeSafFileContent(Uri treeUri, String rootDocId, String relativeFilePath, String content) {
        if (appContext == null || treeUri == null || rootDocId == null) return null;
        String fileDocId = ensureSafFileDocument(treeUri, rootDocId, relativeFilePath);
        if (fileDocId == null || fileDocId.isEmpty()) return null;
        try {
            Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, fileDocId);
            writeStringToSafUri(appContext.getContentResolver(), docUri, content != null ? content : "");
            return fileDocId;
        } catch (Throwable e) {
            return null;
        }
    }

    private static String resolveSafMimeTypeForFileName(String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return "application/octet-stream";
        }
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot >= 0 && lastDot < fileName.length() - 1) {
            String ext = fileName.substring(lastDot + 1).toLowerCase(Locale.US);
            if ("apk".equals(ext)) return "application/vnd.android.package-archive";
            try {
                MimeTypeMap map = MimeTypeMap.getSingleton();
                if (map != null) {
                    String mapped = map.getMimeTypeFromExtension(ext);
                    if (mapped != null && !mapped.isEmpty()) {
                        return mapped;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return "application/octet-stream";
    }

    private List<SafDocEntry> querySafChildEntries(Uri treeUri, String parentDocId) {
        if (appContext == null || treeUri == null || parentDocId == null) {
            return Collections.emptyList();
        }
        List<SafDocEntry> entries = new ArrayList<>();
        String[] projection = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
        };
        try {
            Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
            try (Cursor cursor = appContext.getContentResolver().query(childrenUri, projection, null, null, null)) {
                if (cursor != null) {
                    while (cursor.moveToNext()) {
                        String docId = cursor.getString(0);
                        String name = cursor.getString(1);
                        String mime = cursor.getString(2);
                        long size = cursor.isNull(3) ? 0L : cursor.getLong(3);
                        if (docId != null && name != null) {
                            boolean isDir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                            entries.add(new SafDocEntry(docId, name, isDir, size));
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return entries;
    }

    private SafDocEntry querySafSingleEntry(Uri treeUri, String docId) {
        if (appContext == null || treeUri == null || docId == null) {
            return null;
        }
        String[] projection = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
        };
        try {
            Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
            try (Cursor cursor = appContext.getContentResolver().query(docUri, projection, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    String id = cursor.getString(0);
                    String name = cursor.getString(1);
                    String mime = cursor.getString(2);
                    long size = cursor.isNull(3) ? 0L : cursor.getLong(3);
                    boolean isDir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                    return new SafDocEntry(id != null ? id : docId, name != null ? name : "", isDir, size);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String readSafUriToString(ContentResolver resolver, Uri docUri) {
        try (InputStream is = resolver.openInputStream(docUri);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            if (is == null) return "";
            byte[] buf = new byte[4096];
            int read;
            while ((read = is.read(buf)) != -1) {
                bos.write(buf, 0, read);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable e) {
            return "";
        }
    }

    private static boolean writeStringToSafUri(ContentResolver resolver, Uri docUri, String content) {
        byte[] bytes = (content != null ? content : "").getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = resolver.openOutputStream(docUri, "rwt")) {
            if (os != null) {
                os.write(bytes);
                os.flush();
                return true;
            }
        } catch (Throwable ignored) {
        }
        try (OutputStream os = resolver.openOutputStream(docUri, "wt")) {
            if (os != null) {
                os.write(bytes);
                os.flush();
                return true;
            }
        } catch (Throwable ignored) {
        }
        try (OutputStream os = resolver.openOutputStream(docUri)) {
            if (os != null) {
                if (os instanceof FileOutputStream) {
                    try {
                        ((FileOutputStream) os).getChannel().truncate(0);
                    } catch (Throwable ignored) {
                    }
                }
                os.write(bytes);
                os.flush();
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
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

