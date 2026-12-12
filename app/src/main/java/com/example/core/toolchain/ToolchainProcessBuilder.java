package com.example.core.toolchain;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Centralized ProcessBuilder Factory and Global Environment / PATH Manager.
 *
 * All external binary executions (Java, Javac, Gradle, SDK Manager, AAPT2, Zsh, curl,
 * interactive shell commands, and fallback engines) must construct or configure their
 * ProcessBuilder through this central class so that:
 * 1. Temporary directory is always <files_dir>/.temp (never in cacheDir).
 * 2. User home is <files_dir>/home and per-program homes are inside <files_dir>/home/.programs/<program>.
 * 3. PATH, LD_LIBRARY_PATH and default LD_PRELOAD are managed centrally.
 * 4. All global environment variables and JVM system property flags are automatically injected.
 */
import com.example.core.toolchain.packages.ToolchainPackageManager;

public final class ToolchainProcessBuilder {

    public static final String TOOLS_DIR_NAME = "tools";
    public static final String CURL_DIR_NAME = ToolchainPackageManager.TOOL_CURL;
    public static final String GIT_DIR_NAME = ToolchainPackageManager.TOOL_GIT;
    public static final String ZSH_DIR_NAME = ToolchainPackageManager.TOOL_ZSH;
    public static final String OPENJDK25_REL_PATH = ToolchainPackageManager.TOOL_OPENJDK;
    public static final String GRADLE_REL_PATH = "gradle/gradle-9.8.2";
    public static final String ANDROID_SDK_DIR_NAME = "android-sdk";
    public static final String AAPT2_DIR_NAME = ToolchainPackageManager.TOOL_AAPT2;

    private static final String REALEXE_LIBRARY_NAME = "librealexe.so";
    private static volatile File nativeLibraryDirectory;

    /** Registers the ABI-specific native library directory of the installed application. */
    public static void initializeNativeLibraryDirectory(String directory) {
        nativeLibraryDirectory = directory == null || directory.isEmpty() ? null : new File(directory);
    }

    private ToolchainProcessBuilder() {
        // Utility class
    }

    /**
     * Resolves the effective OpenJDK installation home directory, preferring {@code <files_dir>/tools/openjdk}
     * (flattened contents) while supporting nested {@code jdk/} or legacy {@code openjdk-25/jdk}.
     */
    public static File resolveJavaHomeDir(File appFilesDir) {
        File toolsDir = new File(appFilesDir, TOOLS_DIR_NAME);
        File primaryDir = new File(toolsDir, ToolchainPackageManager.TOOL_OPENJDK);
        if (new File(primaryDir, "bin/java").exists()) {
            return primaryDir;
        }
        File nestedJdk = new File(primaryDir, "jdk");
        if (new File(nestedJdk, "bin/java").exists()) {
            return nestedJdk;
        }
        File legacyJdk = new File(toolsDir, "openjdk-25/jdk");
        if (new File(legacyJdk, "bin/java").exists()) {
            return legacyJdk;
        }
        return primaryDir;
    }

    /**
     * Resolves the effective Zsh installation root directory, preferring {@code <files_dir>/tools/zsh}
     * while supporting legacy {@code <files_dir>/zsh} if present.
     */
    public static File resolveZshRootDir(File appFilesDir) {
        File toolsZsh = new File(new File(appFilesDir, TOOLS_DIR_NAME), ToolchainPackageManager.TOOL_ZSH);
        if (toolsZsh.exists()) {
            return toolsZsh;
        }
        File legacyZsh = new File(appFilesDir, "zsh");
        if (legacyZsh.exists() && new File(legacyZsh, "bin/zsh").exists()) {
            return legacyZsh;
        }
        return toolsZsh;
    }

    /**
     * Resolves the effective Curl installation root directory, preferring {@code <files_dir>/tools/curl}.
     */
    public static File resolveCurlRootDir(File appFilesDir) {
        File toolsDir = new File(appFilesDir, TOOLS_DIR_NAME);
        File primaryCurl = new File(toolsDir, ToolchainPackageManager.TOOL_CURL);
        if (primaryCurl.exists()) {
            return primaryCurl;
        }
        File legacyCurl = new File(toolsDir, "curl-android-arm64");
        if (legacyCurl.exists() && new File(legacyCurl, "curl").exists()) {
            return legacyCurl;
        }
        return primaryCurl;
    }

