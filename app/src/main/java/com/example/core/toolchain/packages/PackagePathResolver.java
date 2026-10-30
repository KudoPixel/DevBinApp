package com.example.core.toolchain.packages;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Resolves the appropriate {@code PATH} and {@code LD_LIBRARY_PATH} entries for installed packages.
 * <ul>
 *     <li>For packages explicitly configured to expose their root launcher script ({@code git}, {@code curl}),
 *     returns {@code <files_dir>/tools/<id>}.</li>
 *     <li>For all other packages ({@code openjdk}, {@code zsh}, {@code aapt2}, etc.), automatically locates
 *     the directory containing the package's main binary ({@code <files_dir>/tools/<id>/bin} if {@code bin/}
 *     exists and contains binaries, or {@code <files_dir>/tools/<id>} when the binary sits at the root).</li>
 * </ul>
 */
public final class PackagePathResolver {

    /**
     * Tool IDs whose root directory (containing a self-contained wrapper/launcher) must be added
     * to {@code PATH} instead of their internal {@code bin/} subdirectory.
     */
    private static final Set<String> ROOT_LAUNCHER_TOOL_IDS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("git", "curl"))
    );

    /**
     * Returns true if the given tool ID is configured to expose its root directory in {@code PATH}.
     */
    public boolean isRootLauncherTool(String toolId) {
        if (toolId == null) return false;
        return ROOT_LAUNCHER_TOOL_IDS.contains(toolId.trim().toLowerCase(Locale.US));
    }

    /**
     * Resolves the directory that should be added to {@code PATH} for the specified tool.
     */
    public File resolvePathDirectory(String toolId, File toolInstallDir) {
        if (toolInstallDir == null) {
            return null;
        }
        if (isRootLauncherTool(toolId)) {
            return toolInstallDir;
        }

        // For all other tools, check if a "bin" directory exists containing the main binaries
        File binDir = new File(toolInstallDir, "bin");
        if (binDir.exists() && binDir.isDirectory() && hasAnyFile(binDir)) {
            return binDir;
        }

        // Check if a nested "jdk/bin" exists (for backward compatibility)
        File jdkBinDir = new File(new File(toolInstallDir, "jdk"), "bin");
        if (jdkBinDir.exists() && jdkBinDir.isDirectory() && hasAnyFile(jdkBinDir)) {
            return jdkBinDir;
        }

        // Otherwise, the main binary (e.g., aapt2) lives directly in the tool's root directory
        return toolInstallDir;
    }

    /**
     * Resolves any shared library directories ({@code lib}, {@code lib/server}) inside a tool's
     * installation directory that should be added to {@code LD_LIBRARY_PATH}.
     */
    public List<File> resolveLibraryDirectories(String toolId, File toolInstallDir) {
        if (toolInstallDir == null || !toolInstallDir.exists()) {
            return Collections.emptyList();
        }
        // Root-launcher tools (git, curl) manage their own LD_LIBRARY_PATH inside their wrapper script
        if (isRootLauncherTool(toolId)) {
            return Collections.emptyList();
        }

        List<File> libDirs = new ArrayList<>(2);
        File libDir = new File(toolInstallDir, "lib");
        if (libDir.exists() && libDir.isDirectory()) {
            libDirs.add(libDir);
            File serverLibDir = new File(libDir, "server");
            if (serverLibDir.exists() && serverLibDir.isDirectory()) {
                libDirs.add(serverLibDir);
            }
        }
        return libDirs;
    }

    private static boolean hasAnyFile(File dir) {
        File[] children = dir.listFiles();
        return children != null && children.length > 0;
    }
}
