package com.example.core.toolchain.packages;

import com.example.core.toolchain.RuntimeTempManager;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Industry-standard, modular Toolchain Package Manager responsible for:
 * <ol>
 *     <li>Querying the Lumina Manifest at download request time ({@link PackageManifestClient}).</li>
 *     <li>Downloading archives with HTTP Range resume and redirect following ({@link ResumablePackageDownloader}).</li>
 *     <li>Inspecting archives for wrapper folders and extracting only the main contents into
 *         {@code <files_dir>/tools/<id>/} ({@link TarGzArchiveExtractor}).</li>
 *     <li>Persisting installed package metadata to a JSON registry file ({@link InstalledPackageRegistry}).</li>
 *     <li>Resolving {@code PATH} and {@code LD_LIBRARY_PATH} entries for every installed package ({@link PackagePathResolver}).</li>
 * </ol>
 */
public final class ToolchainPackageManager {

    public static final String TOOL_GIT = "git";
    public static final String TOOL_CURL = "curl";
    public static final String TOOL_OPENJDK = "openjdk";
    public static final String TOOL_ZSH = "zsh";
    public static final String TOOL_AAPT2 = "aapt2";

    public interface PackageInstallListener {
        void onStatus(String message);
    }

    private static volatile ToolchainPackageManager sInstance;

    private final PackageManifestClient manifestClient;
    private final ResumablePackageDownloader downloader;
    private final TarGzArchiveExtractor extractor;
    private final InstalledPackageRegistry registry;
    private final PackagePathResolver pathResolver;
    private final LuminaPackageManager lumina;
    private final ConcurrentHashMap<String, Object> toolLocks = new ConcurrentHashMap<>();

    private ToolchainPackageManager() {
        this.manifestClient = new PackageManifestClient();
        this.downloader = new ResumablePackageDownloader();
        this.extractor = new TarGzArchiveExtractor();
        this.registry = new InstalledPackageRegistry();
        this.pathResolver = new PackagePathResolver();
        this.lumina = new LuminaPackageManager(downloader, registry);
    }

    public static ToolchainPackageManager getInstance() {
        if (sInstance == null) {
            synchronized (ToolchainPackageManager.class) {
                if (sInstance == null) {
                    sInstance = new ToolchainPackageManager();
                }
            }
        }
        return sInstance;
    }

    public PackageManifestClient getManifestClient() {
        return manifestClient;
    }

    public ResumablePackageDownloader getDownloader() {
        return downloader;
    }

    public TarGzArchiveExtractor getExtractor() {
        return extractor;
    }

    public InstalledPackageRegistry getRegistry() {
        return registry;
    }

    public PackagePathResolver getPathResolver() {
        return pathResolver;
    }

    /**
     * Returns the root {@code <files_dir>/tools} directory.
     */
    public File getToolsRootDir(File filesDir) {
        File toolsDir = new File(filesDir, "tools");
        if (!toolsDir.exists()) {
            toolsDir.mkdirs();
        }
        return toolsDir;
    }

    /**
     * Returns the canonical installation directory for a tool by its manifest ID:
     * {@code <files_dir>/tools/<id>}.
     */
    public File getToolInstallDir(File filesDir, String toolId) {
        String normalizedId = normalizeToolId(toolId);
        if (LuminaPackageManager.supports(normalizedId)) return LuminaPackageManager.toolDirectory(filesDir, normalizedId);
        return new File(getToolsRootDir(filesDir), normalizedId);
    }