    /**
     * Resolves the effective AAPT2 installation directory, preferring {@code <files_dir>/tools/aapt2}.
     */
    public static File resolveAapt2Dir(File appFilesDir) {
        File toolsDir = new File(appFilesDir, TOOLS_DIR_NAME);
        File primaryAapt2 = new File(toolsDir, ToolchainPackageManager.TOOL_AAPT2);
        if (primaryAapt2.exists()) {
            return primaryAapt2;
        }
        File legacyAapt2 = new File(toolsDir, "aapt2-arm64-android");
        if (legacyAapt2.exists()) {
            return legacyAapt2;
        }
        return primaryAapt2;
    }

    /**
     * Returns the ordered list of central PATH entries for the IDE and terminal toolchain.
     * Uses {@link ToolchainPackageManager} so every installed package is automatically placed on PATH:
     * - Root directory for {@code git} ({@code tools/git}) and {@code curl} ({@code tools/curl})
     * - Main binary directory ({@code bin/} or {@code tools/<id>}) for all other packages ({@code openjdk}, {@code zsh}, {@code aapt2}, etc.)
     */
    public static List<String> getCentralPathEntries(File filesOrAnyDir) {
        File appFilesDir = RuntimeTempManager.resolveAppFilesDir(filesOrAnyDir);
        File toolsDir = new File(appFilesDir, TOOLS_DIR_NAME);

        Set<String> entries = new LinkedHashSet<>();

        // 1. Add all resolved package paths from ToolchainPackageManager & installed_packages.json
        for (String pkgPath : ToolchainPackageManager.getInstance().getResolvedPathEntries(appFilesDir)) {
            if (pkgPath != null && !pkgPath.isEmpty()) {
                entries.add(pkgPath);
            }
        }

        // 2. Ensure core tool paths (including fallback paths if present) are always included
        File gitRootDir = new File(toolsDir, GIT_DIR_NAME);
        File curlRootDir = resolveCurlRootDir(appFilesDir);
        File zshBinDir = new File(resolveZshRootDir(appFilesDir), "bin");
        File jdkBinDir = new File(resolveJavaHomeDir(appFilesDir), "bin");
        File gradleBinDir = new File(new File(toolsDir, GRADLE_REL_PATH), "bin");
        File androidSdkDir = new File(toolsDir, ANDROID_SDK_DIR_NAME);
        File cmdlineToolsBinDir = new File(androidSdkDir, "cmdline-tools/latest/bin");
        File platformToolsDir = new File(androidSdkDir, "platform-tools");
        File buildToolsDir = new File(androidSdkDir, "build-tools/36.0.0");
        File aapt2Dir = ToolchainPackageManager.getInstance()
                .getPathResolver()
                .resolvePathDirectory(ToolchainPackageManager.TOOL_AAPT2, resolveAapt2Dir(appFilesDir));

        entries.add(gitRootDir.getAbsolutePath());
        entries.add(curlRootDir.getAbsolutePath());
        entries.add(zshBinDir.getAbsolutePath());
        entries.add(jdkBinDir.getAbsolutePath());
        entries.add(gradleBinDir.getAbsolutePath());
        entries.add(cmdlineToolsBinDir.getAbsolutePath());
        entries.add(platformToolsDir.getAbsolutePath());
        entries.add(buildToolsDir.getAbsolutePath());
        if (aapt2Dir != null) {
            entries.add(aapt2Dir.getAbsolutePath());
        }
        entries.add("/system/bin");
        entries.add("/system/xbin");
        return new ArrayList<>(entries);
    }

    /**
     * Builds the unified, colon-separated PATH string from a single central location.
     */
    public static String buildCentralPath(File filesOrAnyDir) {
        return String.join(":", getCentralPathEntries(filesOrAnyDir));
    }

