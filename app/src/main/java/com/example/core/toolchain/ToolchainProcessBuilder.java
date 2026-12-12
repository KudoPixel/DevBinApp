package com.example.core.toolchain;

import android.os.Build;
import android.os.Process;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Creates the process environment for application-owned native tools. */
public final class ToolchainProcessBuilder {
    public static final String TOOLS_DIR_NAME = "tools";
    public static final String GRADLE_REL_PATH = "gradle/gradle-9.8.2";
    public static final String ANDROID_SDK_DIR_NAME = "android-sdk";
    private static volatile File nativeLibraryDirectory;

    private ToolchainProcessBuilder() {}

    public static void initializeNativeLibraryDirectory(String directory) {
        nativeLibraryDirectory = directory == null || directory.isEmpty() ? null : new File(directory);
    }

    public static String runtimeAbi() {
        String[] abis = Process.is64Bit() ? Build.SUPPORTED_64_BIT_ABIS : Build.SUPPORTED_32_BIT_ABIS;
        if (abis == null || abis.length == 0) throw new IllegalStateException("Unsupported process ABI");
        return abis[0];
    }

    public static String linkerPath() {
        return Process.is64Bit() ? "/system/bin/linker64" : "/system/bin/linker";
    }

    public static File luminaRoot(File filesOrAnyDir) {
        return new File(RuntimeTempManager.resolveAppFilesDir(filesOrAnyDir), "lumina");
    }

    public static File resolveJavaHomeDir(File filesDir) {
        return new File(luminaRoot(filesDir), "lib/jvm/java-25-openjdk");
    }

    public static File resolveAapt2Dir(File filesDir) { return new File(luminaRoot(filesDir), "bin"); }

    public static List<String> getCentralPathEntries(File filesOrAnyDir) {
        File files = RuntimeTempManager.resolveAppFilesDir(filesOrAnyDir);
        File tools = new File(files, TOOLS_DIR_NAME);
        File sdk = new File(tools, ANDROID_SDK_DIR_NAME);
        return Arrays.asList(new File(luminaRoot(files), "bin").getAbsolutePath(),
                new File(files, "bin").getAbsolutePath(),
                new File(tools, GRADLE_REL_PATH + "/bin").getAbsolutePath(),
                new File(sdk, "cmdline-tools/latest/bin").getAbsolutePath(),
                new File(sdk, "platform-tools").getAbsolutePath(),
                new File(sdk, "build-tools/36.0.0").getAbsolutePath(), "/system/bin");
    }

    public static String buildCentralPath(File filesOrAnyDir) {
        return String.join(":", getCentralPathEntries(filesOrAnyDir));
    }

    public static Map<String, String> buildCentralEnvironment(File filesOrAnyDir) {
        return buildCentralEnvironment(filesOrAnyDir, null);
    }

    public static Map<String, String> buildCentralEnvironment(File filesOrAnyDir, Map<String, String> overrides) {
        File files = RuntimeTempManager.resolveAppFilesDir(filesOrAnyDir);
        String home = RuntimeTempManager.ensureProcessHome(files).getAbsolutePath();
        String tmp = RuntimeTempManager.ensureRuntimeTempDir(files).getAbsolutePath();
        Map<String, String> env = new LinkedHashMap<>();
        env.put("HOME", home);
        env.put("TMPDIR", tmp);
        env.put("PATH", buildCentralPath(files));
        env.put("LUMINA_ROOT", luminaRoot(files).getAbsolutePath());
        File nativeDir = nativeLibraryDirectory;
        if (nativeDir != null) env.put("LD_PRELOAD", new File(nativeDir, "librealexe.so").getAbsolutePath());
        env.put("JAVA_HOME", resolveJavaHomeDir(files).getAbsolutePath());
        env.put("ANDROID_HOME", new File(new File(files, TOOLS_DIR_NAME), ANDROID_SDK_DIR_NAME).getAbsolutePath());
        String jvm = "-Djava.io.tmpdir=" + tmp + " -Duser.home=" + home;
        env.put("JAVA_TOOL_OPTIONS", jvm);
        ToolchainSettingsManager.ToolchainSettings settings = ToolchainSettingsManager.getInstance().load(files);
        env.put("GRADLE_OPTS", settings.formatMemoryJvmFlags()
                + " -Dorg.gradle.daemon=" + settings.gradleDaemonEnabled
                + " -Dorg.gradle.parallel=" + settings.gradleParallelEnabled
                + " -Dorg.gradle.caching=" + settings.gradleBuildCacheEnabled
                + " -Dfile.encoding=UTF-8");
        if (overrides != null) env.putAll(overrides);
        return env;
    }

    public static ProcessBuilder create(File cwd, String... command) {
        return create(cwd, null, Arrays.asList(command));
    }

    public static ProcessBuilder create(File cwd, List<String> command) {
        return create(cwd, null, command);
    }

    public static ProcessBuilder create(File cwd, Map<String, String> env, String... command) {
        return create(cwd, env, Arrays.asList(command));
    }

    public static ProcessBuilder create(File cwd, Map<String, String> env, List<String> command) {
        return configure(new ProcessBuilder(new ArrayList<>(command)), cwd, env);
    }

    public static ProcessBuilder configure(ProcessBuilder pb, File cwd, Map<String, String> overrides) {
        if (pb == null) return null;
        File files = RuntimeTempManager.resolveAppFilesDir(cwd);
        pb.directory(cwd != null && cwd.isDirectory() ? cwd : files);
        Map<String, String> env = pb.environment();
        env.remove("LD_LIBRARY_PATH");
        env.remove("LD_PRELOAD");
        for (String key : Arrays.asList("GRADLE_HOME", "GRADLE_USER_HOME", "ANDROID_USER_HOME",
                "ANDROID_SDK_ROOT", "ANDROID_SDK_HOME", "ANDROID_PREFS_ROOT", "ZDOTDIR",
                "CURL_HOME", "GIT_HOME", "ZSH_ROOT", "ZSH_BUNDLE_ROOT", "ZSH_DATA_DIR",
                "PROGRAMS_HOME_ROOT", "JAVA_USER_HOME", "PREFIX", "TERMINFO", "TERMINFO_DIRS")) {
            env.remove(key);
        }
        env.putAll(buildCentralEnvironment(files, overrides));
        pb.command(linkerCommand(files, pb.command(), env.get("PATH"), pb.directory()));
        return pb;
    }

    /** Resolve a Lumina ELF executable and invoke it through its architecture's Android linker. */
    public static List<String> linkerCommand(File filesDir, List<String> command, String path, File cwd) {
        if (command.isEmpty()) return command;
        String name = command.get(0);
        File executable = null;
        if (name.contains("/")) {
            executable = new File(name);
            if (!executable.isAbsolute()) executable = new File(cwd, name);
        } else if (path != null) {
            for (String dir : path.split(":")) {
                File candidate = new File(dir, name);
                if (candidate.isFile()) { executable = candidate; break; }
            }
        }
        if (executable == null) return command;
        try {
            File resolved = executable.getCanonicalFile();
            if (!resolved.getPath().startsWith(luminaRoot(filesDir).getCanonicalPath() + File.separator)) return command;
            try (FileInputStream in = new FileInputStream(resolved)) {
                if (in.read() != 0x7f || in.read() != 'E' || in.read() != 'L' || in.read() != 'F') return command;
            }
            List<String> actual = new ArrayList<>();
            actual.add(linkerPath());
            actual.add(executable.getAbsolutePath());
            actual.addAll(command.subList(1, command.size()));
            return actual;
        } catch (IOException e) {
            return command;
        }
    }

}
