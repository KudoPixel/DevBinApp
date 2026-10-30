package com.example.core.toolchain;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Centralized Manager for Application Temporary Directory (<files_dir>/.temp),
 * User Home Directory (<files_dir>/home), and Per-Program Home Directories
 * (<files_dir>/home/.programs/<program>).
 */
public final class RuntimeTempManager {

    /**
     * Temporary directory name directly inside <files_dir> (NOT in cacheDir):
     * <files_dir>/.temp
     */
    public static final String RUNTIME_TMP_DIR_NAME = ".temp";
    public static final String LEGACY_RUNTIME_TMP_DIR_NAME = "runtime-tmp";

    /**
     * Dot-prefixed container folder inside user's home directory (<files_dir>/home/.programs)
     * where each program's dedicated home directory is created.
     */
    public static final String PROGRAMS_HOME_DIR_NAME = ".programs";

    public static final String PROGRAM_GRADLE = "gradle";
    public static final String PROGRAM_ANDROID = "android";
    public static final String PROGRAM_JAVA = "java";
    public static final String PROGRAM_ZSH = "zsh";
    public static final String PROGRAM_CURL = "curl";
    public static final String PROGRAM_GIT = "git";
    public static final String PROGRAM_AAPT2 = "aapt2";

    public static final String STALE_TERMUX_TMP = "/data/data/com.termux/files/usr/tmp";
    public static final String STALE_TERMUX_HOME = "/data/data/com.termux/files/home";

    private static volatile File sRegisteredFilesDir;
    private static volatile File sRegisteredCacheDir;

    private RuntimeTempManager() {
        // Utility class
    }

    /**
     * Registers the application's authoritative filesDir from Android Context
     * and initializes <files_dir>/.temp, <files_dir>/home, and <files_dir>/home/.programs/*.
     */
    public static synchronized void initAppDirs(File filesDir, File cacheDir) {
        if (filesDir != null) {
            sRegisteredFilesDir = filesDir;
        }
        if (cacheDir != null) {
            sRegisteredCacheDir = cacheDir;
        }
        File baseDir = (filesDir != null) ? filesDir : cacheDir;
        if (baseDir != null) {
            ensureRuntimeTempDir(baseDir);
            ensureProcessHome(baseDir);
            ensureAllProgramHomes(baseDir);
        }
    }

    /**
     * Walks up from any directory inside the app's private storage to find the app's root data directory
     * (the parent of 'files' and 'cache').
     */
    public static File resolveAppDataRoot(File anyDir) {
        if (sRegisteredFilesDir != null && sRegisteredFilesDir.getParentFile() != null) {
            return sRegisteredFilesDir.getParentFile();
        }
        if (sRegisteredCacheDir != null && sRegisteredCacheDir.getParentFile() != null) {
            return sRegisteredCacheDir.getParentFile();
        }
        if (anyDir != null) {
            File current = anyDir.getAbsoluteFile();
            while (current != null) {
                String name = current.getName();
                File parent = current.getParentFile();
                if (("files".equals(name) || "cache".equals(name)) && parent != null) {
                    String parentPath = parent.getAbsolutePath();
                    if (!parentPath.contains("/files/") && !parentPath.endsWith("/files")) {
                        return parent;
                    }
                }
                current = parent;
            }
            if ("files".equals(anyDir.getName()) || "cache".equals(anyDir.getName())) {
                if (anyDir.getParentFile() != null) {
                    return anyDir.getParentFile();
                }
            }
        }
        return null;
    }

    public static File resolveAppFilesDir(File anyDir) {
        if (sRegisteredFilesDir != null) {
            if (!sRegisteredFilesDir.exists()) {
                sRegisteredFilesDir.mkdirs();
            }
            return sRegisteredFilesDir;
        }
        File root = resolveAppDataRoot(anyDir);
        if (root != null) {
            File files = new File(root, "files");
            if (!files.exists()) {
                files.mkdirs();
            }
            return files;
        }
        if (anyDir != null) {
            if ("cache".equals(anyDir.getName()) && anyDir.getParentFile() != null) {
                File files = new File(anyDir.getParentFile(), "files");
                files.mkdirs();
                return files;
            }
            return anyDir;
        }
        File fallback = new File("/data/local/tmp/devbin-files");
        fallback.mkdirs();
        return fallback;
    }

    public static File resolveAppCacheDir(File anyDir) {
        if (sRegisteredCacheDir != null) {
            if (!sRegisteredCacheDir.exists()) {
                sRegisteredCacheDir.mkdirs();
            }
            return sRegisteredCacheDir;
        }
        File root = resolveAppDataRoot(anyDir);
        if (root != null) {
            File cache = new File(root, "cache");
            if (!cache.exists()) {
                cache.mkdirs();
            }
            return cache;
        }
        return resolveAppFilesDir(anyDir);
    }