    /**
     * Merges any custom PATH string with the central toolchain PATH entries, preserving order and uniqueness.
     */
    public static String mergeWithCentralPath(File filesOrAnyDir, String extraPath) {
        Set<String> merged = new LinkedHashSet<>(getCentralPathEntries(filesOrAnyDir));
        if (extraPath != null && !extraPath.trim().isEmpty()) {
            String[] parts = extraPath.split(":");
            for (String part : parts) {
                if (part != null && !part.trim().isEmpty()) {
                    merged.add(part.trim());
                }
            }
        }
        return String.join(":", merged);
    }

    /**
     * Builds the unified LD_LIBRARY_PATH string for native binaries.
     */
    public static String buildCentralLdLibraryPath(File filesOrAnyDir) {
        File appFilesDir = RuntimeTempManager.resolveAppFilesDir(filesOrAnyDir);
        Set<String> entries = new LinkedHashSet<>();

        for (String libPath : ToolchainPackageManager.getInstance().getResolvedLibraryPathEntries(appFilesDir)) {
            if (libPath != null && !libPath.isEmpty()) {
                entries.add(libPath);
            }
        }

        File zshLibDir = new File(resolveZshRootDir(appFilesDir), "lib");
        File jdkHome = resolveJavaHomeDir(appFilesDir);
        File jdkLibDir = new File(jdkHome, "lib");
        File jdkServerLibDir = new File(jdkLibDir, "server");

        entries.add(zshLibDir.getAbsolutePath());
        entries.add(jdkLibDir.getAbsolutePath());
        entries.add(jdkServerLibDir.getAbsolutePath());
        entries.add("/system/lib64");
        entries.add("/system/lib");
        return String.join(":", entries);
    }

    /**
     * Merges any custom LD_LIBRARY_PATH with the central LD_LIBRARY_PATH entries.
     */
    public static String mergeWithCentralLdLibraryPath(File filesOrAnyDir, String extraLdPath) {
        Set<String> merged = new LinkedHashSet<>();
        if (extraLdPath != null && !extraLdPath.trim().isEmpty()) {
            for (String part : extraLdPath.split(":")) {
                if (part != null && !part.trim().isEmpty()) {
                    merged.add(part.trim());
                }
            }
        }
        for (String part : buildCentralLdLibraryPath(filesOrAnyDir).split(":")) {
            if (!part.isEmpty()) {
                merged.add(part);
            }
        }
        return String.join(":", merged);
    }

    /**
     * Builds the complete, authoritative environment map for any process or shell session.
     */
    public static Map<String, String> buildCentralEnvironment(File filesOrAnyDir) {
        return buildCentralEnvironment(filesOrAnyDir, null);
    }

