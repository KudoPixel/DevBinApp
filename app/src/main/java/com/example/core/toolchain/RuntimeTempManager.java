package com.example.core.toolchain;

import java.io.File;
import java.util.Map;

/** Application-owned home and temporary storage. */
public final class RuntimeTempManager {

    /**
     * Temporary directory name directly inside <files_dir> (NOT in cacheDir):
     * <files_dir>/.temp
     */
    public static final String RUNTIME_TMP_DIR_NAME = ".temp";
    public static final String LEGACY_RUNTIME_TMP_DIR_NAME = "runtime-tmp";

    public static final String STALE_TERMUX_TMP = "/data/data/com.termux/files/usr/tmp";
    public static final String STALE_TERMUX_HOME = "/data/data/com.termux/files/home";

    private static volatile File sRegisteredFilesDir;
    private static volatile File sRegisteredCacheDir;

    private RuntimeTempManager() {
        // Utility class
    }

    /**
     * Registers the application's authoritative filesDir from Android Context
     * and initializes <files_dir>/.temp, <files_dir>/home.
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

    public static synchronized File ensureGradleUserHome(File filesOrAnyDir) {
        File dir = new File(ensureProcessHome(filesOrAnyDir), ".gradle");
        dir.mkdirs();
        return dir;
    }

    public static synchronized File ensureAndroidUserHome(File filesOrAnyDir) {
        File dir = new File(ensureProcessHome(filesOrAnyDir), ".android");
        dir.mkdirs();
        return dir;
    }

    public static String getUserHomeJvmArg(File processHome) {
        File effectiveHome = (processHome != null) ? processHome : ensureProcessHome(null);
        if (!effectiveHome.exists()) {
            effectiveHome.mkdirs();
            setDirPermissions(effectiveHome);
        }
        return "-Duser.home=" + effectiveHome.getAbsolutePath();
    }

    public static void applyRuntimeTempEnvironment(Map<String, String> env, File filesOrAnyDir) {
        if (env != null) env.put("TMPDIR", ensureRuntimeTempDir(filesOrAnyDir).getAbsolutePath());
    }

    public static void applyProcessHomeEnvironment(Map<String, String> env, File filesOrAnyDir) {
        if (env != null) env.put("HOME", ensureProcessHome(filesOrAnyDir).getAbsolutePath());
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
            result = result
                    .replace(legacyFilesTmp, tmpPath)
                    .replace(legacyToolsCacheTmp, tmpPath);
        }
        if (home != null) {
            result = result.replace(STALE_TERMUX_HOME, home.getAbsolutePath());
        }
        return result;
    }
}
