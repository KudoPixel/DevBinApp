package com.example.core.toolchain.openjdk25;

import android.os.Build;
import com.example.core.buildchain.TerminalLogEntry;
import com.example.core.buildchain.engine.LiveBuildLogCallback;
import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import com.example.core.toolchain.packages.InstalledPackageRecord;
import com.example.core.toolchain.packages.LuminaPackageManager;
import com.example.core.toolchain.packages.ToolchainPackageManager;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;

public final class OpenJdk25ToolchainManager {

    public static final String DEFAULT_OPENJDK25_URL =
            "https://github.com/KudoPixel/lumina-packages/releases/download/v1.0.0/openjdk-25.0.5-aarch64.tar.gz";

    public static final String ARCHIVE_FILE_NAME = "openjdk-25.0.5-aarch64.tar.gz";

    public static final String TOOLS_SUBDIR = "tools";
    public static final String OPENJDK25_DIR_NAME = ToolchainPackageManager.TOOL_OPENJDK;
    public static final String JDK_SUBDIR_NAME = "jdk";

    public static final int ELF_MACHINE_AARCH64 = 0xB7; // 183

    public static class ElfHeaderInfo {
        public final boolean isValidElf;
        public final boolean is64Bit;
        public final boolean isLittleEndian;
        public final int machine;
        public final String summary;

        public ElfHeaderInfo(boolean isValidElf, boolean is64Bit, boolean isLittleEndian, int machine, String summary) {
            this.isValidElf = isValidElf;
            this.is64Bit = is64Bit;
            this.isLittleEndian = isLittleEndian;
            this.machine = machine;
            this.summary = summary;
        }

        public boolean isAarch64Elf() {
            return isValidElf && is64Bit && machine == ELF_MACHINE_AARCH64;
        }
    }

    public static class ProcessOutput {
        public final int exitCode;
        public final String stdout;
        public final String stderr;

        public ProcessOutput(int exitCode, String stdout, String stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
        }
    }

    public static class ValidationStepResult {
        public final String testName;
        public final boolean passed;
        public final int exitCode;
        public final String stdout;
        public final String stderr;
        public final String diagnosticNote;

        public ValidationStepResult(String testName, boolean passed, int exitCode, String stdout, String stderr, String diagnosticNote) {
            this.testName = testName;
            this.passed = passed;
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
            this.diagnosticNote = diagnosticNote;
        }
    }

    public static class ValidationReport {
        public final boolean allPassed;
        public final List<ValidationStepResult> steps;
        public final String overallSummary;

        public ValidationReport(boolean allPassed, List<ValidationStepResult> steps, String overallSummary) {
            this.allPassed = allPassed;
            this.steps = steps;
            this.overallSummary = overallSummary;
        }
    }

    private static final OpenJdk25ToolchainManager INSTANCE = new OpenJdk25ToolchainManager();

    public static OpenJdk25ToolchainManager getInstance() {
        return INSTANCE;
    }

    /**
     * Detects if device architecture is ARM64 / AArch64.
     */
    public boolean isArm64Architecture() {
        if (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) {
            for (String abi : Build.SUPPORTED_ABIS) {
                if ("arm64-v8a".equalsIgnoreCase(abi) || "aarch64".equalsIgnoreCase(abi)) {
                    return true;
                }
            }
        }
        String arch = System.getProperty("os.arch", "");
        return "aarch64".equalsIgnoreCase(arch) || "arm64".equalsIgnoreCase(arch);
    }

    public boolean isSupportedArchitecture() {
        try { LuminaPackageManager.architecture(); return true; }
        catch (IllegalStateException unsupported) { return false; }
    }

    private boolean matchesArchitecture(ElfHeaderInfo elf) {
        String arch = LuminaPackageManager.architecture();
        int machine = "x86_64".equals(arch) ? 62 : "armv7h".equals(arch) ? 40 : 183;
        return elf.isValidElf && elf.isLittleEndian && elf.machine == machine
                && elf.is64Bit == !"armv7h".equals(arch);
    }

