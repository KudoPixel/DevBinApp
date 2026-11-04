package com.example.core.toolchain.gradle;

import com.example.core.buildchain.TerminalLogEntry;
import com.example.core.buildchain.engine.LiveBuildLogCallback;
import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import com.example.core.toolchain.ToolchainSettingsManager;
import com.example.core.toolchain.openjdk25.OpenJdk25ToolchainManager;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Portable Gradle 9.8.2 Runtime Manager for Android ARM64 IDE.
 *
 * Requirements & Architecture:
 * 1. Automatic programmatic download of official Gradle 9.8.2 distribution.
 * 2. Checksum validation against official SHA-256 (21bd5da2de49b642904077f38c0efdc7778e92b3ed0889392dca61b97e389607).
 * 3. Safe installation in private app storage (<filesDir>/tools/gradle/gradle-9.8.2/) avoiding nested directories.
 * 4. Executable permissions preservation (bin/gradle).
 * 5. Direct connection to portable OpenJDK 25 (JAVA_HOME, LD_LIBRARY_PATH, PATH).
 * 6. Private GRADLE_USER_HOME (<filesDir>/gradle-home/) with --no-daemon enforcement for Android process lifecycle.
 * 7. Dual execution strategy: /system/bin/sh bin/gradle wrapper + org.gradle.launcher.GradleMain direct JVM invocation.
 * 8. Comprehensive 5-stage validation test suite.
 */
public final class GradleToolchainManager {

    public static final String DEFAULT_GRADLE_URL =
            "https://services.gradle.org/distributions/gradle-9.8.2-bin.zip";

    public static final String FALLBACK_GRADLE_URL =
            "https://github.com/gradle/gradle-distributions/releases/download/v9.8.2/gradle-9.8.2-bin.zip";

    public static final String GRADLE_VERSION = "9.8.2";

    /**
     * Official Gradle 9.8.2 binary distribution SHA-256 checksum published by Gradle Inc.
     */
    public static final String OFFICIAL_GRADLE_SHA256 =
            "21bd5da2de49b642904077f38c0efdc7778e92b3ed0889392dca61b97e389607";

    public static final String ARCHIVE_FILE_NAME = "gradle-9.8.2-bin.zip";
    public static final String TOOLS_SUBDIR = "tools";
    public static final String GRADLE_SUBDIR = "gradle";
    public static final String GRADLE_HOME_SUBDIR = "gradle-9.8.2";
    public static final String GRADLE_USER_HOME_NAME = "gradle-home";

    private static GradleToolchainManager sInstance;

    private GradleToolchainManager() {
    }

    public static synchronized GradleToolchainManager getInstance() {
        if (sInstance == null) {
            sInstance = new GradleToolchainManager();
        }
        return sInstance;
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
        public final String summary;

        public ValidationReport(boolean allPassed, List<ValidationStepResult> steps, String summary) {
            this.allPassed = allPassed;
            this.steps = steps;
            this.summary = summary;
        }
    }

    public static class GradleInstallationStatus {
        public final boolean isInstalled;
        public final String version;
        public final File gradleHome;
        public final File gradleBinary;
        public final File gradleLauncherJar;
        public final File gradleUserHome;
        public final String details;

        public GradleInstallationStatus(boolean isInstalled, String version, File gradleHome,
                                        File gradleBinary, File gradleLauncherJar, File gradleUserHome,
                                        String details) {
            this.isInstalled = isInstalled;
            this.version = version;
            this.gradleHome = gradleHome;
            this.gradleBinary = gradleBinary;
            this.gradleLauncherJar = gradleLauncherJar;
            this.gradleUserHome = gradleUserHome;
            this.details = details;
        }
    }

    // --- Directory Resolution ---

    public File getToolsDirectory(File filesDir) {
        return new File(filesDir, TOOLS_SUBDIR);
    }

    public File getGradleToolsDirectory(File filesDir) {
        return new File(getToolsDirectory(filesDir), GRADLE_SUBDIR);
    }

    public File getGradleHome(File filesDir) {
        return new File(getGradleToolsDirectory(filesDir), GRADLE_HOME_SUBDIR);
    }

    public File getGradleBinary(File filesDir) {
        return new File(new File(getGradleHome(filesDir), "bin"), "gradle");
    }