    /**
     * Downloads (with automatic resume on interruption), inspects, extracts flattened into
     * {@code <files_dir>/tools/<id>/}, and registers the package in {@code installed_packages.json}.
     */
    public InstalledPackageRecord installPackage(
            File filesDir,
            String toolId,
            PackageInstallListener listener
    ) throws IOException {
        String normalizedId = normalizeToolId(toolId);
        Object lock = toolLocks.computeIfAbsent(normalizedId, k -> new Object());

        synchronized (lock) {
            if (LuminaPackageManager.supports(normalizedId)) return lumina.install(filesDir, normalizedId, listener);
            if (!"aarch64".equals(LuminaPackageManager.architecture())) {
                throw new IOException("No compatible package for " + normalizedId + " on " + LuminaPackageManager.architecture());
            }
            notifyListener(listener, "Checking Lumina manifest for package '" + normalizedId + "'...");
            PackageManifest manifest = manifestClient.fetchManifest(filesDir);
            ToolPackageSpec spec = manifest.findToolById(normalizedId);
            if (spec == null) {
                spec = manifestClient.resolveToolSpec(filesDir, normalizedId);
            }

            notifyListener(listener, String.format(
                    "Resolved %s v%s (%s) from manifest (v%d)",
                    spec.getName(), spec.getVersion(), spec.getFilename(), manifest.getManifestVersion()));

            // 1. Download archive with redirect following and Range resume support
            File archiveFile = downloader.downloadArchiveResumable(
                    filesDir,
                    spec.getDownloadUrl(),
                    spec.getFilename(),
                    (msg, downloaded, total) -> notifyListener(listener, msg)
            );

            // 2. Inspect & extract into a temporary staging folder first for atomic installation
            File runtimeTmp = RuntimeTempManager.ensureRuntimeTempDir(filesDir);
            File stagingDir = new File(runtimeTmp, "pkg-stage-" + normalizedId + "-" + System.currentTimeMillis());
            if (stagingDir.exists()) {
                deleteRecursively(stagingDir);
            }
            stagingDir.mkdirs();

            try {
                extractor.extractFlattened(
                        archiveFile,
                        stagingDir,
                        msg -> notifyListener(listener, msg)
                );
            } catch (Exception extractError) {
                // If the archive was corrupted, delete it so the next attempt performs a clean download
                deleteRecursively(stagingDir);
                downloader.invalidateArchive(filesDir, spec.getFilename());
                throw new IOException("Archive extraction failed for " + spec.getFilename()
                        + " (corrupt archive removed): " + extractError.getMessage(), extractError);
            }

            // 3. Promote staging directory atomically into <files_dir>/tools/<id>
            File targetInstallDir = getToolInstallDir(filesDir, normalizedId);
            File backupDir = null;
            if (targetInstallDir.exists()) {
                backupDir = new File(getToolsRootDir(filesDir), normalizedId + "-backup-" + System.currentTimeMillis());
                if (!targetInstallDir.renameTo(backupDir)) {
                    deleteRecursively(targetInstallDir);
                }
            }

            if (!stagingDir.renameTo(targetInstallDir)) {
                targetInstallDir.mkdirs();
                copyDirectoryRecursively(stagingDir, targetInstallDir);
                deleteRecursively(stagingDir);
            }

            if (backupDir != null && backupDir.exists()) {
                deleteRecursively(backupDir);
            }

            // Ensure executable permissions on the final installed directory
            extractor.ensureExecutablePermissionsRecursively(targetInstallDir);

            // Clean up downloaded archive once successfully extracted
            downloader.invalidateArchive(filesDir, spec.getFilename());

            // 4. Resolve PATH entry and record in installed_packages.json
            File resolvedPathDir = pathResolver.resolvePathDirectory(normalizedId, targetInstallDir);
            InstalledPackageRecord record = new InstalledPackageRecord(
                    spec.getId(),
                    spec.getName(),
                    spec.getVersion(),
                    spec.getFilename(),
                    spec.getDownloadUrl(),
                    targetInstallDir.getAbsolutePath(),
                    resolvedPathDir != null ? resolvedPathDir.getAbsolutePath() : targetInstallDir.getAbsolutePath(),
                    System.currentTimeMillis(),
                    manifest.getManifestVersion()
            );
            registry.recordInstalledPackage(filesDir, record);

            notifyListener(listener, String.format(
                    "Installed %s v%s into %s (PATH += %s)",
                    record.getName(),
                    record.getVersion(),
                    targetInstallDir.getAbsolutePath(),
                    record.getPathEntry()));

            return record;
        }
    }

    /**
     * Uninstalls a tool package by deleting its installation directory, invalidating any cached
     * download archive, and removing its record from {@code installed_packages.json}.
     */
    public boolean uninstallPackage(File filesDir, String toolId) {
        String normalizedId = normalizeToolId(toolId);
        Object lock = toolLocks.computeIfAbsent(normalizedId, k -> new Object());
        synchronized (lock) {
            if (LuminaPackageManager.supports(normalizedId)) return lumina.uninstall(filesDir, normalizedId);
            File targetInstallDir = getToolInstallDir(filesDir, normalizedId);
            if (targetInstallDir.exists()) {
                deleteRecursively(targetInstallDir);
            }
            InstalledPackageRecord existing = registry.getInstalledPackage(filesDir, normalizedId);
            if (existing != null && existing.getFilename() != null && !existing.getFilename().isEmpty()) {
                downloader.invalidateArchive(filesDir, existing.getFilename());
            }
            registry.removeInstalledPackage(filesDir, normalizedId);
            return !targetInstallDir.exists();
        }
    }

