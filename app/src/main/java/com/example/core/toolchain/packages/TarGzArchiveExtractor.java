package com.example.core.toolchain.packages;

import android.system.Os;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Inspects and extracts `.tar.gz` tool archives directly into {@code <files_dir>/tools/<id>/}.
 * Automatically detects whether the archive wraps all its main contents inside a single top-level
 * directory (or a single payload directory such as {@code jdk/}) and strips that wrapper so that
 * {@code tools/<id>/} always contains the main contents directly without extra nested folders.
 */
public final class TarGzArchiveExtractor {

    public interface ExtractionProgressListener {
        void onExtractionProgress(String message);
    }

    /**
     * Standard unix/tool root entry names that belong directly inside {@code tools/<id>/}
     * rather than being treated as an outer wrapper folder.
     */
    private static final Set<String> STANDARD_CONTENT_ROOT_NAMES = new HashSet<>(Arrays.asList(
            "bin", "lib", "lib64", "libexec", "share", "etc", "include", "conf",
            "jmods", "legal", "man", "home", "tmp", "usr", "var", "config",
            "git", "curl", "zsh", "launch-zsh", "aapt2", "java", "javac", "release", "NOTICE"
    ));

    /**
     * Result of scanning a `.tar.gz` archive before extraction.
     */
    public static final class ArchiveInspectionResult {
        private final boolean hasSingleTopWrapper;
        private final String wrapperDirectoryName;
        private final int totalEntryCount;

        public ArchiveInspectionResult(boolean hasSingleTopWrapper, String wrapperDirectoryName, int totalEntryCount) {
            this.hasSingleTopWrapper = hasSingleTopWrapper;
            this.wrapperDirectoryName = wrapperDirectoryName;
            this.totalEntryCount = totalEntryCount;
        }

        public boolean hasSingleTopWrapper() {
            return hasSingleTopWrapper;
        }

        public String getWrapperDirectoryName() {
            return wrapperDirectoryName;
        }

        public int getTotalEntryCount() {
            return totalEntryCount;
        }
    }

    /**
     * Inspects the `.tar.gz` archive to determine whether all main contents are nested inside
     * a single top-level wrapper folder.
     */
    public ArchiveInspectionResult inspectArchive(File tarGzFile) throws IOException {
        if (tarGzFile == null || !tarGzFile.exists() || tarGzFile.length() < 10L) {
            throw new IOException("Archive file does not exist or is empty: " + tarGzFile);
        }

        Set<String> topLevelSegments = new HashSet<>();
        Set<String> topLevelDirectories = new HashSet<>();
        int entryCount = 0;

        try (FileInputStream fis = new FileInputStream(tarGzFile);
             BufferedInputStream bis = new BufferedInputStream(fis, 32768);
             GZIPInputStream gis = new GZIPInputStream(bis);
             TarArchiveInputStream tar = new TarArchiveInputStream(gis)) {

            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                String cleanPath = sanitizeRelativePath(entry.getName());
                if (cleanPath.isEmpty()) {
                    continue;
                }
                entryCount++;

                int slashIdx = cleanPath.indexOf('/');
                if (slashIdx > 0) {
                    String firstSegment = cleanPath.substring(0, slashIdx);
                    topLevelSegments.add(firstSegment);
                    topLevelDirectories.add(firstSegment);
                } else {
                    topLevelSegments.add(cleanPath);
                    if (entry.isDirectory()) {
                        topLevelDirectories.add(cleanPath);
                    }
                }
            }
        }

        if (entryCount == 0) {
            throw new IOException("Archive contains no valid entries: " + tarGzFile.getName());
        }

        // Case 1: Every single entry in the archive is inside one top-level directory (e.g., "curl-android-arm64/...")
        if (topLevelSegments.size() == 1 && topLevelDirectories.size() == 1) {
            String singleTop = topLevelDirectories.iterator().next();
            if (!STANDARD_CONTENT_ROOT_NAMES.contains(singleTop)) {
                return new ArchiveInspectionResult(true, singleTop, entryCount);
            }
        }

        // Case 2: All directory trees are inside one non-standard wrapper directory (e.g., "jdk/...")
        // accompanied only by root documentation file(s) like "README-ANDROID.txt"
        if (topLevelDirectories.size() == 1) {
            String singleDir = topLevelDirectories.iterator().next();
            if (!STANDARD_CONTENT_ROOT_NAMES.contains(singleDir)) {
                boolean onlyDocsAtRoot = true;
                for (String seg : topLevelSegments) {
                    if (seg.equals(singleDir)) continue;
                    String lower = seg.toLowerCase(Locale.US);
                    if (!lower.startsWith("readme") && !lower.startsWith("license") && !lower.endsWith(".txt") && !lower.endsWith(".md")) {
                        onlyDocsAtRoot = false;
                        break;
                    }
                }
                if (onlyDocsAtRoot) {
                    return new ArchiveInspectionResult(true, singleDir, entryCount);
                }
            }
        }

