package com.example.core.toolchain;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

/**
 * Centralized persistent configuration manager for Gradle Build Settings and Java JVM Memory allocation.
 * Persists user-configured settings to <files_dir>/home/.programs/devbin_settings.properties and
 * exposes them to ToolchainProcessBuilder, GradleToolchainManager, and the IDE Settings UI.
 */
public final class ToolchainSettingsManager {

    public static final String SETTINGS_FILE_NAME = "devbin_settings.properties";

    public static final boolean DEFAULT_GRADLE_DAEMON = false;
    public static final boolean DEFAULT_GRADLE_BUILD_CACHE = false;
    public static final boolean DEFAULT_GRADLE_CONFIG_CACHE = false;
    public static final boolean DEFAULT_GRADLE_PARALLEL = false;
    public static final boolean DEFAULT_GRADLE_OFFLINE = false;
    public static final boolean DEFAULT_GRADLE_STACKTRACE = false;

    public static final int DEFAULT_JAVA_MAX_HEAP_MB = 512;
    public static final int MIN_JAVA_MAX_HEAP_MB = 256;
    public static final int MAX_JAVA_MAX_HEAP_MB = 2048;

    public static final int DEFAULT_JAVA_INITIAL_HEAP_MB = 64;
    public static final int MIN_JAVA_INITIAL_HEAP_MB = 64;
    public static final int MAX_JAVA_INITIAL_HEAP_MB = 512;

    public static final int DEFAULT_JAVA_METASPACE_MB = 256;
    public static final int MIN_JAVA_METASPACE_MB = 128;
    public static final int MAX_JAVA_METASPACE_MB = 768;

    public static final class ToolchainSettings {
        public final boolean gradleDaemonEnabled;
        public final boolean gradleBuildCacheEnabled;
        public final boolean gradleConfigCacheEnabled;
        public final boolean gradleParallelEnabled;
        public final boolean gradleOfflineMode;
        public final boolean gradleStacktraceEnabled;
        public final int javaMaxHeapMb;
        public final int javaInitialHeapMb;
        public final int javaMetaspaceMb;

        public ToolchainSettings(
                boolean gradleDaemonEnabled,
                boolean gradleBuildCacheEnabled,
                boolean gradleConfigCacheEnabled,
                boolean gradleParallelEnabled,
                boolean gradleOfflineMode,
                boolean gradleStacktraceEnabled,
                int javaMaxHeapMb,
                int javaInitialHeapMb,
                int javaMetaspaceMb
        ) {
            this.gradleDaemonEnabled = gradleDaemonEnabled;
            this.gradleBuildCacheEnabled = gradleBuildCacheEnabled;
            this.gradleConfigCacheEnabled = gradleConfigCacheEnabled;
            this.gradleParallelEnabled = gradleParallelEnabled;
            this.gradleOfflineMode = gradleOfflineMode;
            this.gradleStacktraceEnabled = gradleStacktraceEnabled;
            int clampedMax = clamp(javaMaxHeapMb, MIN_JAVA_MAX_HEAP_MB, MAX_JAVA_MAX_HEAP_MB);
            int clampedInit = clamp(javaInitialHeapMb, MIN_JAVA_INITIAL_HEAP_MB, Math.min(MAX_JAVA_INITIAL_HEAP_MB, clampedMax));
            int clampedMeta = clamp(javaMetaspaceMb, MIN_JAVA_METASPACE_MB, MAX_JAVA_METASPACE_MB);
            this.javaMaxHeapMb = clampedMax;
            this.javaInitialHeapMb = clampedInit;
            this.javaMetaspaceMb = clampedMeta;
        }

        public static ToolchainSettings defaults() {
            return new ToolchainSettings(
                    DEFAULT_GRADLE_DAEMON,
                    DEFAULT_GRADLE_BUILD_CACHE,
                    DEFAULT_GRADLE_CONFIG_CACHE,
                    DEFAULT_GRADLE_PARALLEL,
                    DEFAULT_GRADLE_OFFLINE,
                    DEFAULT_GRADLE_STACKTRACE,
                    DEFAULT_JAVA_MAX_HEAP_MB,
                    DEFAULT_JAVA_INITIAL_HEAP_MB,
                    DEFAULT_JAVA_METASPACE_MB
            );
        }

        public String formatMemoryJvmFlags() {
            return "-Xmx" + javaMaxHeapMb + "m -Xms" + javaInitialHeapMb + "m";
        }

        public String formatFullMemoryJvmFlags() {
            return "-Xmx" + javaMaxHeapMb + "m -Xms" + javaInitialHeapMb + "m -XX:MaxMetaspaceSize=" + javaMetaspaceMb + "m";
        }