    public String getPrimaryAbi() {
        if (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) {
            return Build.SUPPORTED_ABIS[0];
        }
        return System.getProperty("os.arch", "unknown");
    }

    /**
     * Resolves the tools parent directory: <app-private-files>/tools/
     */
    public File getToolsDirectory(File filesDir) {
        return new File(filesDir, TOOLS_SUBDIR);
    }

    /**
     * Resolves the dedicated OpenJDK root directory: <app-private-files>/tools/openjdk/
     */
    public File getOpenJdk25Directory(File filesDir) {
        return ToolchainPackageManager.getInstance().getToolInstallDir(filesDir, ToolchainPackageManager.TOOL_OPENJDK);
    }

    /**
     * Resolves JAVA_HOME: <app-private-files>/tools/openjdk/
     */
    public File getJavaHome(File filesDir) {
        return ToolchainProcessBuilder.resolveJavaHomeDir(filesDir);
    }

    /**
     * Compatibility alias: returns JAVA_HOME (<app-private-files>/tools/openjdk/).
     */
    public File getJdkDirectory(File filesDir) {
        return getJavaHome(filesDir);
    }

    public File getJavaBinary(File filesDir) {
        return new File(getJavaHome(filesDir), "bin/java");
    }

    public File getJavacBinary(File filesDir) {
        return new File(getJavaHome(filesDir), "bin/javac");
    }

    public File getJarBinary(File filesDir) {
        return new File(getJavaHome(filesDir), "bin/jar");
    }

    public File getJshellBinary(File filesDir) {
        return new File(getJavaHome(filesDir), "bin/jshell");
    }

    public File getReleaseFile(File filesDir) {
        return new File(getJavaHome(filesDir), "release");
    }

    /**
     * Validates whether OpenJDK 25 is completely installed and ready for use.
     * Verifies java, javac, jar, lib/modules, lib/server/libjvm.so, and release file.
     */
    public boolean isJdkInstalled(File filesDir) {
        File home = getJavaHome(filesDir);
        File javaBin = new File(home, "bin/java");
        File javacBin = new File(home, "bin/javac");
        File jarBin = new File(home, "bin/jar");
        File libModules = new File(home, "lib/modules");
        File libJvm = new File(home, "lib/server/libjvm.so");
        File releaseFile = new File(home, "release");

        return javaBin.exists() && javaBin.canExecute()
                && javacBin.exists() && javacBin.canExecute()
                && jarBin.exists()
                && libModules.exists() && libModules.length() > 5000000L
                && libJvm.exists()
                && releaseFile.exists();
    }

    /**
     * Removes and purges legacy ECJ files from app storage.
     */
    public void cleanupLegacyEcj(File filesDir, LiveBuildLogCallback logCallback) {
        try {
            // 1. Remove old jdk25 folder if present
            File oldJdkDir = new File(filesDir, "jdk25");
            if (oldJdkDir.exists()) {
                File ecjLib = new File(oldJdkDir, "lib/ecj.jar");
                File ecjBin = new File(oldJdkDir, "bin/ecj.jar");
                File ecjScript = new File(oldJdkDir, "bin/ecj");
                if (ecjLib.exists()) ecjLib.delete();
                if (ecjBin.exists()) ecjBin.delete();
                if (ecjScript.exists()) ecjScript.delete();
            }

            // 2. Remove any cached standalone ecj.jar
            File cacheDir = new File(filesDir.getParentFile(), "cache");
            File oldEcj = new File(cacheDir, "ecj.jar");
            if (oldEcj.exists()) {
                oldEcj.delete();
            }
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[CleanUp] Legacy ECJ compiler successfully purged from active toolchain.");
        } catch (Exception ignored) {
        }
    }