        return new ArchiveInspectionResult(false, null, entryCount);
    }

    /**
     * Extracts the `.tar.gz` archive into {@code targetDir}, automatically flattening any single
     * top-level wrapper folder so that {@code targetDir} directly receives the main contents.
     * Preserves symbolic links, hard links, and executable permissions.
     */
    public void extractFlattened(
            File tarGzFile,
            File targetDir,
            ExtractionProgressListener listener
    ) throws IOException {
        ArchiveInspectionResult inspection = inspectArchive(tarGzFile);
        boolean stripWrapper = inspection.hasSingleTopWrapper();
        String wrapperPrefix = stripWrapper ? (inspection.getWrapperDirectoryName() + "/") : null;

        if (listener != null) {
            if (stripWrapper) {
                listener.onExtractionProgress(
                        "Detected wrapper folder '" + inspection.getWrapperDirectoryName()
                                + "/' in archive; flattening main contents into " + targetDir.getName() + "/");
            } else {
                listener.onExtractionProgress(
                        "Archive contents are at root; extracting directly into " + targetDir.getName() + "/");
            }
        }

        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw new IOException("Failed to create target extraction directory: " + targetDir.getAbsolutePath());
        }

        String canonicalTargetRoot = targetDir.getCanonicalPath();
        byte[] buffer = new byte[32768];
        int extractedCount = 0;
        long lastProgressTime = System.currentTimeMillis();

        try (FileInputStream fis = new FileInputStream(tarGzFile);
             BufferedInputStream bis = new BufferedInputStream(fis, 32768);
             GZIPInputStream gis = new GZIPInputStream(bis);
             TarArchiveInputStream tar = new TarArchiveInputStream(gis)) {

            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                String relativePath = resolveTargetRelativePath(entry.getName(), stripWrapper, wrapperPrefix);
                if (relativePath.isEmpty()) {
                    continue;
                }

                File outFile = new File(targetDir, relativePath);
                String canonicalOut = outFile.getCanonicalPath();
                if (!canonicalOut.equals(canonicalTargetRoot)
                        && !canonicalOut.startsWith(canonicalTargetRoot + File.separator)) {
                    throw new IOException("Blocked unsafe archive entry escaping target directory: " + entry.getName());
                }

                if (entry.isDirectory()) {
                    outFile.mkdirs();
                } else if (entry.isSymbolicLink()) {
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    deleteFileOrSymlink(outFile);
                    String linkTarget = entry.getLinkName();
                    try {
                        Os.symlink(linkTarget, outFile.getAbsolutePath());
                    } catch (Exception e) {
                        // Fallback if symlink creation fails on restricted filesystems
                        File resolvedSource = new File(parent, linkTarget);
                        if (resolvedSource.exists() && resolvedSource.isFile()) {
                            copyFile(resolvedSource, outFile);
                        }
                    }
                } else if (entry.isLink()) {
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    String hardLinkRel = resolveTargetRelativePath(entry.getLinkName(), stripWrapper, wrapperPrefix);
                    File hardLinkSource = new File(targetDir, hardLinkRel);
                    deleteFileOrSymlink(outFile);
                    try {
                        Os.link(hardLinkSource.getAbsolutePath(), outFile.getAbsolutePath());
                    } catch (Exception e) {
                        if (hardLinkSource.exists() && hardLinkSource.isFile()) {
                            copyFile(hardLinkSource, outFile);
                            if (hardLinkSource.canExecute()) {
                                outFile.setExecutable(true, false);
                            }
                        }
                    }
                } else {
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    deleteFileOrSymlink(outFile);
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        int read;
                        while ((read = tar.read(buffer)) != -1) {
                            fos.write(buffer, 0, read);
                        }
                        fos.flush();
                    }

                    applyPermissions(outFile, relativePath, entry.getMode());
                }

                extractedCount++;
                long now = System.currentTimeMillis();
                if (listener != null && (now - lastProgressTime >= 1500)) {
                    lastProgressTime = now;
                    listener.onExtractionProgress(
                            String.format("Extracted %d/%d items (%s)",
                                    extractedCount, inspection.getTotalEntryCount(), relativePath));
                }
            }
        }

        // Post-extraction check: if targetDir still ended up with a single non-standard child directory
        // containing the actual payload, flatten that child directory up into targetDir.
        flattenSingleChildDirectoryIfNeeded(targetDir);

        // Ensure all binaries and libraries inside targetDir have executable permissions
        ensureExecutablePermissionsRecursively(targetDir);
    }

    private static String sanitizeRelativePath(String rawName) {
        if (rawName == null) return "";
        String path = rawName.replace('\\', '/').trim();
        while (path.startsWith("./")) {
            path = path.substring(2);
        }
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (path.isEmpty() || path.equals(".")) {
            return "";
        }
        return path;
    }

    private static String resolveTargetRelativePath(String rawName, boolean stripWrapper, String wrapperPrefix) {
        String clean = sanitizeRelativePath(rawName);
        if (clean.isEmpty()) {
            return "";
        }
        if (stripWrapper && wrapperPrefix != null) {
            if (clean.equals(wrapperPrefix.substring(0, wrapperPrefix.length() - 1))) {
                return "";
            }
            if (clean.startsWith(wrapperPrefix)) {
                return clean.substring(wrapperPrefix.length());
            }
        }
        return clean;
    }

    private static void flattenSingleChildDirectoryIfNeeded(File targetDir) {
        File[] children = targetDir.listFiles();
        if (children == null || children.length == 0) {
            return;
        }
        File singleSubdir = null;
        int subdirCount = 0;
        for (File child : children) {
            if (child.isDirectory() && !Files.isSymbolicLink(child.toPath())) {
                subdirCount++;
                singleSubdir = child;
            }
        }
        if (subdirCount == 1 && singleSubdir != null && !STANDARD_CONTENT_ROOT_NAMES.contains(singleSubdir.getName())) {
            File[] innerItems = singleSubdir.listFiles();
            if (innerItems != null && innerItems.length > 0) {
                for (File item : innerItems) {
                    File dest = new File(targetDir, item.getName());
                    if (!dest.exists()) {
                        item.renameTo(dest);
                    }
                }
                File[] remaining = singleSubdir.listFiles();
                if (remaining == null || remaining.length == 0) {
                    singleSubdir.delete();
                }
            }
        }
    }

    private static void applyPermissions(File file, String relativePath, int tarMode) {
        file.setReadable(true, false);
        if (tarMode != 0) {
            try {
                Os.chmod(file.getAbsolutePath(), tarMode & 0xFFF);
            } catch (Exception ignored) {
            }
        }
        boolean shouldExecute = (tarMode & 0111) != 0
                || !relativePath.contains("/")
                || relativePath.startsWith("bin/")
                || relativePath.contains("/bin/")
                || relativePath.startsWith("libexec/")
                || relativePath.contains("/libexec/")
                || relativePath.startsWith("lib/")
                || relativePath.contains("/lib/")
                || relativePath.endsWith(".so")
                || relativePath.contains(".so.")
                || relativePath.endsWith(".sh")
                || relativePath.endsWith("jspawnhelper");
        if (shouldExecute) {
            file.setExecutable(true, false);
        }
    }

    public void ensureExecutablePermissionsRecursively(File root) {
        if (root == null || !root.exists()) return;
        try {
            if (Files.isSymbolicLink(root.toPath())) {
                return;
            }
            root.setReadable(true, false);
            if (root.isDirectory()) {
                root.setExecutable(true, false);
                File[] children = root.listFiles();
                if (children != null) {
                    for (File child : children) {
                        ensureExecutablePermissionsRecursively(child);
                    }
                }
            } else if (root.isFile()) {
                String path = root.getAbsolutePath();
                String name = root.getName();
                File parent = root.getParentFile();
                boolean isRootChild = parent != null && parent.getParentFile() != null
                        && "tools".equals(parent.getParentFile().getName());
                if (isRootChild
                        || path.contains("/bin/")
                        || path.contains("/libexec/")
                        || path.contains("/lib/")
                        || name.endsWith(".so")
                        || name.contains(".so.")
                        || name.endsWith(".sh")
                        || name.equals("jspawnhelper")
                        || name.equals("launch-zsh")
                        || name.equals("git")
                        || name.equals("curl")
                        || name.equals("aapt2")
                        || name.equals("zsh")) {
                    root.setExecutable(true, false);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void deleteFileOrSymlink(File file) {
        try {
            Files.deleteIfExists(file.toPath());
        } catch (Exception e) {
            file.delete();
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int len;
            while ((len = in.read(buf)) != -1) {
                out.write(buf, 0, len);
            }
            out.flush();
        }
    }
}
