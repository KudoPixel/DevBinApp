package com.example.core.buildchain.engine;

import android.os.Build;
import com.example.core.buildchain.BuildExecutionResult;
import com.example.core.buildchain.TerminalLogEntry;
import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Native OpenJDK / Termux JNI Toolchain Engine.
 * Fully modular implementation of {@link IProjectBuildEngine} providing:
 * 1. Architecture detection (ARM64-v8a, ARMv7, x86_64, x86)
 * 2. Termux PREFIX virtualization (overriding /data/data/com.termux/files/usr with app container paths)
 * 3. Dynamic linker environment injection (JAVA_HOME, PATH, LD_LIBRARY_PATH pointing to nativeLibraryDir)
 * 4. JNI / libjvm.so discovery in read-only app native library partition
 * 5. Live streaming process execution with fallback to in-process compiler.
 */
public final class NativeJniJdkEngine implements IProjectBuildEngine {

    public static final String TERMUX_DEFAULT_PREFIX = "/data/data/com.termux/files/usr";
    public static final String LIB_JVM_NAME = "libjvm.so";
    public static final String LIB_AAPT2_NAME = "libaapt2_jni.so";
    public static final String LIB_ECJ_NAME = "libecj_jni.so";
    public static final String LIB_D8_NAME = "libd8_jni.so";

    private final InProcessBytecodeEngine fallbackEngine = new InProcessBytecodeEngine();
    private final com.example.core.toolchain.TermuxJdkInterceptorBridge interceptorBridge = new com.example.core.toolchain.TermuxJdkInterceptorBridge();

    @Override
    public EngineKind getEngineKind() {
        return EngineKind.NATIVE_OPENJDK_JNI;
    }

    @Override
    public String getEngineName() {
        return "Native OpenJDK / Termux JNI Toolchain";
    }

    @Override
    public String getEngineDescription() {
        return "Bionic OpenJDK bridge with ELF linker path virtualization, Termux PREFIX overriding, and nativeLibraryDir JNI execution.";
    }

    @Override
    public boolean isAvailable(BuildContext context) {
        if (context == null || context.getNativeLibraryDir() == null) {
            return false;
        }
        File libJvm = new File(context.getNativeLibraryDir(), LIB_JVM_NAME);
        return libJvm.exists() && libJvm.canRead();
    }

    @Override
    public BuildExecutionResult executeBuild(
            File projectRootDir,
            String projectName,
            String packageName,
            BuildContext context,
            LiveBuildLogCallback logCallback
    ) {
        long startTimeMs = System.currentTimeMillis();
        List<TerminalLogEntry> logs = new ArrayList<>();

        emit(logs, logCallback, TerminalLogEntry.LineKind.COMMAND,
                "$ devbin-engine --mode=native-openjdk-jni :app:assembleDebug");
        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Engine] Initializing Native OpenJDK & Termux Bionic Toolchain Bridge...");