    /**
     * Builds the complete environment map and merges optional caller overrides while guaranteeing
     * centralized <files_dir>/.temp, <files_dir>/home/.programs/*, and central PATH.
     */
    public static Map<String, String> buildCentralEnvironment(File filesOrAnyDir, Map<String, String> customOverrides) {
        File appFilesDir = RuntimeTempManager.resolveAppFilesDir(filesOrAnyDir);
        File runtimeTmp = RuntimeTempManager.ensureRuntimeTempDir(appFilesDir);
        File userHome = RuntimeTempManager.ensureProcessHome(appFilesDir);
        RuntimeTempManager.ensureAllProgramHomes(appFilesDir);

        File programsRoot = RuntimeTempManager.ensureProgramsHomeRoot(appFilesDir);
        File gradleUserHome = RuntimeTempManager.ensureGradleUserHome(appFilesDir);
        File androidUserHome = RuntimeTempManager.ensureAndroidUserHome(appFilesDir);
        File javaProgramHome = RuntimeTempManager.ensureJavaProgramHome(appFilesDir);
        File zshProgramHome = RuntimeTempManager.ensureZshProgramHome(appFilesDir);
        File curlProgramHome = RuntimeTempManager.ensureCurlProgramHome(appFilesDir);

        File toolsDir = new File(appFilesDir, TOOLS_DIR_NAME);
        File javaHome = resolveJavaHomeDir(appFilesDir);
        File gradleHome = new File(toolsDir, GRADLE_REL_PATH);
        File androidSdkDir = new File(toolsDir, ANDROID_SDK_DIR_NAME);
        File zshRoot = resolveZshRootDir(appFilesDir);
        File zshDataDir = new File(zshRoot, "share/zsh");
        File zshTerminfo = new File(zshRoot, "share/terminfo");
        File homeTerminfo = new File(userHome, ".terminfo");

        String tmpPath = runtimeTmp.getAbsolutePath();
        String homePath = userHome.getAbsolutePath();
        String gradleUserHomePath = gradleUserHome.getAbsolutePath();
        String javaProgramHomePath = javaProgramHome.getAbsolutePath();

        ToolchainSettingsManager.ToolchainSettings settings = ToolchainSettingsManager.getInstance().load(appFilesDir);

        String jvmSysProps = "-Djava.io.tmpdir=" + tmpPath
                + " -Duser.home=" + homePath
                + " -Djava.util.prefs.userRoot=" + javaProgramHomePath
                + " -Dorg.gradle.user.home=" + gradleUserHomePath;

        String gradleOpts = settings.formatMemoryJvmFlags()
                + " -Dorg.gradle.daemon=" + settings.gradleDaemonEnabled
                + " -Dorg.gradle.parallel=" + settings.gradleParallelEnabled
                + " -Dorg.gradle.caching=" + settings.gradleBuildCacheEnabled
                + " -Dfile.encoding=UTF-8 " + jvmSysProps;

        Map<String, String> env = new LinkedHashMap<>();
        env.put("FILES_DIR", appFilesDir.getAbsolutePath());
        env.put("HOME", homePath);
        env.put("USER_HOME", homePath);
        env.put("PROGRAMS_HOME_ROOT", programsRoot.getAbsolutePath());
        env.put("ZDOTDIR", zshProgramHome.getAbsolutePath());
        env.put("CURL_HOME", curlProgramHome.getAbsolutePath());
        env.put("JAVA_USER_HOME", javaProgramHomePath);
        env.put("TMPDIR", tmpPath);
        env.put("TMP", tmpPath);
        env.put("TEMP", tmpPath);
        env.put("TEMPDIR", tmpPath);
        env.put("ZSH_ROOT", zshRoot.getAbsolutePath());
        env.put("ZSH_BUNDLE_ROOT", zshRoot.getAbsolutePath());
        env.put("ZSH_DATA_DIR", zshDataDir.getAbsolutePath());
        env.put("PREFIX", zshRoot.getAbsolutePath());
        env.put("TERMINFO", zshTerminfo.getAbsolutePath());
        env.put("TERMINFO_DIRS", zshTerminfo.getAbsolutePath() + ":" + homeTerminfo.getAbsolutePath());
        env.put("TERM", "xterm-256color");
        env.put("COLORTERM", "truecolor");
        env.put("LANG", "en_US.UTF-8");
        env.put("JAVA_HOME", javaHome.getAbsolutePath());
        env.put("JDK_HOME", javaHome.getAbsolutePath());
        env.put("GRADLE_HOME", gradleHome.getAbsolutePath());
        env.put("GRADLE_USER_HOME", gradleUserHomePath);
        env.put("GRADLE_OPTS", gradleOpts);
        env.put("JAVA_OPTS", jvmSysProps);
        env.put("SDKMANAGER_OPTS", jvmSysProps);
        env.put("JAVA_TOOL_OPTIONS", jvmSysProps);
        env.put("ANDROID_HOME", androidSdkDir.getAbsolutePath());
        env.put("ANDROID_SDK_ROOT", androidSdkDir.getAbsolutePath());
        env.put("ANDROID_USER_HOME", androidUserHome.getAbsolutePath());
        env.put("PATH", buildCentralPath(appFilesDir));
        env.put("LD_LIBRARY_PATH", buildCentralLdLibraryPath(appFilesDir));
        File nativeDir = nativeLibraryDirectory;
        if (nativeDir != null) {
            env.put("LD_PRELOAD", new File(nativeDir, REALEXE_LIBRARY_NAME).getAbsolutePath());
        }

        if (customOverrides != null && !customOverrides.isEmpty()) {
            for (Map.Entry<String, String> entry : customOverrides.entrySet()) {
                String key = entry.getKey();
                String val = entry.getValue();
                if (key == null || val == null) continue;
                if ("PATH".equals(key)) {
                    env.put("PATH", mergeWithCentralPath(appFilesDir, val));
                } else if ("LD_LIBRARY_PATH".equals(key)) {
                    env.put("LD_LIBRARY_PATH", mergeWithCentralLdLibraryPath(appFilesDir, val));
                } else {
                    env.put(key, val);
                }
            }
        }

        // Enforce temp & program home invariants and scrub stale Termux paths
        RuntimeTempManager.applyRuntimeTempEnvironment(env, appFilesDir);
        RuntimeTempManager.applyProcessHomeEnvironment(env, appFilesDir);

        return env;
    }