    /**
     * Resolves and ensures the existence and writability of the runtime temporary directory
     * at <files_dir>/.temp (never in cacheDir).
     */
    public static synchronized File ensureRuntimeTempDir(File filesOrAnyDir) {
        File appFilesDir = resolveAppFilesDir(filesOrAnyDir);
        if (appFilesDir == null) {
            File fallback = new File("/data/local/tmp/.temp");
            if (!fallback.exists()) {
                fallback.mkdirs();
            }
            setDirPermissions(fallback);
            return fallback;
        }

        if (!appFilesDir.exists()) {
            appFilesDir.mkdirs();
        }
        setDirPermissions(appFilesDir);

        File tempDir = new File(appFilesDir, RUNTIME_TMP_DIR_NAME);
        if (!tempDir.exists()) {
            tempDir.mkdirs();
        }
        setDirPermissions(tempDir);
        return tempDir;
    }

    public static void setDirPermissions(File dir) {
        if (dir != null && dir.exists()) {
            dir.setReadable(true, false);
            dir.setWritable(true, false);
            dir.setExecutable(true, false);
        }
    }

    /**
     * Formats the JVM startup argument to configure java.io.tmpdir=<files_dir>/.temp.
     */
    public static String getJavaIoTmpdirJvmArg(File runtimeTmp) {
        File effectiveTmp = (runtimeTmp != null) ? runtimeTmp : ensureRuntimeTempDir(null);
        if (!effectiveTmp.exists()) {
            effectiveTmp.mkdirs();
            setDirPermissions(effectiveTmp);
        }
        return "-Djava.io.tmpdir=" + effectiveTmp.getAbsolutePath();
    }

    /**
     * Resolves and ensures the application's unified user home directory (<files_dir>/home).
     */
    public static synchronized File ensureProcessHome(File filesOrAnyDir) {
        File appFiles = resolveAppFilesDir(filesOrAnyDir);
        File home = new File(appFiles, "home");
        if (!home.exists()) {
            home.mkdirs();
        }
        setDirPermissions(home);
        return home;
    }

    /**
     * Resolves and ensures the dot-prefixed container directory inside user's home (<files_dir>/home/.programs)
     * where each program's dedicated home directory resides.
     */
    public static synchronized File ensureProgramsHomeRoot(File filesOrAnyDir) {
        File userHome = ensureProcessHome(filesOrAnyDir);
        File programsRoot = new File(userHome, PROGRAMS_HOME_DIR_NAME);
        if (!programsRoot.exists()) {
            programsRoot.mkdirs();
        }
        setDirPermissions(programsRoot);
        return programsRoot;
    }

    /**
     * Resolves and ensures a specific program's home directory inside <files_dir>/home/.programs/<programName>.
     */
    public static synchronized File ensureProgramHome(File filesOrAnyDir, String programName) {
        File programsRoot = ensureProgramsHomeRoot(filesOrAnyDir);
        String safeName = (programName != null && !programName.trim().isEmpty())
                ? programName.trim()
                : "default";
        File programHome = new File(programsRoot, safeName);
        if (!programHome.exists()) {
            programHome.mkdirs();
        }
        setDirPermissions(programHome);
        return programHome;
    }

    /**
     * Ensures all standard toolchain program home directories exist inside <files_dir>/home/.programs/.
     */
    public static synchronized void ensureAllProgramHomes(File filesOrAnyDir) {
        ensureProgramHome(filesOrAnyDir, PROGRAM_GRADLE);
        ensureProgramHome(filesOrAnyDir, PROGRAM_ANDROID);
        ensureProgramHome(filesOrAnyDir, PROGRAM_JAVA);
        ensureProgramHome(filesOrAnyDir, PROGRAM_ZSH);
        ensureProgramHome(filesOrAnyDir, PROGRAM_CURL);
        ensureProgramHome(filesOrAnyDir, PROGRAM_GIT);
        ensureProgramHome(filesOrAnyDir, PROGRAM_AAPT2);
    }

    /**
     * Returns Gradle's program home directory: <files_dir>/home/.programs/gradle
     */
    public static synchronized File ensureGradleUserHome(File filesOrAnyDir) {
        return ensureProgramHome(filesOrAnyDir, PROGRAM_GRADLE);
    }

    /**
     * Returns Android tools' program home directory: <files_dir>/home/.programs/android
     */
    public static synchronized File ensureAndroidUserHome(File filesOrAnyDir) {
        return ensureProgramHome(filesOrAnyDir, PROGRAM_ANDROID);
    }