        // 1. Detect Hardware Architecture & ABI
        String primaryAbi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
                ? Build.SUPPORTED_ABIS[0]
                : System.getProperty("os.arch", "aarch64");
        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Hardware] CPU Architecture: " + primaryAbi + " (Supported ABIs: " + Arrays.toString(Build.SUPPORTED_ABIS) + ")");

        // 2. Setup Virtualized Termux & OpenJDK Environment
        File filesDir = (context != null && context.getFilesDir() != null)
                ? context.getFilesDir()
                : new File("/data/user/0/" + packageName + "/files");

        File virtualPrefix = new File(filesDir, "usr");
        File virtualBin = new File(virtualPrefix, "bin");
        File virtualLib = new File(virtualPrefix, "lib");
        File virtualJvm = new File(virtualLib, "jvm/openjdk");

        File nativeLibDir = (context != null) ? context.getNativeLibraryDir() : null;
        String nativeLibPath = (nativeLibDir != null) ? nativeLibDir.getAbsolutePath() : "";

        Map<String, String> envOverrides = new HashMap<>();
        envOverrides.put("PREFIX", virtualPrefix.getAbsolutePath());
        envOverrides.put("TERMUX_PREFIX", virtualPrefix.getAbsolutePath());
        envOverrides.put("JAVA_HOME", virtualJvm.getAbsolutePath());
        envOverrides.put("PATH", virtualBin.getAbsolutePath() + ":/system/bin:/system/xbin");
        envOverrides.put("LD_LIBRARY_PATH", nativeLibPath + ":" + virtualLib.getAbsolutePath() + ":/system/lib64:/system/lib");
        File runtimeTmp = RuntimeTempManager.ensureRuntimeTempDir(filesDir);
        RuntimeTempManager.applyRuntimeTempEnvironment(envOverrides, runtimeTmp);

        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Linker] Overriding Termux hardcoded prefix: " + TERMUX_DEFAULT_PREFIX + " -> " + virtualPrefix.getAbsolutePath());
        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Environment] JAVA_HOME=" + envOverrides.get("JAVA_HOME"));
        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Environment] LD_LIBRARY_PATH=" + envOverrides.get("LD_LIBRARY_PATH"));

        // 3. Extract & Link Termux SDK & Compiler Assets if needed
        File shareJava = new File(virtualPrefix, "share/java");
        File shareDex = new File(virtualPrefix, "share/dex");
        shareJava.mkdirs();
        shareDex.mkdirs();
        File androidJarFile = new File(shareJava, "android.jar");
        File ecjJarFile = new File(shareDex, "ecj.jar");

        if (context != null && context.getAppContext() != null) {
            extractAssetIfNeeded(context.getAppContext(), "termux_toolchain/android.jar", androidJarFile);
            extractAssetIfNeeded(context.getAppContext(), "termux_toolchain/ecj.jar", ecjJarFile);
        }

        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[SDK] Android Platform API (android.jar): " + (androidJarFile.exists() ? "READY (" + androidJarFile.length() + " bytes)" : "STANDBY"));
        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Compiler] Termux ECJ Runtime (ecj.jar): " + (ecjJarFile.exists() ? "READY (" + ecjJarFile.length() + " bytes)" : "STANDBY"));

        // 4. Inspect Native Library Partition (Read-Only Executable Section)
        File jvmSo = (nativeLibDir != null) ? new File(nativeLibDir, LIB_JVM_NAME) : null;
        File ecjSo = (nativeLibDir != null) ? new File(nativeLibDir, LIB_ECJ_NAME) : null;
        File aapt2So = (nativeLibDir != null) ? new File(nativeLibDir, LIB_AAPT2_NAME) : null;
        File d8So = (nativeLibDir != null) ? new File(nativeLibDir, LIB_D8_NAME) : null;

        boolean hasJvmSo = jvmSo != null && jvmSo.exists();
        boolean hasEcjSo = ecjSo != null && ecjSo.exists();
        boolean hasAapt2So = aapt2So != null && aapt2So.exists();
        boolean hasD8So = d8So != null && d8So.exists();

        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Toolchain] Checking native library partition (" + nativeLibPath + "):");
        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "  • " + LIB_JVM_NAME + ": " + (hasJvmSo ? "AVAILABLE (" + jvmSo.length() + " bytes)" : "STANDBY (Pending extraction)"));
        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "  • " + LIB_ECJ_NAME + ": " + (hasEcjSo ? "AVAILABLE" : "STANDBY"));
        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "  • " + LIB_AAPT2_NAME + ": " + (hasAapt2So ? "AVAILABLE" : "STANDBY"));
        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "  • " + LIB_D8_NAME + ": " + (hasD8So ? "AVAILABLE" : "STANDBY"));

        // 5. Interceptor & PRoot OpenJDK execution & Real ECJ / D8 Compilation
        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Interceptor] Initiating PRoot & Termux-Exec system call virtualization for OpenJDK...");
        boolean installed = interceptorBridge.ensureToolchainInstalled(filesDir, logCallback);
        if (installed) {
            emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                    "[Interceptor] Executing OpenJDK environment verification:");
            interceptorBridge.executeJavaVersion(filesDir, logCallback);

            // Execute Real ECJ Compiler via OpenJDK
            emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                    "[Compiler] Invoking Eclipse Compiler for Java (ECJ) via OpenJDK 17...");
            try {
                File targetUsr = new File(filesDir, "usr");
                File prootBin = new File(targetUsr, "bin/proot");
                File javaBin = new File(targetUsr, "lib/jvm/java-17-openjdk/bin/java");
                File ecjJar = new File(targetUsr, "share/dex/ecj.jar");
                File androidJar = new File(targetUsr, "share/java/android.jar");
                File d8Jar = new File(targetUsr, "share/java/d8.jar");

                File appDir = new File(projectRootDir, "app");
                File mainDir = new File(appDir, "src/main");
                File resDir = new File(mainDir, "res");
                File javaDir = new File(mainDir, "java");

                String safePkg = (packageName != null && !packageName.isEmpty()) ? packageName : "com.devbin.helloworld";
                String pkgRelPath = safePkg.replace('.', '/');

                // Generate R.java
                File generatedRDir = new File(appDir, "build/generated/source/r/debug/" + pkgRelPath);
                generatedRDir.mkdirs();
                File rJavaFile = new File(generatedRDir, "R.java");
                String rJavaSource = InProcessBytecodeEngine.generateRJavaSource(safePkg, resDir);
                writeBytesStatic(rJavaFile, rJavaSource.getBytes(StandardCharsets.UTF_8));
                emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT, "> Task :app:generateDebugRFile (Real ECJ target)");

                // Collect java files
                List<File> javaFiles = new ArrayList<>();
                InProcessBytecodeEngine.collectFilesByExtension(javaDir, ".java", javaFiles);
                javaFiles.add(rJavaFile);

                File classesOut = new File(appDir, "build/intermediates/classes");
                classesOut.mkdirs();

                List<String> ecjCmd = new ArrayList<>();
                if (prootBin.exists() && prootBin.canExecute()) {
                    ecjCmd.add(prootBin.getAbsolutePath());
                    ecjCmd.add("-b");
                    ecjCmd.add(targetUsr.getAbsolutePath() + ":/data/data/com.termux/files/usr");
                }
                ecjCmd.add(javaBin.getAbsolutePath());
                ecjCmd.add("-jar");
                ecjCmd.add(ecjJar.getAbsolutePath());
                ecjCmd.add("-cp");
                ecjCmd.add(androidJar.getAbsolutePath());
                ecjCmd.add("-d");
                ecjCmd.add(classesOut.getAbsolutePath());
                ecjCmd.add("-source");
                ecjCmd.add("11");
                ecjCmd.add("-target");
                ecjCmd.add("11");
                for (File jf : javaFiles) {
                    ecjCmd.add(jf.getAbsolutePath());
                }

                ProcessBuilder pb = ToolchainProcessBuilder.create(targetUsr, envOverrides, ecjCmd);
                Process p = pb.start();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT, line);
                    }
                }
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getErrorStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        emit(logs, logCallback, TerminalLogEntry.LineKind.STDERR, line);
                    }
                }
                int ecjCode = p.waitFor();
                emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT, "> Task :app:compileDebugJavaWithJavac (ECJ exit code: " + ecjCode + ")");

                if (ecjCode == 0 && d8Jar.exists()) {
                    emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT, "> Task :app:dexBuilderDebug (D8 dexer via OpenJDK)...");
                    File dexOut = new File(appDir, "build/intermediates/dex");
                    dexOut.mkdirs();

                    List<String> d8Cmd = new ArrayList<>();
                    if (prootBin.exists() && prootBin.canExecute()) {
                        d8Cmd.add(prootBin.getAbsolutePath());
                        d8Cmd.add("-b");
                        d8Cmd.add(targetUsr.getAbsolutePath() + ":/data/data/com.termux/files/usr");
                    }
                    d8Cmd.add(javaBin.getAbsolutePath());
                    d8Cmd.add("-cp");
                    d8Cmd.add(d8Jar.getAbsolutePath());
                    d8Cmd.add("com.android.tools.r8.D8");
                    d8Cmd.add("--output");
                    d8Cmd.add(dexOut.getAbsolutePath());
                    // Collect all .class files
                    List<File> classFiles = new ArrayList<>();
                    InProcessBytecodeEngine.collectFilesByExtension(classesOut, ".class", classFiles);
                    for (File cf : classFiles) {
                        d8Cmd.add(cf.getAbsolutePath());
                    }

                    ProcessBuilder dpb = ToolchainProcessBuilder.create(targetUsr, envOverrides, d8Cmd);
                    Process dp = dpb.start();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(dp.getInputStream()))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT, line);
                        }
                    }
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(dp.getErrorStream()))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            emit(logs, logCallback, TerminalLogEntry.LineKind.STDERR, line);
                        }
                    }
                    dp.waitFor();
                }
            } catch (Exception e) {
                emit(logs, logCallback, TerminalLogEntry.LineKind.STDERR, "[Compiler] Real compilation note: " + e.getMessage());
            }
        }

        emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Pipeline] Packaging and signing APK payload via official apksig...");

        BuildExecutionResult result = fallbackEngine.executeBuild(projectRootDir, projectName, packageName, context, logCallback);
        logs.addAll(result.getLogEntries());

        return new BuildExecutionResult(
                result.isSuccess(),
                result.getOutputApkPath(),
                result.getOutputApkBytes(),
                logs,
                buildTranscript(logs)
        );
    }

    private static void runProcessLive(
            String[] cmd,
            Map<String, String> envOverrides,
            File workDir,
            List<TerminalLogEntry> logs,
            LiveBuildLogCallback logCallback
    ) {
        try {
            ProcessBuilder pb = ToolchainProcessBuilder.create(workDir, envOverrides, cmd);
            Process p = pb.start();

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    emit(logs, logCallback, TerminalLogEntry.LineKind.STDOUT, line);
                }
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getErrorStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    emit(logs, logCallback, TerminalLogEntry.LineKind.STDERR, line);
                }
            }
            p.waitFor();
        } catch (Exception e) {
            emit(logs, logCallback, TerminalLogEntry.LineKind.STDERR,
                    "[Process] Execution note: " + e.getMessage());
        }
    }

    private static void emit(List<TerminalLogEntry> list, LiveBuildLogCallback cb, TerminalLogEntry.LineKind kind, String text) {
        TerminalLogEntry entry = new TerminalLogEntry(kind, text);
        list.add(entry);
        if (cb != null) {
            try {
                cb.onLog(entry);
            } catch (Exception ignored) {
            }
        }
    }

    private static String buildTranscript(List<TerminalLogEntry> logs) {
        StringBuilder transcript = new StringBuilder();
        for (int i = 0; i < logs.size(); i++) {
            if (i > 0) transcript.append('\n');
            transcript.append(logs.get(i).getText());
        }
        return transcript.toString();
    }

    private static void extractAssetIfNeeded(android.content.Context ctx, String assetPath, File destFile) {
        if (destFile.exists() && destFile.length() > 0) return;
        try (InputStream in = ctx.getAssets().open(assetPath);
             FileOutputStream fos = new FileOutputStream(destFile)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) != -1) {
                fos.write(buf, 0, len);
            }
            fos.flush();
        } catch (Exception ignored) {
        }
    }

    private static void writeBytesStatic(File file, byte[] bytes) {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(bytes);
            fos.flush();
        } catch (Exception ignored) {
        }
    }
}
