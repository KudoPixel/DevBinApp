package com.example.core.toolchain;

import java.io.File;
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
 * 3. PATH and LD_LIBRARY_PATH are managed from a single central source of truth.
 * 4. All global environment variables and JVM system property flags are automatically injected.
 */
import com.example.core.toolchain.packages.ToolchainPackageManager;
import com.example.core.toolchain.packages.LuminaPackageManager;

public final class ToolchainProcessBuilder {

    public static final String TOOLS_DIR_NAME = "tools";
    public static final String CURL_DIR_NAME = ToolchainPackageManager.TOOL_CURL;
    public static final String GIT_DIR_NAME = ToolchainPackageManager.TOOL_GIT;
    public static final String ZSH_DIR_NAME = ToolchainPackageManager.TOOL_ZSH;
    public static final String OPENJDK25_REL_PATH = ToolchainPackageManager.TOOL_OPENJDK;
    public static final String GRADLE_REL_PATH = "gradle/gradle-9.8.2";
    public static final String ANDROID_SDK_DIR_NAME = "android-sdk";
    public static final String AAPT2_DIR_NAME = ToolchainPackageManager.TOOL_AAPT2;

    private ToolchainProcessBuilder() {
        // Utility class
    }

    /**
     * Resolves the OpenJDK home in the Lumina installation root.
     */
    public static File resolveJavaHomeDir(File appFilesDir) {
        return LuminaPackageManager.toolDirectory(appFilesDir, ToolchainPackageManager.TOOL_OPENJDK);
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
     * Resolves the Android build tools binary directory.
     */
    public static File resolveAapt2Dir(File appFilesDir) {
        return LuminaPackageManager.toolDirectory(appFilesDir, ToolchainPackageManager.TOOL_AAPT2);
    }

    /** Ordered executable search paths for the development toolchain. */
    public static List<String> getCentralPathEntries(File filesOrAnyDir) {
        File files = RuntimeTempManager.resolveAppFilesDir(filesOrAnyDir);
        File tools = new File(files, TOOLS_DIR_NAME);
        Set<String> paths = new LinkedHashSet<>();
        paths.add(new File(resolveJavaHomeDir(files), "bin").getAbsolutePath());
        paths.addAll(ToolchainPackageManager.getInstance().getResolvedPathEntries(files));
        paths.add(new File(tools, GRADLE_REL_PATH + "/bin").getAbsolutePath());
        paths.add(new File(tools, ANDROID_SDK_DIR_NAME + "/cmdline-tools/latest/bin").getAbsolutePath());
        paths.add("/system/bin");
        paths.add("/system/xbin");
        return new ArrayList<>(paths);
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
        File files = RuntimeTempManager.resolveAppFilesDir(filesOrAnyDir);
        Set<String> paths = new LinkedHashSet<>(ToolchainPackageManager.getInstance().getResolvedLibraryPathEntries(files));
        File jdk = resolveJavaHomeDir(files);
        paths.add(new File(jdk, "lib").getAbsolutePath());
        paths.add(new File(jdk, "lib/server").getAbsolutePath());
        return String.join(":", paths);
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
        File luminaRoot = LuminaPackageManager.root(appFilesDir);
        env.put("PREFIX", luminaRoot.getAbsolutePath());
        env.put("LUMINA_ROOT", luminaRoot.getAbsolutePath());
        File caBundle = new File(luminaRoot, "etc/ssl/certs/ca-certificates.crt");
        if (caBundle.isFile()) env.put("SSL_CERT_FILE", caBundle.getAbsolutePath());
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

}