    /**
     * Creates a pre-configured ProcessBuilder with centralized environment variables,
     * <files_dir>/.temp, <files_dir>/home/.programs/*, and central PATH.
     */
    public static ProcessBuilder create(File workingDir, String... command) {
        return create(workingDir, null, Arrays.asList(command));
    }

    /**
     * Creates a pre-configured ProcessBuilder with centralized environment variables,
     * <files_dir>/.temp, <files_dir>/home/.programs/*, and central PATH.
     */
    public static ProcessBuilder create(File workingDir, List<String> command) {
        return create(workingDir, null, command);
    }

    /**
     * Creates a pre-configured ProcessBuilder with centralized environment variables
     * and optional custom environment overrides.
     */
    public static ProcessBuilder create(File workingDir, Map<String, String> customEnv, String... command) {
        return create(workingDir, customEnv, Arrays.asList(command));
    }

    /**
     * Creates a pre-configured ProcessBuilder with centralized environment variables
     * and optional custom environment overrides.
     */
    public static ProcessBuilder create(File workingDir, Map<String, String> customEnv, List<String> command) {
        ProcessBuilder pb = new ProcessBuilder(command);
        configure(pb, workingDir, customEnv);
        return pb;
    }

    /**
     * Configures an existing ProcessBuilder instance with working directory, centralized
     * environment variables, <files_dir>/.temp, <files_dir>/home/.programs/*, and central PATH.
     */
    public static ProcessBuilder configure(ProcessBuilder pb, File workingDir, Map<String, String> customEnv) {
        if (pb == null) return null;
        File effectiveDir = (workingDir != null && workingDir.exists())
                ? workingDir
                : RuntimeTempManager.resolveAppFilesDir(workingDir);
        if (effectiveDir != null && effectiveDir.exists()) {
            pb.directory(effectiveDir);
        }

        Map<String, String> pbEnv = pb.environment();
        Map<String, String> mergedOverrides = new LinkedHashMap<>();
        if (pbEnv != null && !pbEnv.isEmpty()) {
            mergedOverrides.putAll(pbEnv);
        }
        if (customEnv != null && !customEnv.isEmpty()) {
            mergedOverrides.putAll(customEnv);
        }

        Map<String, String> centralEnv = buildCentralEnvironment(effectiveDir, mergedOverrides);
        if (pbEnv != null) {
            pbEnv.putAll(centralEnv);
        }
        return pb;
    }

    /**
     * Starts a process using the centralized ProcessBuilder, with automatic /system/bin/linker64
     * fallback if SELinux W^X restrictions block direct binary execution.
     */
    public static Process startWithLinkerFallback(
            File workingDir,
            Map<String, String> customEnv,
            String... command
    ) throws IOException {
        try {
            ProcessBuilder pb = create(workingDir, customEnv, command);
            return pb.start();
        } catch (IOException e) {
            String msg = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
            if (msg.contains("permission denied") || msg.contains("error=13") || msg.contains("eacces")) {
                File linker64 = new File("/system/bin/linker64");
                if (linker64.exists() && linker64.canExecute() && command.length > 0 && !"/system/bin/linker64".equals(command[0])) {
                    String[] linkerCmd = new String[command.length + 1];
                    linkerCmd[0] = "/system/bin/linker64";
                    System.arraycopy(command, 0, linkerCmd, 1, command.length);
                    ProcessBuilder lpb = create(workingDir, customEnv, linkerCmd);
                    return lpb.start();
                }
            }
            throw e;
        }
    }
}
