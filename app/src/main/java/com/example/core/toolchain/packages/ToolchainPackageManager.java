package com.example.core.toolchain.packages;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Native tool package installation and path resolution. */
public final class ToolchainPackageManager {
    public static final String TOOL_GIT = "git";
    public static final String TOOL_CURL = "curl";
    public static final String TOOL_OPENJDK = "openjdk";
    public static final String TOOL_ZSH = "zsh";
    public static final String TOOL_AAPT2 = "aapt2";

    public interface PackageInstallListener {
        void onStatus(String message);
    }

    private static final ToolchainPackageManager INSTANCE = new ToolchainPackageManager();
    private final ResumablePackageDownloader downloader = new ResumablePackageDownloader();
    private final TarGzArchiveExtractor extractor = new TarGzArchiveExtractor();
    private final InstalledPackageRegistry registry = new InstalledPackageRegistry();
    private final PackagePathResolver pathResolver = new PackagePathResolver();
    private final LuminaPackageManager lumina = new LuminaPackageManager(downloader, registry);

    private ToolchainPackageManager() {}

    public static ToolchainPackageManager getInstance() { return INSTANCE; }
    public ResumablePackageDownloader getDownloader() { return downloader; }
    public TarGzArchiveExtractor getExtractor() { return extractor; }
    public InstalledPackageRegistry getRegistry() { return registry; }
    public PackagePathResolver getPathResolver() { return pathResolver; }

    public File getToolsRootDir(File filesDir) {
        File root = new File(filesDir, "tools");
        root.mkdirs();
        return root;
    }

    public File getToolInstallDir(File filesDir, String toolId) {
        String id = normalize(toolId);
        return LuminaPackageManager.supports(id)
                ? LuminaPackageManager.toolDirectory(filesDir, id)
                : new File(getToolsRootDir(filesDir), id);
    }

    public InstalledPackageRecord installPackage(File filesDir, String toolId,
            PackageInstallListener listener) throws IOException {
        String id = normalize(toolId);
        if (!LuminaPackageManager.supports(id)) {
            throw new IOException("Package unavailable: " + id);
        }
        return lumina.install(filesDir, id, listener);
    }

    public boolean uninstallPackage(File filesDir, String toolId) {
        String id = normalize(toolId);
        return LuminaPackageManager.supports(id) && lumina.uninstall(filesDir, id);
    }

    public List<String> getResolvedPathEntries(File filesDir) {
        List<String> paths = new ArrayList<>();
        File root = LuminaPackageManager.root(filesDir);
        paths.add(new File(root, "bin").getAbsolutePath());
        paths.add(new File(root, "lib/jvm/java-25-openjdk/bin").getAbsolutePath());
        return paths;
    }

    public List<String> getResolvedLibraryPathEntries(File filesDir) {
        List<String> paths = new ArrayList<>();
        File root = LuminaPackageManager.root(filesDir);
        paths.add(new File(root, "lib").getAbsolutePath());
        return paths;
    }

    private static String normalize(String id) {
        if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException("Empty package ID");
        return id.trim().toLowerCase(Locale.US);
    }
}