    /**
     * Returns Java's program home directory: <files_dir>/home/.programs/java
     */
    public static synchronized File ensureJavaProgramHome(File filesOrAnyDir) {
        return ensureProgramHome(filesOrAnyDir, PROGRAM_JAVA);
    }

    /**
     * Returns Zsh's program home directory: <files_dir>/home/.programs/zsh
     */
    public static synchronized File ensureZshProgramHome(File filesOrAnyDir) {
        return ensureProgramHome(filesOrAnyDir, PROGRAM_ZSH);
    }

    /**
     * Returns curl's program home directory: <files_dir>/home/.programs/curl
     */
    public static synchronized File ensureCurlProgramHome(File filesOrAnyDir) {
        return ensureProgramHome(filesOrAnyDir, PROGRAM_CURL);
    }

    /**
     * Returns git's program home directory: <files_dir>/home/.programs/git
     */
    public static synchronized File ensureGitProgramHome(File filesOrAnyDir) {
        return ensureProgramHome(filesOrAnyDir, PROGRAM_GIT);
    }

    public static String getUserHomeJvmArg(File processHome) {
        File effectiveHome = (processHome != null) ? processHome : ensureProcessHome(null);
        if (!effectiveHome.exists()) {
            effectiveHome.mkdirs();
            setDirPermissions(effectiveHome);
        }
        return "-Duser.home=" + effectiveHome.getAbsolutePath();
    }

    /**
     * Applies TMPDIR, TMP, TEMP, and TEMPDIR environment variables pointing to <files_dir>/.temp
     * and scrubs any inherited stale Termux or legacy cache/runtime-tmp temporary paths.
     */
    public static void applyRuntimeTempEnvironment(Map<String, String> env, File runtimeTmpOrAnyDir) {
        if (env == null) {
            return;
        }
        File runtimeTmp = ensureRuntimeTempDir(runtimeTmpOrAnyDir);
        String tmpPath = runtimeTmp.getAbsolutePath();
        env.put("TMPDIR", tmpPath);
        env.put("TMP", tmpPath);
        env.put("TEMP", tmpPath);
        env.put("TEMPDIR", tmpPath);

        File appFiles = resolveAppFilesDir(runtimeTmpOrAnyDir);
        File appRoot = resolveAppDataRoot(appFiles);
        String legacyCacheTmp = (appRoot != null)
                ? new File(new File(appRoot, "cache"), LEGACY_RUNTIME_TMP_DIR_NAME).getAbsolutePath()
                : null;
        String legacyFilesTmp = (appFiles != null)
                ? new File(appFiles, LEGACY_RUNTIME_TMP_DIR_NAME).getAbsolutePath()
                : null;

        Map<String, String> snapshot = new HashMap<>(env);
        for (Map.Entry<String, String> entry : snapshot.entrySet()) {
            String val = entry.getValue();
            if (val != null) {
                String cleaned = val.replace(STALE_TERMUX_TMP, tmpPath);
                if (legacyCacheTmp != null) {
                    cleaned = cleaned.replace(legacyCacheTmp, tmpPath);
                }
                if (legacyFilesTmp != null) {
                    cleaned = cleaned.replace(legacyFilesTmp, tmpPath);
                }
                if (!cleaned.equals(val)) {
                    env.put(entry.getKey(), cleaned);
                }
            }
        }
    }