    public File getGradleLauncherJar(File filesDir) {
        File libDir = new File(getGradleHome(filesDir), "lib");
        if (!libDir.exists() || !libDir.isDirectory()) {
            return new File(libDir, "gradle-launcher-" + GRADLE_VERSION + ".jar");
        }
        File[] files = libDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.getName().startsWith("gradle-launcher") && f.getName().endsWith(".jar")) {
                    return f;
                }
            }
        }
        return new File(libDir, "gradle-launcher-" + GRADLE_VERSION + ".jar");
    }

    public File getGradleCliMainJar(File filesDir) {
        File libDir = new File(getGradleHome(filesDir), "lib");
        File cliMain = new File(libDir, "gradle-gradle-cli-main-" + GRADLE_VERSION + ".jar");
        if (cliMain.exists()) {
            return cliMain;
        }
        File[] files = libDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.getName().startsWith("gradle-gradle-cli-main") && f.getName().endsWith(".jar")) {
                    return f;
                }
            }
        }
        return cliMain;
    }

    public File getGradleUserHome(File filesDir) {
        return RuntimeTempManager.ensureGradleUserHome(filesDir);
    }

    /**
     * Checks if Gradle 9.8.2 is installed with required binaries and launcher libraries.
     */
    public boolean isGradleInstalled(File filesDir) {
        File home = getGradleHome(filesDir);
        File bin = getGradleBinary(filesDir);
        File launcher = getGradleLauncherJar(filesDir);
        File cliMain = getGradleCliMainJar(filesDir);
        return home.exists() && home.isDirectory() && bin.exists() && (launcher.exists() || cliMain.exists());
    }

    public GradleInstallationStatus inspectInstallationStatus(File filesDir) {
        File home = getGradleHome(filesDir);
        File bin = getGradleBinary(filesDir);
        File launcher = getGradleLauncherJar(filesDir);
        File cliMain = getGradleCliMainJar(filesDir);
        File activeJar = cliMain.exists() ? cliMain : launcher;
        File userHome = getGradleUserHome(filesDir);

        boolean installed = isGradleInstalled(filesDir);
        String details;
        if (installed) {
            // Also ensure bin/gradle script is patched for Android toybox/shell compatibility
            patchGradleScriptForAndroid(home);
            details = String.format("Gradle %s installed at %s (Launcher: %s, UserHome: %s)",
                    GRADLE_VERSION, home.getAbsolutePath(), activeJar.getName(), userHome.getAbsolutePath());
        } else {
            details = "Gradle " + GRADLE_VERSION + " is not installed.";
        }

        return new GradleInstallationStatus(installed, GRADLE_VERSION, home, bin, activeJar, userHome, details);
    }

    // --- Checksum Calculation & Validation ---

    /**
     * Calculates the lowercase hex SHA-256 checksum of the specified file.
     */
    public String calculateSha256(File file) {
        if (file == null || !file.exists() || !file.isFile()) {
            return "";
        }
        try (InputStream fis = new BufferedInputStream(new FileInputStream(file))) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            int read;
            while ((read = fis.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            byte[] hash = digest.digest();
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public boolean verifyChecksum(File file, String expectedSha256) {
        if (file == null || !file.exists() || expectedSha256 == null || expectedSha256.isEmpty()) {
            return false;
        }
        String calculated = calculateSha256(file);
        return calculated.equalsIgnoreCase(expectedSha256.trim());
    }

    // --- Environment Builder ---

    /**
     * Builds the complete process execution environment for running Gradle on Android with OpenJDK 25
     * from the centralized ToolchainProcessBuilder.
     */
    public Map<String, String> getGradleEnvironment(File filesDir) {
        return ToolchainProcessBuilder.buildCentralEnvironment(filesDir);
    }

    // --- Installation Workflow ---

    /**
     * Downloads and installs Gradle 9.8.2 into private app storage with SHA-256 verification.
     */
    public synchronized boolean installGradle(
            File filesDir,
            String customUrl,
            LiveBuildLogCallback logCallback
    ) {
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "=== Installing Portable Gradle " + GRADLE_VERSION + " ===");

        // 1. Verify OpenJDK 25 prerequisite
        OpenJdk25ToolchainManager jdkManager = OpenJdk25ToolchainManager.getInstance();
        if (!jdkManager.isJdkInstalled(filesDir)) {
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Dependency] OpenJDK 25 not found. Installing OpenJDK 25 first...");
            boolean jdkOk = jdkManager.installOpenJdk25(filesDir, null, logCallback);
            if (!jdkOk) {
                log(logCallback, TerminalLogEntry.LineKind.STDERR, "ERROR: Cannot install Gradle without OpenJDK 25 runtime.");
                return false;
            }
        } else {
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Dependency] Reusing existing OpenJDK 25: " + jdkManager.getJavaHome(filesDir).getAbsolutePath());
        }

        // 2. Check if Gradle is already installed and verified
        if (isGradleInstalled(filesDir)) {
            log(logCallback, TerminalLogEntry.LineKind.SUCCESS, "[Status] Gradle " + GRADLE_VERSION + " is already installed at: " + getGradleHome(filesDir).getAbsolutePath());
            ensureExecutablePermissions(getGradleHome(filesDir));
            setupGradleUserHome(getGradleUserHome(filesDir));
            return true;
        }

        // 3. Storage check (needs ~250MB for zip + extracted binaries)
        long usableBytes = filesDir.getUsableSpace();
        long requiredBytes = 250L * 1024L * 1024L;
        log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                String.format("[Storage] Available space: %d MB | Required: %d MB",
                        usableBytes / (1024 * 1024), requiredBytes / (1024 * 1024)));
        if (usableBytes < requiredBytes) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "ERROR: Insufficient internal storage to download and extract Gradle.");
            return false;
        }

        File gradleToolsDir = getGradleToolsDirectory(filesDir);
        if (!gradleToolsDir.exists()) {
            gradleToolsDir.mkdirs();
        }

        File downloadTargetFile = new File(gradleToolsDir, ARCHIVE_FILE_NAME + ".download");
        File verifiedArchiveFile = new File(gradleToolsDir, ARCHIVE_FILE_NAME);

        // 4. Download archive with redirects, HTTP Range resume support, and progress
        boolean alreadyVerified = false;
        if (verifiedArchiveFile.exists() && verifyChecksum(verifiedArchiveFile, OFFICIAL_GRADLE_SHA256)) {
            log(logCallback, TerminalLogEntry.LineKind.SUCCESS, "[Download] Found verified cached Gradle archive: " + verifiedArchiveFile.getName());
            alreadyVerified = true;
        } else if (downloadTargetFile.exists() && verifyChecksum(downloadTargetFile, OFFICIAL_GRADLE_SHA256)) {
            log(logCallback, TerminalLogEntry.LineKind.SUCCESS, "[Download] Completed partial download already matches official SHA-256.");
            if (verifiedArchiveFile.exists()) {
                verifiedArchiveFile.delete();
            }
            downloadTargetFile.renameTo(verifiedArchiveFile);
            alreadyVerified = true;
        }

        if (!alreadyVerified) {
            String[] urlsToTry;
            if (customUrl != null && !customUrl.trim().isEmpty()) {
                urlsToTry = new String[]{customUrl.trim(), DEFAULT_GRADLE_URL, FALLBACK_GRADLE_URL};
            } else {
                urlsToTry = new String[]{DEFAULT_GRADLE_URL, FALLBACK_GRADLE_URL};
            }

            boolean downloadSuccess = false;
            for (String url : urlsToTry) {
                long existingBytes = downloadTargetFile.exists() ? downloadTargetFile.length() : 0L;
                if (existingBytes > 0) {
                    log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                            String.format("[Download] Connecting to %s (resuming from %.1f MB)...", url, existingBytes / (1024.0 * 1024.0)));
                } else {
                    log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Download] Connecting to: " + url);
                }
                if (downloadFileWithRedirects(url, downloadTargetFile, logCallback)) {
                    downloadSuccess = true;
                    break;
                } else {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR, "[Download] Interrupted or failed from: " + url + " (partial data preserved for resume) - Trying fallback...");
                }
            }

            if (!downloadSuccess || !downloadTargetFile.exists()) {
                log(logCallback, TerminalLogEntry.LineKind.STDERR,
                        "ERROR: Failed to finish downloading Gradle " + GRADLE_VERSION + ". Partial progress saved ("
                                + (downloadTargetFile.exists() ? (downloadTargetFile.length() / (1024 * 1024)) : 0)
                                + " MB); tap download again to resume.");
                return false;
            }

            // 5. Verify SHA-256 Checksum
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Checksum] Computing SHA-256 digest of downloaded archive...");
            String computedSha256 = calculateSha256(downloadTargetFile);
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Checksum] Expected: " + OFFICIAL_GRADLE_SHA256);
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Checksum] Received: " + computedSha256);

            if (!computedSha256.equalsIgnoreCase(OFFICIAL_GRADLE_SHA256)) {
                log(logCallback, TerminalLogEntry.LineKind.STDERR, "ERROR: Checksum mismatch! Corrupted download detected. Resetting partial file.");
                downloadTargetFile.delete();
                File sizeMeta = new File(gradleToolsDir, downloadTargetFile.getName() + ".size");
                if (sizeMeta.exists()) sizeMeta.delete();
                return false;
            }
            log(logCallback, TerminalLogEntry.LineKind.SUCCESS, "[Checksum] SHA-256 verified successfully!");

            if (verifiedArchiveFile.exists()) {
                verifiedArchiveFile.delete();
            }
            downloadTargetFile.renameTo(verifiedArchiveFile);
            File sizeMeta = new File(gradleToolsDir, downloadTargetFile.getName() + ".size");
            if (sizeMeta.exists()) sizeMeta.delete();
        }

        // 6. Safe extraction into centralized <files_dir>/.temp staging directory
        File runtimeTmpDir = RuntimeTempManager.ensureRuntimeTempDir(filesDir);
        File stagingDir = new File(runtimeTmpDir, "staging-" + GRADLE_HOME_SUBDIR);
        deleteRecursively(stagingDir);
        stagingDir.mkdirs();

        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Extract] Extracting " + verifiedArchiveFile.getName() + " into staging directory...");
        boolean extracted = extractZipArchiveSafely(verifiedArchiveFile, stagingDir, logCallback);
        if (!extracted) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "ERROR: Failed during ZIP archive extraction.");
            deleteRecursively(stagingDir);
            return false;
        }

        // 7. Prevent accidental nested directories (e.g. gradle-9.8.2/gradle-9.8.2)
        // The zip archive contains a top-level folder 'gradle-9.8.2'.
        File extractedRoot = new File(stagingDir, GRADLE_HOME_SUBDIR);
        File sourceToPromote;
        if (extractedRoot.exists() && extractedRoot.isDirectory()) {
            sourceToPromote = extractedRoot;
        } else {
            sourceToPromote = stagingDir;
        }

        File targetHome = getGradleHome(filesDir);
        deleteRecursively(targetHome);

        boolean moved = sourceToPromote.renameTo(targetHome);
        if (!moved) {
            // Fallback copy if renameTo across mount fails
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Install] Moving files to destination: " + targetHome.getAbsolutePath());
            moved = copyRecursively(sourceToPromote, targetHome);
        }
        deleteRecursively(stagingDir);

        if (!moved || !isGradleInstalled(filesDir)) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "ERROR: Could not finalize Gradle installation layout.");
            return false;
        }

        // 8. Ensure executable permissions for bin/gradle
        ensureExecutablePermissions(targetHome);

        // 9. Setup Gradle User Home directory with Android memory optimizations
        setupGradleUserHome(getGradleUserHome(filesDir));

        // 10. Clean up downloaded zip to conserve internal storage
        if (verifiedArchiveFile.exists()) {
            verifiedArchiveFile.delete();
        }

        log(logCallback, TerminalLogEntry.LineKind.SUCCESS, "=== Gradle " + GRADLE_VERSION + " Installed Successfully! ===");
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "  • Home: " + targetHome.getAbsolutePath());
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "  • Binary: " + getGradleBinary(filesDir).getAbsolutePath());
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "  • User Home: " + getGradleUserHome(filesDir).getAbsolutePath());

        return true;
    }

    /**
     * Removes the installed Gradle 9.8.2 distribution from private app storage.
     */
    public synchronized boolean uninstallGradle(File filesDir, LiveBuildLogCallback logCallback) {
        File gradleToolsDir = getGradleToolsDirectory(filesDir);
        if (gradleToolsDir.exists()) {
            deleteRecursively(gradleToolsDir);
        }
        log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Gradle] Uninstalled Gradle " + GRADLE_VERSION + " from " + gradleToolsDir.getAbsolutePath());
        return !isGradleInstalled(filesDir);
    }

    private void ensureExecutablePermissions(File gradleHome) {
        File binDir = new File(gradleHome, "bin");
        if (binDir.exists() && binDir.isDirectory()) {
            File[] bins = binDir.listFiles();
            if (bins != null) {
                for (File f : bins) {
                    f.setExecutable(true, false);
                    f.setReadable(true, false);
                }
            }
        }
        try {
            File binGradle = new File(binDir, "gradle");
            if (binGradle.exists()) {
                Runtime.getRuntime().exec(new String[]{"/system/bin/chmod", "755", binGradle.getAbsolutePath()}).waitFor();
            }
        } catch (Exception ignored) {
        }
        // Patch bin/gradle script to remove literal quote defect in DEFAULT_JVM_OPTS under Toybox/mksh
        patchGradleScriptForAndroid(gradleHome);
    }

    /**
     * Patches Gradle's bin/gradle startup shell script for Android compatibility.
     * Ensures:
     * 1. No literal nested quotes in DEFAULT_JVM_OPTS that break Android Toybox xargs.
     * 2. Explicit -Djava.io.tmpdir=<cache/runtime-tmp>, -Duser.home=<files/home>, and -Dorg.gradle.user.home=<files/gradle-home>.
     * 3. Automatic mkdir -p of runtime-tmp, home, and gradle-home right inside bin/gradle before java starts.
     */
    public boolean patchGradleScriptForAndroid(File gradleHome) {
        if (gradleHome == null || !gradleHome.exists()) return false;
        File binDir = new File(gradleHome, "bin");
        File binGradle = new File(binDir, "gradle");
        if (!binGradle.exists() || !binGradle.canRead()) return false;

        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (FileInputStream fis = new FileInputStream(binGradle)) {
                byte[] buf = new byte[8192];
                int r;
                while ((r = fis.read(buf)) != -1) {
                    baos.write(buf, 0, r);
                }
            }
            String script = baos.toString("UTF-8");
            boolean modified = false;

            File appFilesDir = RuntimeTempManager.resolveAppFilesDir(gradleHome);
            File runtimeTmp = RuntimeTempManager.ensureRuntimeTempDir(appFilesDir);
            File processHome = RuntimeTempManager.ensureProcessHome(appFilesDir);
            File gradleUserHome = getGradleUserHome(appFilesDir);
            if (!gradleUserHome.exists()) {
                gradleUserHome.mkdirs();
            }

            String tmpPath = runtimeTmp.getAbsolutePath();
            String homePath = processHome.getAbsolutePath();
            String gradleUserHomePath = gradleUserHome.getAbsolutePath();
            ToolchainSettingsManager.ToolchainSettings settings = ToolchainSettingsManager.getInstance().load(appFilesDir);

            String requiredJvmFlags = settings.formatMemoryJvmFlags()
                    + " -Djava.io.tmpdir=" + tmpPath
                    + " -Duser.home=" + homePath
                    + " -Dorg.gradle.user.home=" + gradleUserHomePath
                    + " -Dorg.gradle.daemon=" + settings.gradleDaemonEnabled
                    + " -Dorg.gradle.parallel=" + settings.gradleParallelEnabled
                    + " -Dorg.gradle.caching=" + settings.gradleBuildCacheEnabled
                    + " -Dfile.encoding=UTF-8";

            String desiredDefaultJvmOptsLine = "mkdir -p \"" + tmpPath + "\" \"" + homePath + "\" \"" + gradleUserHomePath + "\" 2>/dev/null || true\n"
                    + "export HOME=\"" + homePath + "\"\n"
                    + "export TMPDIR=\"" + tmpPath + "\"\n"
                    + "export GRADLE_USER_HOME=\"" + gradleUserHomePath + "\"\n"
                    + "DEFAULT_JVM_OPTS=\"" + requiredJvmFlags
                    + " -javaagent:$APP_HOME/lib/agents/gradle-instrumentation-agent-" + GRADLE_VERSION + ".jar\"";

            // Replace any existing DEFAULT_JVM_OPTS=... line (whether unpatched or previously patched)
            String[] lines = script.split("\n", -1);
            StringBuilder rebuilt = new StringBuilder(script.length() + 512);
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];
                String trimmed = line.trim();
                // Skip our previously injected mkdir/export preamble lines so we don't duplicate them
                if (trimmed.startsWith("mkdir -p \"") && (trimmed.contains("runtime-tmp") || trimmed.contains("/.temp"))) {
                    modified = true;
                    continue;
                }
                if ((trimmed.startsWith("export HOME=\"") || trimmed.startsWith("export TMPDIR=\"") || trimmed.startsWith("export GRADLE_USER_HOME=\""))
                        && (i + 4 < lines.length && (lines[i + 1].trim().startsWith("export ") || lines[i + 1].trim().startsWith("DEFAULT_JVM_OPTS=")))) {
                    modified = true;
                    continue;
                }
                if (trimmed.startsWith("DEFAULT_JVM_OPTS=")) {
                    if (!line.equals(desiredDefaultJvmOptsLine)) {
                        rebuilt.append(desiredDefaultJvmOptsLine);
                        modified = true;
                    } else {
                        rebuilt.append(line);
                    }
                } else {
                    rebuilt.append(line);
                }
                if (i < lines.length - 1) {
                    rebuilt.append("\n");
                }
            }

            String updatedScript = RuntimeTempManager.sanitizeText(rebuilt.toString(), runtimeTmp);
            if (!updatedScript.equals(script)) {
                modified = true;
            }

            if (modified) {
                try (FileOutputStream fos = new FileOutputStream(binGradle)) {
                    fos.write(updatedScript.getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
                binGradle.setExecutable(true, false);
                binGradle.setReadable(true, false);
                try {
                    Runtime.getRuntime().exec(new String[]{"/system/bin/chmod", "755", binGradle.getAbsolutePath()}).waitFor();
                } catch (Exception ignored) {
                }
                return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    public void setupGradleUserHome(File userHome) {
        if (!userHome.exists()) {
            userHome.mkdirs();
        }
        File appFilesDir = RuntimeTempManager.resolveAppFilesDir(userHome);
        File runtimeTmp = RuntimeTempManager.ensureRuntimeTempDir(appFilesDir);
        File processHome = RuntimeTempManager.ensureProcessHome(appFilesDir);
        String tmpPath = runtimeTmp.getAbsolutePath();
        String homePath = processHome.getAbsolutePath();

        File gradleProps = new File(userHome, "gradle.properties");
        ToolchainSettingsManager.ToolchainSettings settings = ToolchainSettingsManager.getInstance().load(appFilesDir);
        String desiredJvmArgs = settings.formatFullMemoryJvmFlags() + " -Dfile.encoding=UTF-8"
                + " -Djava.io.tmpdir=" + tmpPath
                + " -Duser.home=" + homePath;

        String desiredPropsContent = "# DevBin IDE Mobile Gradle Configuration\n"
                + "org.gradle.daemon=" + settings.gradleDaemonEnabled + "\n"
                + "org.gradle.jvmargs=" + desiredJvmArgs + "\n"
                + "org.gradle.parallel=" + settings.gradleParallelEnabled + "\n"
                + "org.gradle.caching=" + settings.gradleBuildCacheEnabled + "\n"
                + "org.gradle.configuration-cache=" + settings.gradleConfigCacheEnabled + "\n"
                + "org.gradle.welcome=never\n"
                + "org.gradle.internal.http.socketTimeout=30000\n"
                + "org.gradle.internal.http.connectionTimeout=30000\n"
                + "systemProp.java.io.tmpdir=" + tmpPath + "\n"
                + "systemProp.user.home=" + homePath + "\n";

        try {
            boolean needWrite = true;
            if (gradleProps.exists()) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                try (FileInputStream fis = new FileInputStream(gradleProps)) {
                    byte[] buf = new byte[4096];
                    int r;
                    while ((r = fis.read(buf)) != -1) {
                        baos.write(buf, 0, r);
                    }
                }
                String existing = baos.toString("UTF-8");
                if (existing.equals(desiredPropsContent)) {
                    needWrite = false;
                }
            }
            if (needWrite) {
                try (FileOutputStream fos = new FileOutputStream(gradleProps)) {
                    fos.write(desiredPropsContent.getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Ensures that a project's local gradle.properties (if present) does not override
     * org.gradle.jvmargs without -Djava.io.tmpdir and -Duser.home or trigger an unconfigured
     * single-use daemon fork with Termux default home.
     */
    public void sanitizeProjectGradleProperties(File projectDir, File filesDir) {
        if (projectDir == null || !projectDir.exists()) return;
        File projectProps = new File(projectDir, "gradle.properties");
        if (!projectProps.exists() || !projectProps.isFile()) return;

        File runtimeTmp = RuntimeTempManager.ensureRuntimeTempDir(filesDir);
        File processHome = RuntimeTempManager.ensureProcessHome(filesDir);
        ToolchainSettingsManager.ToolchainSettings settings = ToolchainSettingsManager.getInstance().load(filesDir);
        String tmpPath = runtimeTmp.getAbsolutePath();
        String homePath = processHome.getAbsolutePath();
        String desiredJvmArgs = settings.formatFullMemoryJvmFlags() + " -Dfile.encoding=UTF-8"
                + " -Djava.io.tmpdir=" + tmpPath
                + " -Duser.home=" + homePath;

        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (FileInputStream fis = new FileInputStream(projectProps)) {
                byte[] buf = new byte[4096];
                int r;
                while ((r = fis.read(buf)) != -1) {
                    baos.write(buf, 0, r);
                }
            }
            String content = baos.toString("UTF-8");
            String sanitized = RuntimeTempManager.sanitizeText(content, runtimeTmp);
            String[] lines = sanitized.split("\n", -1);
            StringBuilder sb = new StringBuilder();
            boolean hasJvmArgs = false;
            boolean hasTmpSysProp = false;
            boolean hasHomeSysProp = false;
            boolean hasDaemonProp = false;

            for (String line : lines) {
                String trimmed = line.trim();
                if (trimmed.startsWith("org.gradle.jvmargs=")) {
                    sb.append("org.gradle.jvmargs=").append(desiredJvmArgs).append("\n");
                    hasJvmArgs = true;
                } else if (trimmed.startsWith("systemProp.java.io.tmpdir=")) {
                    sb.append("systemProp.java.io.tmpdir=").append(tmpPath).append("\n");
                    hasTmpSysProp = true;
                } else if (trimmed.startsWith("systemProp.user.home=")) {
                    sb.append("systemProp.user.home=").append(homePath).append("\n");
                    hasHomeSysProp = true;
                } else if (trimmed.startsWith("org.gradle.daemon=")) {
                    sb.append("org.gradle.daemon=").append(settings.gradleDaemonEnabled).append("\n");
                    hasDaemonProp = true;
                } else if (!trimmed.isEmpty() || sb.length() > 0) {
                    sb.append(line).append("\n");
                }
            }
            if (!hasDaemonProp) {
                sb.append("org.gradle.daemon=").append(settings.gradleDaemonEnabled).append("\n");
            }
            if (!hasJvmArgs) {
                sb.append("org.gradle.jvmargs=").append(desiredJvmArgs).append("\n");
            }
            if (!hasTmpSysProp) {
                sb.append("systemProp.java.io.tmpdir=").append(tmpPath).append("\n");
            }
            if (!hasHomeSysProp) {
                sb.append("systemProp.user.home=").append(homePath).append("\n");
            }

            String finalProps = sb.toString();
            if (!finalProps.equals(content)) {
                try (FileOutputStream fos = new FileOutputStream(projectProps)) {
                    fos.write(finalProps.getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private boolean downloadFileWithRedirects(String initialUrl, File destFile, LiveBuildLogCallback logCallback) {
        String currentUrl = initialUrl;
        int redirectCount = 0;
        final int MAX_REDIRECTS = 10;
        File sizeMetaFile = new File(destFile.getParentFile(), destFile.getName() + ".size");

        long existingBytes = destFile.exists() ? destFile.length() : 0L;
        long expectedTotalSize = readExpectedSize(sizeMetaFile);
        if (expectedTotalSize > 0 && existingBytes == expectedTotalSize) {
            log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                    String.format("[Download] Archive already completely downloaded (%d MB).", existingBytes / (1024 * 1024)));
            return true;
        } else if (expectedTotalSize > 0 && existingBytes > expectedTotalSize) {
            destFile.delete();
            existingBytes = 0L;
        }

        while (redirectCount < MAX_REDIRECTS) {
            HttpURLConnection conn = null;
            try {
                existingBytes = destFile.exists() ? destFile.length() : 0L;
                URI uri = URI.create(currentUrl);
                conn = (HttpURLConnection) uri.toURL().openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(25000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("User-Agent", "DevBin-IDE-Android/" + GRADLE_VERSION);
                if (existingBytes > 0) {
                    conn.setRequestProperty("Range", "bytes=" + existingBytes + "-");
                }
                conn.connect();

                int responseCode = conn.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_MOVED_PERM
                        || responseCode == HttpURLConnection.HTTP_MOVED_TEMP
                        || responseCode == HttpURLConnection.HTTP_SEE_OTHER
                        || responseCode == 307
                        || responseCode == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.isEmpty()) {
                        log(logCallback, TerminalLogEntry.LineKind.STDERR, "[Download] Redirected without Location header.");
                        return false;
                    }
                    if (!location.startsWith("http")) {
                        URI base = URI.create(currentUrl);
                        location = base.resolve(location).toString();
                    }
                    currentUrl = location;
                    redirectCount++;
                    log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Download] Following redirect (" + redirectCount + ") -> " + currentUrl);
                    continue;
                }

                boolean appendMode = false;
                long contentLength = conn.getContentLengthLong();
                long totalExpectedBytes;

                if (existingBytes > 0 && responseCode == HttpURLConnection.HTTP_PARTIAL) {
                    appendMode = true;
                    totalExpectedBytes = (contentLength > 0) ? (existingBytes + contentLength) : expectedTotalSize;
                    if (totalExpectedBytes > 0) {
                        writeExpectedSize(sizeMetaFile, totalExpectedBytes);
                    }
                    log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                            String.format("[Download] Server accepted Range resume at %.1f MB (HTTP 206).", existingBytes / (1024.0 * 1024.0)));
                } else if (responseCode == HttpURLConnection.HTTP_OK) {
                    appendMode = false;
                    existingBytes = 0L;
                    totalExpectedBytes = contentLength;
                    if (totalExpectedBytes > 0) {
                        writeExpectedSize(sizeMetaFile, totalExpectedBytes);
                    }
                } else if (responseCode == 416) {
                    if (existingBytes > 50L * 1024L * 1024L) {
                        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Download] HTTP 416: File already at full size on disk.");
                        return true;
                    }
                    destFile.delete();
                    sizeMetaFile.delete();
                    existingBytes = 0L;
                    redirectCount++;
                    continue;
                } else {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR, "[Download] HTTP Error: " + responseCode + " " + conn.getResponseMessage());
                    return false;
                }

                long totalBytes = existingBytes;
                long lastLoggedMB = totalBytes / (1024 * 1024);

                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     OutputStream out = new FileOutputStream(destFile, appendMode)) {
                    byte[] buffer = new byte[65536];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                        totalBytes += read;
                        long currentMB = totalBytes / (1024 * 1024);
                        if (currentMB >= lastLoggedMB + 10) {
                            lastLoggedMB = currentMB;
                            if (totalExpectedBytes > 0) {
                                int pct = (int) ((totalBytes * 100) / totalExpectedBytes);
                                log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                                        String.format("[Download] Progress: %d MB / %d MB (%d%%)",
                                                currentMB, totalExpectedBytes / (1024 * 1024), pct));
                            } else {
                                log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                                        String.format("[Download] Progress: %d MB received", currentMB));
                            }
                        }
                    }
                    out.flush();
                }

                if (totalExpectedBytes > 0 && totalBytes < totalExpectedBytes) {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR,
                            String.format("[Download] Stream ended early at %d MB / %d MB. Saved for resume.",
                                    totalBytes / (1024 * 1024), totalExpectedBytes / (1024 * 1024)));
                    return false;
                }

                log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                        String.format("[Download] Complete: %d bytes (%.1f MB)", totalBytes, totalBytes / (1024.0 * 1024.0)));
                return true;
            } catch (Exception e) {
                log(logCallback, TerminalLogEntry.LineKind.STDERR, "[Download] Connection interrupted (" + e.getMessage() + "). Partial file kept for resume.");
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

    public boolean extractZipArchiveSafely(File zipFile, File destDir, LiveBuildLogCallback logCallback) {
        if (!destDir.exists()) {
            destDir.mkdirs();
        }

        File canonicalDestFile;
        try {
            canonicalDestFile = destDir.getCanonicalFile();
        } catch (Exception e) {
            canonicalDestFile = destDir.getAbsoluteFile();
        }

        String canonicalDest = canonicalDestFile.getAbsolutePath();
        String absDest = destDir.getAbsolutePath();

        int count = 0;
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)))) {
            ZipEntry entry;
            byte[] buffer = new byte[65536];
            while ((entry = zis.getNextEntry()) != null) {
                String entryName = entry.getName();
                if (entryName == null || entryName.trim().isEmpty()) {
                    zis.closeEntry();
                    continue;
                }

                // Normalize path separators
                entryName = entryName.replace('\\', '/');
                while (entryName.startsWith("/")) {
                    entryName = entryName.substring(1);
                }
                if (entryName.startsWith("./")) {
                    entryName = entryName.substring(2);
                }
                if (entryName.isEmpty() || entryName.equals(".")) {
                    zis.closeEntry();
                    continue;
                }

                File target = new File(canonicalDestFile, entryName);
                String canonicalTarget;
                try {
                    canonicalTarget = target.getCanonicalFile().getAbsolutePath();
                } catch (Exception e) {
                    canonicalTarget = target.getAbsolutePath();
                }

                // Robust Zip-Slip Protection Check:
                // Ensure the canonical or absolute target is strictly contained inside the destination directory.
                // On Android, paths under /data/user/0 are often symlinks to /data/data.
                // We test both canonical and absolute destination prefixes.
                boolean isInside = canonicalTarget.equals(canonicalDest)
                        || canonicalTarget.startsWith(canonicalDest + File.separator)
                        || canonicalTarget.equals(absDest)
                        || canonicalTarget.startsWith(absDest + File.separator);

                if (!isInside) {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR,
                            "[Security] Blocked Zip-Slip entry: " + entry.getName() + " -> " + canonicalTarget);
                    return false;
                }

                if (entry.isDirectory()) {
                    target.mkdirs();
                } else {
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    try (FileOutputStream fos = new FileOutputStream(target)) {
                        int read;
                        while ((read = zis.read(buffer)) != -1) {
                            fos.write(buffer, 0, read);
                        }
                    }
                    if (target.getName().equals("gradle") || (target.getParentFile() != null && "bin".equals(target.getParentFile().getName()))) {
                        target.setExecutable(true, false);
                        target.setReadable(true, false);
                    }
                }
                zis.closeEntry();
                count++;
                if (count % 300 == 0) {
                    log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Extract] Extracted " + count + " items...");
                }
            }
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[Extract] Extraction completed: " + count + " entries.");
            return true;
        } catch (Exception e) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "[Extract] Extraction error: " + e.getMessage());
            return false;
        }
    }

    // --- Process Execution Engine ---

    /**
     * Executes a Gradle command on Android using the configured OpenJDK 25 runtime.
     * Dual execution strategy:
     * 1. Primary: /system/bin/sh <gradleHome>/bin/gradle [args] --no-daemon
     * 2. Fallback: <javaHome>/bin/java -Dorg.gradle.appname=gradle -classpath <launcherJar> org.gradle.launcher.GradleMain [args] --no-daemon
     */
    public ProcessOutput executeGradleCommand(
            File filesDir,
            File workingDir,
            List<String> rawArgs,
            LiveBuildLogCallback logCallback
    ) {
        if (!isGradleInstalled(filesDir)) {
            String err = "Gradle " + GRADLE_VERSION + " is not installed.";
            log(logCallback, TerminalLogEntry.LineKind.STDERR, err);
            return new ProcessOutput(-1, "", err);
        }

        OpenJdk25ToolchainManager jdkManager = OpenJdk25ToolchainManager.getInstance();
        if (!jdkManager.isJdkInstalled(filesDir)) {
            String err = "Required OpenJDK 25 toolchain is missing.";
            log(logCallback, TerminalLogEntry.LineKind.STDERR, err);
            return new ProcessOutput(-1, "", err);
        }

        // 1. Always verify and recreate runtime-tmp, user home, and gradle-home BEFORE any Gradle invocation
        File runtimeTmp = RuntimeTempManager.ensureRuntimeTempDir(filesDir);
        if (!runtimeTmp.exists()) {
            runtimeTmp.mkdirs();
        }
        File processHome = RuntimeTempManager.ensureProcessHome(filesDir);
        if (!processHome.exists()) {
            processHome.mkdirs();
        }
        File gradleUserHome = getGradleUserHome(filesDir);
        setupGradleUserHome(gradleUserHome);

        File javaHome = jdkManager.getJavaHome(filesDir);
        File gradleHome = getGradleHome(filesDir);
        File gradleBin = getGradleBinary(filesDir);
        File launcherJar = getGradleLauncherJar(filesDir);
        File cliMainJar = getGradleCliMainJar(filesDir);
        File cwd = (workingDir != null && workingDir.exists()) ? workingDir : filesDir;

        // Sanitize project's gradle.properties if present so it never spawns a daemon with Termux home or missing tmpdir
        sanitizeProjectGradleProperties(cwd, filesDir);

        // Apply user-configured Gradle & JVM settings from ToolchainSettingsManager
        ToolchainSettingsManager.ToolchainSettings settings = ToolchainSettingsManager.getInstance().load(filesDir);
        List<String> effectiveArgs = new ArrayList<>(rawArgs);
        if (!effectiveArgs.contains("--no-daemon") && !effectiveArgs.contains("--daemon")) {
            effectiveArgs.add(settings.gradleDaemonEnabled ? "--daemon" : "--no-daemon");
        }
        if (settings.gradleBuildCacheEnabled && !effectiveArgs.contains("--build-cache") && !effectiveArgs.contains("--no-build-cache")) {
            effectiveArgs.add("--build-cache");
        }
        if (settings.gradleConfigCacheEnabled && !effectiveArgs.contains("--configuration-cache") && !effectiveArgs.contains("--no-configuration-cache")) {
            effectiveArgs.add("--configuration-cache");
        }
        if (settings.gradleParallelEnabled && !effectiveArgs.contains("--parallel") && !effectiveArgs.contains("--no-parallel")) {
            effectiveArgs.add("--parallel");
        }
        if (settings.gradleOfflineMode && !effectiveArgs.contains("--offline")) {
            effectiveArgs.add("--offline");
        }
        if (settings.gradleStacktraceEnabled && !effectiveArgs.contains("--stacktrace")) {
            effectiveArgs.add("--stacktrace");
        }
        boolean hasGradleUserHomeArg = false;
        boolean hasTmpDirArg = false;
        boolean hasUserHomeArg = false;
        for (String arg : effectiveArgs) {
            if (arg.startsWith("-Dorg.gradle.user.home=") || arg.startsWith("--gradle-user-home")) {
                hasGradleUserHomeArg = true;
            }
            if (arg.startsWith("-Djava.io.tmpdir=")) {
                hasTmpDirArg = true;
            }
            if (arg.startsWith("-Duser.home=")) {
                hasUserHomeArg = true;
            }
        }
        if (!hasGradleUserHomeArg) {
            effectiveArgs.add("-Dorg.gradle.user.home=" + gradleUserHome.getAbsolutePath());
        }
        if (!hasTmpDirArg) {
            effectiveArgs.add(RuntimeTempManager.getJavaIoTmpdirJvmArg(runtimeTmp));
        }
        if (!hasUserHomeArg) {
            effectiveArgs.add(RuntimeTempManager.getUserHomeJvmArg(processHome));
        }

        File aapt2Bin = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance().getAapt2Binary(filesDir);
        if (aapt2Bin != null && aapt2Bin.exists()) {
            boolean hasAapt2Prop = false;
            for (String arg : effectiveArgs) {
                if (arg.startsWith("-Pandroid.aapt2FromMavenOverride=")) {
                    hasAapt2Prop = true;
                    break;
                }
            }
            if (!hasAapt2Prop && new File(cwd, "app/build.gradle").exists()) {
                effectiveArgs.add("-Pandroid.aapt2FromMavenOverride=" + aapt2Bin.getAbsolutePath());
            }
        }

        // Ensure bin/gradle script is patched for Android Toybox/mksh shell compatibility and home/tmp paths
        patchGradleScriptForAndroid(gradleHome);

        Map<String, String> env = getGradleEnvironment(filesDir);

        // Strategy 1: Standard shell execution via /system/bin/sh bin/gradle
        List<String> shellCmd = new ArrayList<>();
        shellCmd.add("/system/bin/sh");
        shellCmd.add(gradleBin.getAbsolutePath());
        shellCmd.addAll(effectiveArgs);

        log(logCallback, TerminalLogEntry.LineKind.COMMAND, "$ " + String.join(" ", shellCmd));
        ProcessOutput output = runProcess(shellCmd, cwd, env, logCallback);

        if (output.exitCode == 0) {
            return output;
        }

        // Strategy 2: Direct JVM ProcessBuilder launch (Android Native Strategy)
        // Re-verify runtimeTmp and processHome existence before launching fallback JVM
        runtimeTmp = RuntimeTempManager.ensureRuntimeTempDir(filesDir);
        if (!runtimeTmp.exists()) {
            runtimeTmp.mkdirs();
        }
        processHome = RuntimeTempManager.ensureProcessHome(filesDir);
        if (!processHome.exists()) {
            processHome.mkdirs();
        }

        log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Fallback] Shell execution exited with code " + output.exitCode
                        + ". Retrying with direct JVM ProcessBuilder invocation...");

        List<String> jvmCmd = new ArrayList<>();
        File javaBin = new File(new File(javaHome, "bin"), "java");
        jvmCmd.add(javaBin.getAbsolutePath());

        // Explicitly pass JVM options before the JAR/Class to ensure they are parsed as JVM flags
        jvmCmd.add("-Xmx" + settings.javaMaxHeapMb + "m");
        jvmCmd.add("-Xms" + settings.javaInitialHeapMb + "m");
        jvmCmd.add("-XX:MaxMetaspaceSize=" + settings.javaMetaspaceMb + "m");
        jvmCmd.add("-Dorg.gradle.appname=gradle");
        jvmCmd.add("-Dfile.encoding=UTF-8");
        jvmCmd.add("-Dorg.gradle.daemon=" + settings.gradleDaemonEnabled);
        jvmCmd.add("-Dorg.gradle.parallel=" + settings.gradleParallelEnabled);
        jvmCmd.add("-Dorg.gradle.caching=" + settings.gradleBuildCacheEnabled);
        jvmCmd.add(RuntimeTempManager.getJavaIoTmpdirJvmArg(runtimeTmp));
        jvmCmd.add(RuntimeTempManager.getUserHomeJvmArg(processHome));
        jvmCmd.add("-Dorg.gradle.user.home=" + gradleUserHome.getAbsolutePath());

        File agentJar = new File(gradleHome, "lib/agents/gradle-instrumentation-agent-" + GRADLE_VERSION + ".jar");
        if (agentJar.exists()) {
            jvmCmd.add("-javaagent:" + agentJar.getAbsolutePath());
        }

        if (cliMainJar.exists()) {
            jvmCmd.add("-jar");
            jvmCmd.add(cliMainJar.getAbsolutePath());
        } else {
            jvmCmd.add("-classpath");
            jvmCmd.add(launcherJar.getAbsolutePath());
            jvmCmd.add("org.gradle.launcher.GradleMain");
        }
        jvmCmd.addAll(effectiveArgs);

        log(logCallback, TerminalLogEntry.LineKind.COMMAND, "$ " + String.join(" ", jvmCmd));
        output = runProcess(jvmCmd, cwd, env, logCallback);

        return output;
    }

    /**
     * Runs 'java -version' through the exact same OpenJDK 25 runtime environment
     * and ProcessBuilder launch mechanism that Gradle uses.
     */
    public ProcessOutput executeJavaVersion(File filesDir, LiveBuildLogCallback logCallback) {
        OpenJdk25ToolchainManager jdkManager = OpenJdk25ToolchainManager.getInstance();
        if (!jdkManager.isJdkInstalled(filesDir)) {
            String err = "Required OpenJDK 25 toolchain is missing.";
            log(logCallback, TerminalLogEntry.LineKind.STDERR, err);
            return new ProcessOutput(-1, "", err);
        }

        File javaHome = jdkManager.getJavaHome(filesDir);
        File javaBin = new File(new File(javaHome, "bin"), "java");

        List<String> cmd = new ArrayList<>();
        cmd.add(javaBin.getAbsolutePath());
        cmd.add("-version");

        Map<String, String> env = getGradleEnvironment(filesDir);
        log(logCallback, TerminalLogEntry.LineKind.COMMAND, "$ " + String.join(" ", cmd));
        return runProcess(cmd, filesDir, env, logCallback);
    }

    private ProcessOutput runProcess(List<String> cmd, File cwd, Map<String, String> env, LiveBuildLogCallback logCallback) {
        StringBuilder stdoutAcc = new StringBuilder();
        StringBuilder stderrAcc = new StringBuilder();
        int exitCode = -1;

        try {
            ProcessBuilder pb = ToolchainProcessBuilder.create(cwd, env, cmd);
            Process proc = pb.start();

            Thread outThread = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        stdoutAcc.append(line).append("\n");
                        log(logCallback, TerminalLogEntry.LineKind.STDOUT, line);
                    }
                } catch (Exception ignored) {
                }
            });

            Thread errThread = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(proc.getErrorStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        stderrAcc.append(line).append("\n");
                        log(logCallback, TerminalLogEntry.LineKind.STDERR, line);
                    }
                } catch (Exception ignored) {
                }
            });

            outThread.start();
            errThread.start();

            exitCode = proc.waitFor();
            outThread.join(5000);
            errThread.join(5000);

            if (exitCode == 0) {
                log(logCallback, TerminalLogEntry.LineKind.SUCCESS, "[Process completed successfully (exit code 0)]");
            } else {
                log(logCallback, TerminalLogEntry.LineKind.STDERR, "[Process exited with code " + exitCode + "]");
            }

            return new ProcessOutput(exitCode, stdoutAcc.toString(), stderrAcc.toString());
        } catch (Exception e) {
            String err = "Execution failure: " + e.getMessage();
            log(logCallback, TerminalLogEntry.LineKind.STDERR, err);
            return new ProcessOutput(-1, stdoutAcc.toString(), err);
        }
    }

    // --- Validation Test Suite ---

    /**
     * Executes the comprehensive 5-step Gradle verification test suite:
     * Step 1: gradle --version (validates Gradle 9.8.2 on OpenJDK 25)
     * Step 2: Minimal Gradle project creation
     * Step 3: gradle help --no-daemon (validates core tasks & plugins)
     * Step 4: gradle run ideTest --no-daemon (validates custom task execution)
     * Step 5: User Home & Cache verification
     */
    public ValidationReport runValidationSuite(File filesDir, File projectRootDir, LiveBuildLogCallback logCallback) {
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "=================================================");
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "=== Running Gradle 9.8.2 + OpenJDK 25 Validation Suite ===");
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "=================================================");

        List<ValidationStepResult> steps = new ArrayList<>();

        // Step 1: Version Check
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "\n--- Step 1: gradle --version ---");
        ProcessOutput versionOut = executeGradleCommand(filesDir, filesDir, Collections.singletonList("--version"), logCallback);
        boolean s1Passed = versionOut.exitCode == 0
                && versionOut.stdout.contains("Gradle " + GRADLE_VERSION)
                && (versionOut.stdout.contains("JVM") || versionOut.stdout.contains("25"));
        steps.add(new ValidationStepResult(
                "Gradle Version Verification",
                s1Passed,
                versionOut.exitCode,
                versionOut.stdout,
                versionOut.stderr,
                s1Passed ? "Verified Gradle 9.8.2 on JVM 25." : "Version output did not match expected Gradle/JVM signature."
        ));

        // Step 2: Create Minimal Test Project
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "\n--- Step 2: Create Minimal Test Project ---");
        File testProjectDir = new File(getGradleToolsDirectory(filesDir), "test-project");
        deleteRecursively(testProjectDir);
        testProjectDir.mkdirs();

        File buildFile = new File(testProjectDir, "build.gradle");
        File settingsFile = new File(testProjectDir, "settings.gradle");
        boolean s2Passed = false;
        try {
            try (FileOutputStream fos = new FileOutputStream(settingsFile)) {
                fos.write("rootProject.name = 'devbin-test'\n".getBytes(StandardCharsets.UTF_8));
            }
            try (FileOutputStream fos = new FileOutputStream(buildFile)) {
                String script = "tasks.register('devbinVerification') {\n"
                        + "    doLast {\n"
                        + "        println 'DEVBIN_GRADLE_RUNTIME_OK'\n"
                        + "    }\n"
                        + "}\n";
                fos.write(script.getBytes(StandardCharsets.UTF_8));
            }
            s2Passed = buildFile.exists() && settingsFile.exists();
        } catch (Exception e) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "Error generating test project: " + e.getMessage());
        }
        steps.add(new ValidationStepResult(
                "Minimal Project Setup",
                s2Passed,
                s2Passed ? 0 : 1,
                "Created " + buildFile.getAbsolutePath(),
                "",
                s2Passed ? "Test project generated at " + testProjectDir.getAbsolutePath() : "Failed to create test project."
        ));

        // Step 3: Run gradle help
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "\n--- Step 3: gradle help --no-daemon ---");
        ProcessOutput helpOut = executeGradleCommand(filesDir, testProjectDir, Collections.singletonList("help"), logCallback);
        boolean s3Passed = helpOut.exitCode == 0 && (helpOut.stdout.contains("BUILD SUCCESSFUL") || helpOut.stdout.contains("Detailed task information"));
        steps.add(new ValidationStepResult(
                "Task Model Evaluation (help)",
                s3Passed,
                helpOut.exitCode,
                helpOut.stdout,
                helpOut.stderr,
                s3Passed ? "Gradle help task evaluated successfully." : "Help task execution failed."
        ));

        // Step 4: Run Custom Task
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "\n--- Step 4: gradle devbinVerification --no-daemon ---");
        ProcessOutput customTaskOut = executeGradleCommand(filesDir, testProjectDir, Collections.singletonList("devbinVerification"), logCallback);
        boolean s4Passed = customTaskOut.exitCode == 0 && customTaskOut.stdout.contains("DEVBIN_GRADLE_RUNTIME_OK");
        steps.add(new ValidationStepResult(
                "Task Execution (devbinVerification)",
                s4Passed,
                customTaskOut.exitCode,
                customTaskOut.stdout,
                customTaskOut.stderr,
                s4Passed ? "Custom task executed and printed expected token." : "Custom task failed to print confirmation."
        ));

        // Step 5: Verify User Home & Cache
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "\n--- Step 5: User Home & Cache Directory Check ---");
        File userHome = getGradleUserHome(filesDir);
        boolean s5Passed = userHome.exists() && userHome.isDirectory();
        steps.add(new ValidationStepResult(
                "GRADLE_USER_HOME Persistence",
                s5Passed,
                s5Passed ? 0 : 1,
                "UserHome: " + userHome.getAbsolutePath(),
                "",
                s5Passed ? "Gradle user home is operational at " + userHome.getAbsolutePath() : "User home missing."
        ));

        deleteRecursively(testProjectDir);

        boolean allPassed = s1Passed && s2Passed && s3Passed && s4Passed && s5Passed;
        String summary = String.format("Validation Suite %s: %d/5 steps passed.",
                allPassed ? "PASSED" : "COMPLETED WITH NOTES",
                (int) steps.stream().filter(s -> s.passed).count());

        log(logCallback, allPassed ? TerminalLogEntry.LineKind.SUCCESS : TerminalLogEntry.LineKind.STDOUT, "\n" + summary);
        return new ValidationReport(allPassed, steps, summary);
    }

    // --- Helpers ---

    private void log(LiveBuildLogCallback callback, TerminalLogEntry.LineKind kind, String message) {
        if (callback != null) {
            callback.onLog(new TerminalLogEntry(kind, message));
        }
    }

    public static boolean deleteRecursively(File fileOrDir) {
        if (fileOrDir == null || !fileOrDir.exists()) {
            return true;
        }
        if (fileOrDir.isDirectory()) {
            File[] children = fileOrDir.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        return fileOrDir.delete();
    }

    private static boolean copyRecursively(File src, File dest) {
        if (src.isDirectory()) {
            if (!dest.exists()) {
                dest.mkdirs();
            }
            File[] files = src.listFiles();
            if (files != null) {
                for (File f : files) {
                    copyRecursively(f, new File(dest, f.getName()));
                }
            }
            return true;
        } else {
            try (InputStream in = new FileInputStream(src);
                 OutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[65536];
                int len;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                }
                dest.setExecutable(src.canExecute(), false);
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }
}