    /**
     * Synchronizes existing on-disk tool installations in {@code <files_dir>/tools/<id>} with
     * {@code installed_packages.json} and returns all active {@code PATH} entries for installed packages.
     */
    public List<String> getResolvedPathEntries(File filesDir) {
        Set<String> pathEntries = new LinkedHashSet<>();
        File luminaBin = new File(LuminaPackageManager.root(filesDir), "bin");
        if (luminaBin.isDirectory()) pathEntries.add(luminaBin.getAbsolutePath());

        // 1. Include all packages registered in installed_packages.json
        List<InstalledPackageRecord> installed = registry.getInstalledPackages(filesDir);
        for (InstalledPackageRecord record : installed) {
            File installDir = new File(record.getInstallDir());
            if (installDir.exists() && installDir.isDirectory()) {
                File resolved = pathResolver.resolvePathDirectory(record.getId(), installDir);
                if (resolved != null) {
                    pathEntries.add(resolved.getAbsolutePath());
                }
            }
        }

        // 2. Also scan <files_dir>/tools/<id> for known or newly extracted tool directories
        String[] standardTools = new String[]{TOOL_GIT, TOOL_CURL, TOOL_OPENJDK, TOOL_ZSH, TOOL_AAPT2};
        for (String toolId : standardTools) {
            File toolDir = getToolInstallDir(filesDir, toolId);
            File resolved = pathResolver.resolvePathDirectory(toolId, toolDir);
            if (resolved != null) {
                pathEntries.add(resolved.getAbsolutePath());
            }
        }

        return new ArrayList<>(pathEntries);
    }

    /**
     * Returns all {@code LD_LIBRARY_PATH} entries for installed packages.
     */
    public List<String> getResolvedLibraryPathEntries(File filesDir) {
        Set<String> libEntries = new LinkedHashSet<>();
        File luminaLib = new File(LuminaPackageManager.root(filesDir), "lib");
        if (luminaLib.isDirectory()) libEntries.add(luminaLib.getAbsolutePath());
        List<InstalledPackageRecord> installed = registry.getInstalledPackages(filesDir);
        for (InstalledPackageRecord record : installed) {
            File installDir = new File(record.getInstallDir());
            for (File libDir : pathResolver.resolveLibraryDirectories(record.getId(), installDir)) {
                libEntries.add(libDir.getAbsolutePath());
            }
        }

        String[] standardTools = new String[]{TOOL_OPENJDK, TOOL_ZSH};
        for (String toolId : standardTools) {
            File toolDir = getToolInstallDir(filesDir, toolId);
            for (File libDir : pathResolver.resolveLibraryDirectories(toolId, toolDir)) {
                libEntries.add(libDir.getAbsolutePath());
            }
        }
        return new ArrayList<>(libEntries);
    }

    private static String normalizeToolId(String toolId) {
        if (toolId == null || toolId.trim().isEmpty()) {
            throw new IllegalArgumentException("toolId cannot be null or empty");
        }
        return toolId.trim().toLowerCase(Locale.US);
    }

    private static void notifyListener(PackageInstallListener listener, String message) {
        if (listener != null && message != null) {
            listener.onStatus(message);
        }
    }

    private static void deleteRecursively(File target) {
        if (target == null) return;
        try {
            if (Files.isSymbolicLink(target.toPath())) {
                Files.deleteIfExists(target.toPath());
                return;
            }
        } catch (Exception ignored) {
        }
        if (!target.exists()) return;
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        target.delete();
    }

    private static void copyDirectoryRecursively(File src, File dst) throws IOException {
        if (Files.isSymbolicLink(src.toPath())) {
            try {
                String linkTarget = android.system.Os.readlink(src.getAbsolutePath());
                Files.deleteIfExists(dst.toPath());
                android.system.Os.symlink(linkTarget, dst.getAbsolutePath());
                return;
            } catch (Exception ignored) {
            }
        }
        if (src.isDirectory()) {
            if (!dst.exists()) {
                dst.mkdirs();
            }
            File[] children = src.listFiles();
            if (children != null) {
                for (File child : children) {
                    copyDirectoryRecursively(child, new File(dst, child.getName()));
                }
            }
        } else if (src.isFile()) {
            File parent = dst.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            Files.copy(src.toPath(), dst.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            if (src.canExecute()) {
                dst.setExecutable(true, false);
            }
        }
    }
}