    /**
     * Applies user home (<files_dir>/home) and per-program home (<files_dir>/home/.programs/*)
     * environment variables.
     */
    public static void applyProcessHomeEnvironment(Map<String, String> env, File filesOrAnyDir) {
        if (env == null) return;
        File appFiles = resolveAppFilesDir(filesOrAnyDir);
        File processHome = ensureProcessHome(appFiles);
        File programsRoot = ensureProgramsHomeRoot(appFiles);
        File gradleUserHome = ensureGradleUserHome(appFiles);
        File androidUserHome = ensureAndroidUserHome(appFiles);
        File javaProgramHome = ensureJavaProgramHome(appFiles);
        File zshProgramHome = ensureZshProgramHome(appFiles);
        File curlProgramHome = ensureCurlProgramHome(appFiles);
        File runtimeTmp = ensureRuntimeTempDir(appFiles);
        File androidSdk = new File(new File(appFiles, "tools"), "android-sdk");
        File zshRoot = ToolchainProcessBuilder.resolveZshRootDir(appFiles);
        File zshDataDir = new File(zshRoot, "share/zsh");

        String homePath = processHome.getAbsolutePath();
        String tmpPath = runtimeTmp.getAbsolutePath();

        env.put("FILES_DIR", appFiles.getAbsolutePath());
        env.put("HOME", homePath);
        env.put("USER_HOME", homePath);
        env.put("PROGRAMS_HOME_ROOT", programsRoot.getAbsolutePath());
        env.put("GRADLE_USER_HOME", gradleUserHome.getAbsolutePath());
        env.put("ANDROID_USER_HOME", androidUserHome.getAbsolutePath());
        env.remove("ANDROID_PREFS_ROOT");
        env.remove("ANDROID_SDK_HOME");
        env.put("JAVA_USER_HOME", javaProgramHome.getAbsolutePath());
        env.put("ZDOTDIR", zshProgramHome.getAbsolutePath());
        env.put("ZSH_ROOT", zshRoot.getAbsolutePath());
        env.put("ZSH_BUNDLE_ROOT", zshRoot.getAbsolutePath());
        env.put("ZSH_DATA_DIR", zshDataDir.getAbsolutePath());
        env.put("CURL_HOME", curlProgramHome.getAbsolutePath());
        env.put("ANDROID_HOME", androidSdk.getAbsolutePath());
        env.put("ANDROID_SDK_ROOT", androidSdk.getAbsolutePath());

        // Scrub any inherited environment variables pointing to stale Termux home or legacy gradle-home
        String legacyGradleHome = new File(appFiles, "gradle-home").getAbsolutePath();
        Map<String, String> snapshot = new HashMap<>(env);
        for (Map.Entry<String, String> entry : snapshot.entrySet()) {
            String val = entry.getValue();
            if (val != null) {
                String cleaned = val
                        .replace(STALE_TERMUX_HOME, homePath)
                        .replace(legacyGradleHome, gradleUserHome.getAbsolutePath());
                if (!cleaned.equals(val)) {
                    env.put(entry.getKey(), cleaned);
                }
            }
        }

        // Inject JAVA_TOOL_OPTIONS so every JVM and forked child JVM uses <files_dir>/.temp and program homes
        String requiredJvmToolOpts = "-Djava.io.tmpdir=" + tmpPath
                + " -Duser.home=" + homePath
                + " -Djava.util.prefs.userRoot=" + javaProgramHome.getAbsolutePath()
                + " -Dorg.gradle.user.home=" + gradleUserHome.getAbsolutePath();
        env.put("JAVA_TOOL_OPTIONS", requiredJvmToolOpts);

        try {
            System.setProperty("user.home", homePath);
            System.setProperty("java.io.tmpdir", tmpPath);
            System.setProperty("java.util.prefs.userRoot", javaProgramHome.getAbsolutePath());
            System.clearProperty("ANDROID_PREFS_ROOT");
            System.clearProperty("ANDROID_SDK_HOME");
        } catch (Exception ignored) {
        }
    }

    /**
     * Delegates ProcessBuilder environment & PATH configuration to the central ToolchainProcessBuilder.
     */
    public static void sanitizeProcessBuilder(ProcessBuilder pb, File filesOrAnyDir) {
        ToolchainProcessBuilder.configure(pb, pb != null ? pb.directory() : filesOrAnyDir, null);
    }

    /**
     * Sanitizes any text string (e.g. commands, scripts, gradle.properties) that contains stale
     * Termux tmp/home paths or legacy cache/runtime-tmp / gradle-home paths.
     */
    public static String sanitizeText(String text, File filesOrAnyDir) {
        if (text == null) return null;
        File appFiles = resolveAppFilesDir(filesOrAnyDir);
        File runtimeTmp = ensureRuntimeTempDir(appFiles);
        File home = ensureProcessHome(appFiles);
        File gradleUserHome = ensureGradleUserHome(appFiles);
        File appRoot = resolveAppDataRoot(appFiles);

        String tmpPath = runtimeTmp.getAbsolutePath();
        String result = text.replace(STALE_TERMUX_TMP, tmpPath);
        if (appRoot != null) {
            String legacyCacheTmp = new File(new File(appRoot, "cache"), LEGACY_RUNTIME_TMP_DIR_NAME).getAbsolutePath();
            result = result.replace(legacyCacheTmp, tmpPath);
        }
        if (appFiles != null) {
            String legacyFilesTmp = new File(appFiles, LEGACY_RUNTIME_TMP_DIR_NAME).getAbsolutePath();
            String legacyToolsCacheTmp = new File(new File(new File(appFiles, "tools"), "cache"), LEGACY_RUNTIME_TMP_DIR_NAME).getAbsolutePath();
            String legacyGradleHome = new File(appFiles, "gradle-home").getAbsolutePath();
            result = result
                    .replace(legacyFilesTmp, tmpPath)
                    .replace(legacyToolsCacheTmp, tmpPath)
                    .replace(legacyGradleHome, gradleUserHome.getAbsolutePath());
        }
        if (home != null) {
            result = result.replace(STALE_TERMUX_HOME, home.getAbsolutePath());
        }
        return result;
    }
}