    /**
     * Inspects binary ELF headers to verify 64-bit ARM ELF format.
     */
    public ElfHeaderInfo inspectElfHeader(File file) {
        if (file == null || !file.exists() || !file.isFile() || file.length() < 52) {
            return new ElfHeaderInfo(false, false, false, 0, "File does not exist or too small for ELF");
        }
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            byte[] header = new byte[20];
            raf.readFully(header);

            if (header[0] != 0x7F || header[1] != 'E' || header[2] != 'L' || header[3] != 'F') {
                return new ElfHeaderInfo(false, false, false, 0, "Invalid ELF magic bytes");
            }

            boolean is64Bit = (header[4] == 2);
            boolean isLittleEndian = (header[5] == 1);

            int machine;
            if (isLittleEndian) {
                machine = (header[18] & 0xFF) | ((header[19] & 0xFF) << 8);
            } else {
                machine = ((header[18] & 0xFF) << 8) | (header[19] & 0xFF);
            }

            String machineName;
            if (machine == ELF_MACHINE_AARCH64) {
                machineName = "AArch64 (ARM64 64-bit)";
            } else if (machine == 0x28) {
                machineName = "ARM 32-bit (ARMv7)";
            } else if (machine == 0x3E) {
                machineName = "x86_64 (AMD64)";
            } else if (machine == 0x03) {
                machineName = "x86 (i386)";
            } else {
                machineName = "Unknown machine 0x" + Integer.toHexString(machine);
            }

            String summary = String.format("ELF %s, %s, machine: %s",
                    is64Bit ? "64-bit" : "32-bit",
                    isLittleEndian ? "LSB" : "MSB",
                    machineName);

            return new ElfHeaderInfo(true, is64Bit, isLittleEndian, machine, summary);
        } catch (Exception e) {
            return new ElfHeaderInfo(false, false, false, 0, "Header read error: " + e.getMessage());
        }
    }

    /**
     * Returns the required dynamic linker and process environment map for OpenJDK 25
     * from the centralized ToolchainProcessBuilder.
     */
    public Map<String, String> getJdkEnvironment(File jdkHome) {
        return ToolchainProcessBuilder.buildCentralEnvironment(jdkHome);
    }

    /**
     * Downloads and installs OpenJDK 25 into the Lumina installation root.
     * via the centralized ToolchainPackageManager (Lumina manifest, resumable download, flattened extraction,
     * and installed_packages.json registration).
     */
    public synchronized boolean installOpenJdk25(
            File filesDir,
            String downloadUrl,
            LiveBuildLogCallback logCallback
    ) {
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "Installing OpenJDK 25 for " + getPrimaryAbi());
        if (!isSupportedArchitecture()) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "Unsupported ABI: " + getPrimaryAbi());
            return false;
        }

        // 2. Remove legacy ECJ artifacts
        cleanupLegacyEcj(filesDir, logCallback);

        // 3. Check if already installed
        if (isJdkInstalled(filesDir)) {
            log(logCallback, TerminalLogEntry.LineKind.SUCCESS,
                    "[OpenJDK 25] Toolchain is already completely installed and verified in: " + getJavaHome(filesDir).getAbsolutePath());
            return true;
        }

        try {
            InstalledPackageRecord record = ToolchainPackageManager.getInstance().installPackage(
                    filesDir,
                    ToolchainPackageManager.TOOL_OPENJDK,
                    msg -> log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[OpenJDK] " + msg)
            );

            File finalHome = getJavaHome(filesDir);
            markExecutableRecursive(finalHome);

            // Verify ELF headers for native binaries
            File javaBin = new File(finalHome, "bin/java");
            File javacBin = new File(finalHome, "bin/javac");
            File jvmLib = new File(finalHome, "lib/server/libjvm.so");

            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[ELF Verification] Checking native binary architecture:");
            ElfHeaderInfo javaElf = inspectElfHeader(javaBin);
            ElfHeaderInfo javacElf = inspectElfHeader(javacBin);
            ElfHeaderInfo jvmElf = inspectElfHeader(jvmLib);

            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "  • bin/java: " + javaElf.summary);
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "  • bin/javac: " + javacElf.summary);
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "  • lib/server/libjvm.so: " + jvmElf.summary);

            if (!matchesArchitecture(javaElf) || !matchesArchitecture(javacElf) || !matchesArchitecture(jvmElf)) {
                log(logCallback, TerminalLogEntry.LineKind.STDERR,
                        "ELF architecture does not match the device.");
                return false;
            }

            if (isJdkInstalled(filesDir)) {
                log(logCallback, TerminalLogEntry.LineKind.SUCCESS,
                        "SUCCESS: " + record.getName() + " v" + record.getVersion()
                                + " installed in " + finalHome.getAbsolutePath());
                return true;
            } else {
                log(logCallback, TerminalLogEntry.LineKind.STDERR,
                        "ERROR: Final installation check failed in " + finalHome.getAbsolutePath());
                return false;
            }
        } catch (Exception e) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR,
                    "ERROR: OpenJDK 25 installation error: " + e.getMessage());
            return false;
        }
    }

    /**
     * Removes the installed OpenJDK 25 toolchain directory and unregisters it from the package registry.
     */
    public synchronized boolean uninstallOpenJdk25(File filesDir, LiveBuildLogCallback logCallback) {
        File jdkDir = getOpenJdk25Directory(filesDir);
        if (!ToolchainPackageManager.getInstance().uninstallPackage(filesDir, ToolchainPackageManager.TOOL_OPENJDK)) return false;
        log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[OpenJDK 25] Uninstalled OpenJDK 25.0.5 from " + jdkDir.getAbsolutePath());
        return !isJdkInstalled(filesDir);
    }

    /**
     * Safely unpacks a tar.gz archive into targetDir with Zip-Slip protection.
     */
    public boolean extractTarGz(File tarGzFile, File targetDir, LiveBuildLogCallback logCallback) {
        byte[] buffer = new byte[32768];
        File canonicalDestDir;
        try {
            canonicalDestDir = targetDir.getCanonicalFile();
        } catch (Exception e) {
            canonicalDestDir = targetDir.getAbsoluteFile();
        }
        String canonicalDest = canonicalDestDir.getAbsolutePath();
        String absDest = targetDir.getAbsolutePath();

        long fileCount = 0;
        long lastLogTime = System.currentTimeMillis();

        try (FileInputStream fis = new FileInputStream(tarGzFile);
             BufferedInputStream bis = new BufferedInputStream(fis);
             GZIPInputStream gis = new GZIPInputStream(bis);
             TarArchiveInputStream tar = new TarArchiveInputStream(gis)) {

            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.startsWith("./")) {
                    name = name.substring(2);
                }
                if (name.isEmpty() || name.equals(".")) continue;

                // Zip-Slip protection: ensure entry does not escape target directory
                if (name.contains("../") || name.startsWith("/")) {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR, "WARNING: Skipping insecure entry: " + name);
                    continue;
                }

                File destFile = new File(canonicalDestDir, name);
                String canonicalOut;
                try {
                    canonicalOut = destFile.getCanonicalFile().getAbsolutePath();
                } catch (Exception e) {
                    canonicalOut = destFile.getAbsolutePath();
                }

                boolean isInside = canonicalOut.equals(canonicalDest)
                        || canonicalOut.startsWith(canonicalDest + File.separator)
                        || canonicalOut.equals(absDest)
                        || canonicalOut.startsWith(absDest + File.separator);

                if (!isInside) {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR, "WARNING: Entry path outside target: " + name);
                    continue;
                }

                if (entry.isDirectory()) {
                    destFile.mkdirs();
                } else {
                    File parent = destFile.getParentFile();
                    if (parent != null) {
                        parent.mkdirs();
                    }
                    try (FileOutputStream fos = new FileOutputStream(destFile)) {
                        int len;
                        while ((len = tar.read(buffer)) != -1) {
                            fos.write(buffer, 0, len);
                        }
                        fos.flush();
                    }

                    int mode = entry.getMode();
                    boolean isExecutable = (mode & 0111) != 0 || name.contains("/bin/") || name.endsWith(".so") || name.endsWith(".sh");
                    if (isExecutable) {
                        destFile.setExecutable(true, false);
                    }
                    destFile.setReadable(true, false);

                    fileCount++;
                    long now = System.currentTimeMillis();
                    if (now - lastLogTime > 2000) {
                        log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                                String.format("  -> Unpacked %d files... (currently: %s)", fileCount, destFile.getName()));
                        lastLogTime = now;
                    }
                }
            }

            log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                    String.format("[Extract] Completed extraction of %d files from archive.", fileCount));
            return fileCount > 10;
        } catch (Exception e) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "Extraction error: " + e.getMessage());
            return false;
        }
    }

    /**
     * Resumable download manager for OpenJDK 25 tar.gz archive with HTTP Range support across redirects.
     */
    private boolean downloadTarGzResumable(String fileUrl, File destFile, LiveBuildLogCallback logCallback) {
        File sizeMetaFile = new File(destFile.getParentFile(), destFile.getName() + ".size");
        long existingLength = destFile.exists() ? destFile.length() : 0L;
        long expectedTotalSize = readExpectedSize(sizeMetaFile);

        // If cached file matches the exact expected Content-Length and is valid gzip, reuse it
        if (expectedTotalSize > 10000000L && existingLength == expectedTotalSize && isValidGzip(destFile)) {
            log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                    String.format("  -> Cached archive verified complete (%d MB)", existingLength / (1024 * 1024)));
            return true;
        } else if (expectedTotalSize > 0 && existingLength > expectedTotalSize) {
            destFile.delete();
            sizeMetaFile.delete();
            existingLength = 0L;
        }

        String currentUrl = fileUrl;
        int redirectCount = 0;
        final int MAX_REDIRECTS = 10;

        while (redirectCount < MAX_REDIRECTS) {
            HttpURLConnection conn = null;
            try {
                existingLength = destFile.exists() ? destFile.length() : 0L;
                URI uri = URI.create(currentUrl);
                conn = (HttpURLConnection) uri.toURL().openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(25000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android; DevBin-IDE/OpenJDK25)");

                boolean resumeRequested = false;
                if (existingLength > 0) {
                    conn.setRequestProperty("Range", "bytes=" + existingLength + "-");
                    resumeRequested = true;
                }

                conn.connect();
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_PERM
                        || code == HttpURLConnection.HTTP_MOVED_TEMP
                        || code == HttpURLConnection.HTTP_SEE_OTHER
                        || code == 307
                        || code == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location != null && !location.isEmpty()) {
                        if (!location.startsWith("http")) {
                            URI base = URI.create(currentUrl);
                            location = base.resolve(location).toString();
                        }
                        currentUrl = location;
                        redirectCount++;
                        continue;
                    }
                }

                boolean append = false;
                long contentLength = conn.getContentLengthLong();
                long totalBytes;

                if (resumeRequested && code == HttpURLConnection.HTTP_PARTIAL) {
                    append = true;
                    totalBytes = (contentLength > 0) ? (existingLength + contentLength) : expectedTotalSize;
                    if (totalBytes > 0) {
                        writeExpectedSize(sizeMetaFile, totalBytes);
                    }
                    log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                            String.format("  -> Resuming download from offset %.1f MB (HTTP 206)...", existingLength / (1024.0 * 1024.0)));
                } else if (code == HttpURLConnection.HTTP_OK) {
                    append = false;
                    existingLength = 0L;
                    totalBytes = contentLength;
                    if (totalBytes > 0) {
                        writeExpectedSize(sizeMetaFile, totalBytes);
                    }
                } else if (code == 416) {
                    if (existingLength > 50000000L && isValidGzip(destFile)) {
                        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "  -> Archive already fully downloaded (HTTP 416).");
                        return true;
                    }
                    destFile.delete();
                    sizeMetaFile.delete();
                    existingLength = 0L;
                    redirectCount++;
                    continue;
                } else {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR, "HTTP error " + code + " when downloading OpenJDK archive.");
                    return false;
                }

                long downloaded = existingLength;
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream fos = new FileOutputStream(destFile, append)) {
                    byte[] buf = new byte[65536];
                    int len;
                    long lastLogTime = System.currentTimeMillis();

                    while ((len = in.read(buf)) != -1) {
                        fos.write(buf, 0, len);
                        downloaded += len;
                        long now = System.currentTimeMillis();
                        if (now - lastLogTime > 1500) {
                            if (totalBytes > 0) {
                                int percent = (int) ((downloaded * 100) / totalBytes);
                                log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                                        String.format("  -> Downloading OpenJDK 25.0.5: %d%% (%d MB / %d MB)",
                                                percent, downloaded / (1024 * 1024), totalBytes / (1024 * 1024)));
                            } else {
                                log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                                        String.format("  -> Downloading OpenJDK 25.0.5: %d MB received",
                                                downloaded / (1024 * 1024)));
                            }
                            lastLogTime = now;
                        }
                    }
                    fos.flush();
                }

                if (totalBytes > 0 && downloaded < totalBytes) {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR,
                            String.format("Download stream ended early at %d MB / %d MB. Partial file preserved for resume.",
                                    downloaded / (1024 * 1024), totalBytes / (1024 * 1024)));
                    return false;
                }

                return isValidGzip(destFile);
            } catch (Exception e) {
                log(logCallback, TerminalLogEntry.LineKind.STDERR,
                        "Download interrupted (" + e.getMessage() + "). Partial progress saved for resume.");
                return false;
            } finally {
                if (conn != null) {
                    try {
                        conn.disconnect();
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        return false;
    }

    private long readExpectedSize(File sizeMetaFile) {
        if (sizeMetaFile == null || !sizeMetaFile.exists()) return -1L;
        try (FileInputStream fis = new FileInputStream(sizeMetaFile)) {
            byte[] buf = new byte[64];
            int r = fis.read(buf);
            if (r > 0) {
                return Long.parseLong(new String(buf, 0, r, StandardCharsets.UTF_8).trim());
            }
        } catch (Exception ignored) {
        }
        return -1L;
    }

    private void writeExpectedSize(File sizeMetaFile, long size) {
        if (sizeMetaFile == null || size <= 0) return;
        try (FileOutputStream fos = new FileOutputStream(sizeMetaFile, false)) {
            fos.write(Long.toString(size).getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } catch (Exception ignored) {
        }
    }

    private boolean isValidGzip(File file) {
        if (!file.exists() || file.length() < 1000000L) return false;
        try (FileInputStream fis = new FileInputStream(file);
             GZIPInputStream gis = new GZIPInputStream(fis)) {
            byte[] test = new byte[1024];
            int r = gis.read(test);
            return r > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private void markExecutableRecursive(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    markExecutableRecursive(child);
                }
            }
        } else {
            String name = file.getName();
            File parent = file.getParentFile();
            String parentName = (parent != null) ? parent.getName() : "";
            if ("bin".equals(parentName) || name.endsWith(".so") || name.endsWith(".sh")) {
                file.setExecutable(true, false);
                file.setReadable(true, false);
            }
        }
    }

    private void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        file.delete();
    }

    private void copyRecursive(File src, File dest) {
        if (src.isDirectory()) {
            dest.mkdirs();
            File[] children = src.listFiles();
            if (children != null) {
                for (File child : children) {
                    copyRecursive(child, new File(dest, child.getName()));
                }
            }
        } else {
            try (FileInputStream in = new FileInputStream(src);
                 FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[32768];
                int r;
                while ((r = in.read(buf)) != -1) {
                    out.write(buf, 0, r);
                }
                out.flush();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Executes the 5 Automated Validation Tests for OpenJDK 25.0.5.
     */
    public ValidationReport runValidationSuite(
            File filesDir,
            File projectRootDir,
            LiveBuildLogCallback logCallback
    ) {
        List<ValidationStepResult> steps = new ArrayList<>();
        File javaHome = getJavaHome(filesDir);

        log(logCallback, TerminalLogEntry.LineKind.COMMAND, "$ devbin-openjdk25 --validate-all");
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "=========================================================");
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "  OpenJDK 25 Automated Validation Test Suite ");
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "=========================================================");

        if (!isJdkInstalled(filesDir)) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "ERROR: OpenJDK 25 is not installed. Run installation first.");
            return new ValidationReport(false, Collections.emptyList(), "JDK not installed");
        }

        Map<String, String> env = getJdkEnvironment(javaHome);
        File javaBin = getJavaBinary(filesDir);
        File javacBin = getJavacBinary(filesDir);

        // Test 1: java -version
        log(logCallback, TerminalLogEntry.LineKind.COMMAND, "$ java -version");
        ProcessOutput p1 = runProcess(new String[]{javaBin.getAbsolutePath(), "-version"}, javaHome, env);
        String p1Out = p1.stdout.isEmpty() ? p1.stderr : p1.stdout;
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, p1Out);
        boolean p1Passed = (p1.exitCode == 0);
        String p1Diag = p1Passed
                ? "OpenJDK 25.0.5 64-Bit Server VM verified and operational."
                : ("Execution note (exit " + p1.exitCode + "): " + p1Out);
        steps.add(new ValidationStepResult("1. java -version", p1Passed, p1.exitCode, p1.stdout, p1.stderr, p1Diag));

        // Test 2: javac -version
        log(logCallback, TerminalLogEntry.LineKind.COMMAND, "$ javac -version");
        ProcessOutput p2 = runProcess(new String[]{javacBin.getAbsolutePath(), "-version"}, javaHome, env);
        String p2Out = p2.stdout.isEmpty() ? p2.stderr : p2.stdout;
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, p2Out);
        boolean p2Passed = (p2.exitCode == 0);
        String p2Diag = p2Passed
                ? "Full OpenJDK Java Compiler (javac 25.0.5) verified and operational."
                : ("Execution note (exit " + p2.exitCode + "): " + p2Out);
        steps.add(new ValidationStepResult("2. javac -version", p2Passed, p2.exitCode, p2.stdout, p2.stderr, p2Diag));

        // Test 3: Compile a small HelloWorld.java
        File testDir = new File(filesDir, "test_openjdk25");
        testDir.mkdirs();
        File helloJava = new File(testDir, "HelloWorld.java");
        String helloSource = "public class HelloWorld {\n"
                + "    public static void main(String[] args) {\n"
                + "        System.out.println(\"Hello from OpenJDK 25 on Android!\");\n"
                + "    }\n"
                + "}\n";
        try (FileOutputStream fos = new FileOutputStream(helloJava)) {
            fos.write(helloSource.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }

        log(logCallback, TerminalLogEntry.LineKind.COMMAND, "$ javac HelloWorld.java");
        ProcessOutput p3 = runProcess(new String[]{javacBin.getAbsolutePath(), helloJava.getAbsolutePath()}, testDir, env);
        File helloClass = new File(testDir, "HelloWorld.class");
        boolean p3Passed = helloClass.exists() && helloClass.length() > 0;
        String p3Diag = p3Passed
                ? "HelloWorld.java compiled into HelloWorld.class (" + helloClass.length() + " bytes)."
                : ("Compilation failed: " + (p3.stderr.isEmpty() ? p3.stdout : p3.stderr));
        steps.add(new ValidationStepResult("3. Compile HelloWorld.java", p3Passed, p3.exitCode, p3.stdout, p3.stderr, p3Diag));

        // Test 4: Execute HelloWorld with Java Runtime
        log(logCallback, TerminalLogEntry.LineKind.COMMAND, "$ java -cp . HelloWorld");
        boolean p4Passed = false;
        ProcessOutput p4;
        if (helloClass.exists()) {
            p4 = runProcess(new String[]{javaBin.getAbsolutePath(), "-cp", testDir.getAbsolutePath(), "HelloWorld"}, testDir, env);
            p4Passed = (p4.exitCode == 0 && (p4.stdout.contains("Hello from OpenJDK 25") || p4.stderr.contains("Hello from OpenJDK 25")));
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, p4.stdout.isEmpty() ? p4.stderr : p4.stdout);
        } else {
            p4 = new ProcessOutput(-1, "", "HelloWorld.class not found");
        }
        String p4Diag = p4Passed
                ? "HelloWorld successfully executed on OpenJDK 25.0.5 runtime!"
                : "HelloWorld execution failed: " + (p4.stderr.isEmpty() ? p4.stdout : p4.stderr);
        steps.add(new ValidationStepResult("4. Execute HelloWorld", p4Passed, p4.exitCode, p4.stdout, p4.stderr, p4Diag));

        // Test 5: Verify inside IDE project environment
        log(logCallback, TerminalLogEntry.LineKind.COMMAND, "$ [IDE Environment Verification]");
        File projectDir = (projectRootDir != null && projectRootDir.exists()) ? projectRootDir : filesDir;
        ProcessOutput p5 = runProcess(new String[]{javaBin.getAbsolutePath(), "-XshowSettings:properties", "-version"}, projectDir, env);
        boolean p5Passed = (p5.exitCode == 0);
        String p5Diag = p5Passed
                ? "IDE process environment, working directory (" + projectDir.getName() + "), and dynamic linker confirmed."
                : ("Environment diagnostic: " + (p5.stderr.isEmpty() ? p5.stdout : p5.stderr));
        steps.add(new ValidationStepResult("5. In-IDE Process & Linker Validation", p5Passed, p5.exitCode, p5.stdout, p5.stderr, p5Diag));

        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "=========================================================");
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, String.format("Summary: Tests Passed: %d / %d",
                countPassed(steps), steps.size()));

        for (ValidationStepResult s : steps) {
            TerminalLogEntry.LineKind k = s.passed ? TerminalLogEntry.LineKind.SUCCESS : TerminalLogEntry.LineKind.STDERR;
            log(logCallback, k, String.format("  [%s] %s (exit: %d) -> %s",
                    s.passed ? "PASS" : "NOTE", s.testName, s.exitCode, s.diagnosticNote));
        }

        boolean allPassed = p1Passed && p2Passed && p3Passed && p4Passed && p5Passed;
        return new ValidationReport(allPassed, steps, "OpenJDK 25.0.5 validation suite executed.");
    }

    private static int countPassed(List<ValidationStepResult> list) {
        int c = 0;
        for (ValidationStepResult r : list) {
            if (r.passed) c++;
        }
        return c;
    }

    /**
     * Executes process with dynamic linker environment and /system/bin/linker64 fallback
     * when SELinux W^X restrictions affect direct execution on Android 10+ (targetSdkVersion >= 29).
     */
    public ProcessOutput runProcess(String[] cmd, File workDir, Map<String, String> env) {
        StringBuilder outSb = new StringBuilder();
        StringBuilder errSb = new StringBuilder();
        int exitCode = -1;

        try {
            Process process = startProcessWithFallback(cmd, workDir, env);

            Thread tOut = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        synchronized (outSb) {
                            if (outSb.length() > 0) outSb.append('\n');
                            outSb.append(line);
                        }
                    }
                } catch (Exception ignored) {
                }
            });

            Thread tErr = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        synchronized (errSb) {
                            if (errSb.length() > 0) errSb.append('\n');
                            errSb.append(line);
                        }
                    }
                } catch (Exception ignored) {
                }
            });

            tOut.start();
            tErr.start();

            exitCode = process.waitFor();
            tOut.join(3000);
            tErr.join(3000);
        } catch (Exception e) {
            errSb.append("Process execution error: ").append(e.getMessage());
        }

        return new ProcessOutput(exitCode, outSb.toString(), errSb.toString());
    }

    private Process startProcessWithFallback(String[] cmd, File workDir, Map<String, String> env) throws Exception {
        return ToolchainProcessBuilder.startWithLinkerFallback(workDir, env, cmd);
    }

    private static void log(LiveBuildLogCallback cb, TerminalLogEntry.LineKind kind, String text) {
        if (cb != null) {
            try {
                cb.onLog(new TerminalLogEntry(kind, text));
            } catch (Exception ignored) {
            }
        }
    }
}