        private static int clamp(int val, int min, int max) {
            return Math.max(min, Math.min(max, val));
        }
    }

    private static final ToolchainSettingsManager INSTANCE = new ToolchainSettingsManager();

    private volatile ToolchainSettings cachedSettings = ToolchainSettings.defaults();
    private volatile String cachedSettingsPath = "";

    private ToolchainSettingsManager() {
    }

    public static ToolchainSettingsManager getInstance() {
        return INSTANCE;
    }

    public File resolveSettingsFile(File filesOrAnyDir) {
        File appFilesDir = RuntimeTempManager.resolveAppFilesDir(filesOrAnyDir);
        File programsDir = new File(new File(appFilesDir, "home"), RuntimeTempManager.PROGRAMS_HOME_DIR_NAME);
        return new File(programsDir, SETTINGS_FILE_NAME);
    }

    public synchronized ToolchainSettings load(File filesOrAnyDir) {
        File settingsFile = resolveSettingsFile(filesOrAnyDir);
        if (settingsFile == null || !settingsFile.exists() || !settingsFile.isFile()) {
            return cachedSettings != null ? cachedSettings : ToolchainSettings.defaults();
        }
        String absPath = settingsFile.getAbsolutePath();
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(settingsFile)) {
            props.load(fis);
            ToolchainSettings loaded = new ToolchainSettings(
                    Boolean.parseBoolean(props.getProperty("gradle.daemon", Boolean.toString(DEFAULT_GRADLE_DAEMON))),
                    Boolean.parseBoolean(props.getProperty("gradle.buildCache", Boolean.toString(DEFAULT_GRADLE_BUILD_CACHE))),
                    Boolean.parseBoolean(props.getProperty("gradle.configCache", Boolean.toString(DEFAULT_GRADLE_CONFIG_CACHE))),
                    Boolean.parseBoolean(props.getProperty("gradle.parallel", Boolean.toString(DEFAULT_GRADLE_PARALLEL))),
                    Boolean.parseBoolean(props.getProperty("gradle.offline", Boolean.toString(DEFAULT_GRADLE_OFFLINE))),
                    Boolean.parseBoolean(props.getProperty("gradle.stacktrace", Boolean.toString(DEFAULT_GRADLE_STACKTRACE))),
                    parseIntSafe(props.getProperty("java.maxHeapMb"), DEFAULT_JAVA_MAX_HEAP_MB),
                    parseIntSafe(props.getProperty("java.initialHeapMb"), DEFAULT_JAVA_INITIAL_HEAP_MB),
                    parseIntSafe(props.getProperty("java.metaspaceMb"), DEFAULT_JAVA_METASPACE_MB)
            );
            cachedSettings = loaded;
            cachedSettingsPath = absPath;
            return loaded;
        } catch (Exception e) {
            return cachedSettings != null ? cachedSettings : ToolchainSettings.defaults();
        }
    }

    public synchronized void save(File filesOrAnyDir, ToolchainSettings settings) {
        if (settings == null) return;
        cachedSettings = settings;
        try {
            File programsRoot = RuntimeTempManager.ensureProgramsHomeRoot(filesOrAnyDir);
            File settingsFile = new File(programsRoot, SETTINGS_FILE_NAME);
            Properties props = new Properties();
            props.setProperty("gradle.daemon", Boolean.toString(settings.gradleDaemonEnabled));
            props.setProperty("gradle.buildCache", Boolean.toString(settings.gradleBuildCacheEnabled));
            props.setProperty("gradle.configCache", Boolean.toString(settings.gradleConfigCacheEnabled));
            props.setProperty("gradle.parallel", Boolean.toString(settings.gradleParallelEnabled));
            props.setProperty("gradle.offline", Boolean.toString(settings.gradleOfflineMode));
            props.setProperty("gradle.stacktrace", Boolean.toString(settings.gradleStacktraceEnabled));
            props.setProperty("java.maxHeapMb", Integer.toString(settings.javaMaxHeapMb));
            props.setProperty("java.initialHeapMb", Integer.toString(settings.javaInitialHeapMb));
            props.setProperty("java.metaspaceMb", Integer.toString(settings.javaMetaspaceMb));

            try (FileOutputStream fos = new FileOutputStream(settingsFile)) {
                props.store(fos, "DevBin Toolchain & JVM Settings");
                fos.flush();
            }
            cachedSettingsPath = settingsFile.getAbsolutePath();
        } catch (Exception ignored) {
        }
    }

    private static int parseIntSafe(String raw, int fallback) {
        if (raw == null || raw.trim().isEmpty()) return fallback;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
