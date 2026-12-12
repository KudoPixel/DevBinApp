package com.example.core.toolchain.android;

import com.example.core.buildchain.TerminalLogEntry;
import com.example.core.buildchain.engine.LiveBuildLogCallback;
import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import com.example.core.toolchain.gradle.GradleToolchainManager;
import com.example.core.toolchain.openjdk25.OpenJdk25ToolchainManager;
import com.example.core.toolchain.packages.InstalledPackageRecord;
import com.example.core.toolchain.packages.ToolchainPackageManager;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Manages Android SDK command-line tools, sdkmanager, package installation,
 * custom AAPT2 for ARM64 Android, smoke test project creation, and APK build verification.
 */
public final class AndroidSdkAndAapt2Manager {

    private static AndroidSdkAndAapt2Manager sInstance;

    private AndroidSdkAndAapt2Manager() {}

    public static synchronized AndroidSdkAndAapt2Manager getInstance() {
        if (sInstance == null) {
            sInstance = new AndroidSdkAndAapt2Manager();
        }
        return sInstance;
    }

    public File getAndroidSdkDir(File filesDir) {
        return new File(new File(filesDir, "tools"), "android-sdk");
    }

    public File getCmdLineToolsLatestDir(File filesDir) {
        return new File(new File(getAndroidSdkDir(filesDir), "cmdline-tools"), "latest");
    }

    public File getSdkManagerBin(File filesDir) {
        return new File(new File(getCmdLineToolsLatestDir(filesDir), "bin"), "sdkmanager");
    }

    public File getAapt2Dir(File filesDir) {
        return ToolchainProcessBuilder.resolveAapt2Dir(filesDir);
    }

    public File getAapt2Binary(File filesDir) {
        File dir = getAapt2Dir(filesDir);
        File bin = new File(dir, "aapt2");
        if (bin.exists()) return bin;
        return findFileRecursive(dir, "aapt2");
    }

    public File getSmokeTestProjectDir(File filesDir) {
        return new File(RuntimeTempManager.ensureRuntimeTempDir(filesDir), "apk-smoke-test");
    }

    private File findFileRecursive(File dir, String name) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return null;
        File[] children = dir.listFiles();
        if (children == null) return null;
        for (File child : children) {
            if (child.isDirectory()) {
                File found = findFileRecursive(child, name);
                if (found != null) return found;
            } else if (child.getName().equals(name)) {
                return child;
            }
        }
        return null;
    }

    private void log(LiveBuildLogCallback cb, TerminalLogEntry.LineKind kind, String msg) {
        if (cb != null) {
            cb.onLog(new TerminalLogEntry(kind, msg));
        }
    }

    public boolean isAndroidSdkInstalled(File filesDir) {
        File jar = new File(getAndroidSdkDir(filesDir), "platforms/android-36/android.jar");
        File sdkMgr = getSdkManagerBin(filesDir);
        return jar.exists() && sdkMgr.exists();
    }

    public boolean isAapt2Installed(File filesDir) {
        File bin = getAapt2Binary(filesDir);
        return bin != null && bin.exists() && bin.canExecute();
    }

    public File getDownloadsDir(File filesDir) {
        File dir = new File(new File(filesDir, "tools"), "downloads");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public boolean downloadAndExtractAndroidSdk(File filesDir, LiveBuildLogCallback logCallback) {
        File latestDir = getCmdLineToolsLatestDir(filesDir);
        if (latestDir.exists() && new File(latestDir, "bin/sdkmanager").exists()) {
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[SDK] Android SDK Command-line tools already present at " + latestDir.getAbsolutePath());
            return true;
        }

        String sdkZipUrl = "https://dl.google.com/android/repository/commandlinetools-linux-15859902_latest.zip";
        File downloadsDir = getDownloadsDir(filesDir);
        File tempZip = new File(downloadsDir, "commandlinetools.zip.download");
        long existingBytes = tempZip.exists() ? tempZip.length() : 0L;
        if (existingBytes > 0) {
            log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                    String.format("[SDK] Resuming Android SDK Command-line Tools download from %.1f MB...", existingBytes / (1024.0 * 1024.0)));
        } else {
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[SDK] Downloading Android SDK Command-line Tools from " + sdkZipUrl);
        }

        File runtimeTmp = RuntimeTempManager.ensureRuntimeTempDir(filesDir);

        try {
            boolean downloaded = downloadFileResumable(sdkZipUrl, tempZip, "[SDK]", logCallback);
            if (!downloaded || !tempZip.exists() || tempZip.length() < 1000000) {
                long savedMb = tempZip.exists() ? (tempZip.length() / (1024 * 1024)) : 0L;
                log(logCallback, TerminalLogEntry.LineKind.STDERR,
                        "[SDK] Download incomplete (" + savedMb + " MB saved). Tap download again to resume.");
                return false;
            }

            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[SDK] Extracting command-line tools...");
            File extractTemp = new File(runtimeTmp, "cmdline-extract");
            if (extractTemp.exists()) deleteRecursively(extractTemp);
            extractTemp.mkdirs();

            try {
                extractZipSafe(tempZip, extractTemp);
            } catch (Exception extractErr) {
                log(logCallback, TerminalLogEntry.LineKind.STDERR, "[SDK] Corrupted ZIP archive detected (" + extractErr.getMessage() + "). Resetting download file.");
                tempZip.delete();
                File sizeMeta = new File(downloadsDir, tempZip.getName() + ".size");
                if (sizeMeta.exists()) sizeMeta.delete();
                deleteRecursively(extractTemp);
                return false;
            }

            File sourceCmdlineTools = new File(extractTemp, "cmdline-tools");
            if (!sourceCmdlineTools.exists()) {
                sourceCmdlineTools = extractTemp;
            }

            if (latestDir.exists()) deleteRecursively(latestDir);
            latestDir.getParentFile().mkdirs();

            boolean moved = sourceCmdlineTools.renameTo(latestDir);
            if (!moved) {
                copyDirectory(sourceCmdlineTools, latestDir);
                deleteRecursively(sourceCmdlineTools);
            }

            File sdkManagerBin = getSdkManagerBin(filesDir);
            if (sdkManagerBin.exists()) {
                sdkManagerBin.setExecutable(true, false);
                setExecutableRecursive(latestDir);
                log(logCallback, TerminalLogEntry.LineKind.SUCCESS, "[SDK] Command-line tools successfully installed at " + latestDir.getAbsolutePath());
                tempZip.delete();
                File sizeMeta = new File(downloadsDir, tempZip.getName() + ".size");
                if (sizeMeta.exists()) sizeMeta.delete();
                return true;
            } else {
                log(logCallback, TerminalLogEntry.LineKind.STDERR, "[SDK] sdkmanager binary not found after extraction.");
                return false;
            }

        } catch (Exception e) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "[SDK] Exception during SDK download/extraction: " + e.getMessage());
            return false;
        }
    }

    public boolean installSdkPackages(File filesDir, LiveBuildLogCallback logCallback) {
        File sdkDir = getAndroidSdkDir(filesDir);
        File sdkManagerBin = getSdkManagerBin(filesDir);

        if (!sdkManagerBin.exists()) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "[SDK] sdkmanager not found. Cannot install packages.");
            return false;
        }

        OpenJdk25ToolchainManager jdkManager = OpenJdk25ToolchainManager.getInstance();
        if (!jdkManager.isJdkInstalled(filesDir)) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "[SDK] OpenJDK 25 required to run sdkmanager.");
            return false;
        }

        File javaHome = jdkManager.getJavaHome(filesDir);

        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[SDK] Accepting licenses & installing sdk packages (platforms;android-36, platform-tools, build-tools;36.0.0)...");

        Map<String, String> env = ToolchainProcessBuilder.buildCentralEnvironment(filesDir);

        try {
            File licenseAcceptor = new File(sdkDir, "licenses");
            licenseAcceptor.mkdirs();
            File licFile = new File(licenseAcceptor, "android-sdk-license");
            if (!licFile.exists()) {
                writeFile(licFile, "8933bac16ef7dada8f03dad3055998188151240c\n24333f8a63b6825ea9c5514f83c2829b004d1fee\n");
            }
        } catch (Exception ignored) {}

        List<String> shellCmd = new ArrayList<>();
        shellCmd.add("/system/bin/sh");
        shellCmd.add(sdkManagerBin.getAbsolutePath());
        shellCmd.add("--sdk_root=" + sdkDir.getAbsolutePath());
        shellCmd.add("platforms;android-36");
        shellCmd.add("platform-tools");
        shellCmd.add("build-tools;36.0.0");

        GradleToolchainManager.ProcessOutput output = runProcessWithInput(shellCmd, sdkDir, env, logCallback, "y\ny\ny\ny\ny\n");
        File androidJar = new File(sdkDir, "platforms/android-36/android.jar");
        boolean success = output.exitCode == 0 || androidJar.exists();
        if (success) {
            log(logCallback, TerminalLogEntry.LineKind.SUCCESS, "[SDK] Android SDK packages successfully installed/verified. android.jar exists=" + androidJar.exists());
        } else {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "[SDK] sdkmanager package installation exited with code " + output.exitCode);
        }
        return success;
    }

    public boolean downloadAndExtractAapt2(File filesDir, LiveBuildLogCallback logCallback) {
        File aapt2Bin = getAapt2Binary(filesDir);
        if (aapt2Bin != null && aapt2Bin.exists() && aapt2Bin.canExecute()) {
            log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[AAPT2] Custom AAPT2 already present at " + aapt2Bin.getAbsolutePath());
            return true;
        }

        try {
            InstalledPackageRecord record = ToolchainPackageManager.getInstance().installPackage(
                    filesDir,
                    ToolchainPackageManager.TOOL_AAPT2,
                    msg -> log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[AAPT2] " + msg)
            );

            File aapt2Dir = getAapt2Dir(filesDir);
            aapt2Bin = getAapt2Binary(filesDir);
            if (aapt2Bin != null && aapt2Bin.exists()) {
                aapt2Bin.setExecutable(true, true);

                List<String> versionCmd = Arrays.asList(aapt2Bin.getAbsolutePath(), "version");
                GradleToolchainManager.ProcessOutput versionOut = runProcess(versionCmd, aapt2Dir, new HashMap<>(), logCallback);
                if (versionOut.exitCode != 0) {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR, "[AAPT2] Version check failed: " + versionOut.stderr);
                    return false;
                }
                log(logCallback, TerminalLogEntry.LineKind.SUCCESS,
                        "[AAPT2] " + record.getName() + " v" + record.getVersion()
                                + " verified! Output: " + versionOut.stdout.trim());
                return true;
            } else {
                log(logCallback, TerminalLogEntry.LineKind.STDERR, "[AAPT2] aapt2 binary not found after extraction.");
                return false;
            }
        } catch (Exception e) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "[AAPT2] Exception during AAPT2 download/extraction: " + e.getMessage());
            return false;
        }
    }

    public synchronized boolean uninstallAndroidSdk(File filesDir, LiveBuildLogCallback logCallback) {
        File sdkDir = getAndroidSdkDir(filesDir);
        if (sdkDir.exists()) {
            deleteRecursively(sdkDir);
        }
        File downloadsDir = getDownloadsDir(filesDir);
        File tempZip = new File(downloadsDir, "commandlinetools.zip.download");
        File sizeMeta = new File(downloadsDir, "commandlinetools.zip.download.size");
        if (tempZip.exists()) tempZip.delete();
        if (sizeMeta.exists()) sizeMeta.delete();
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[SDK] Uninstalled Android SDK from " + sdkDir.getAbsolutePath());
        return !isAndroidSdkInstalled(filesDir);
    }

    public synchronized boolean uninstallAapt2(File filesDir, LiveBuildLogCallback logCallback) {
        File aapt2Dir = getAapt2Dir(filesDir);
        if (!ToolchainPackageManager.getInstance().uninstallPackage(filesDir, ToolchainPackageManager.TOOL_AAPT2)) return false;
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[AAPT2] Uninstalled AAPT2 from " + aapt2Dir.getAbsolutePath());
        return !isAapt2Installed(filesDir);
    }

    public boolean createSmokeTestProject(File filesDir, File aapt2Bin, LiveBuildLogCallback logCallback) {
        File projectDir = getSmokeTestProjectDir(filesDir);
        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[SmokeTest] Creating smoke test Android project at " + projectDir.getAbsolutePath());
        deleteRecursively(projectDir);
        projectDir.mkdirs();

        try {
            // settings.gradle
            File settingsFile = new File(projectDir, "settings.gradle");
            String settingsContent = 
                "pluginManagement {\n" +
                "    repositories {\n" +
                "        google()\n" +
                "        mavenCentral()\n" +
                "        gradlePluginPortal()\n" +
                "    }\n" +
                "}\n" +
                "dependencyResolutionManagement {\n" +
                "    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)\n" +
                "    repositories {\n" +
                "        google()\n" +
                "        mavenCentral()\n" +
                "    }\n" +
                "}\n" +
                "rootProject.name = 'AaptSmokeTest'\n" +
                "include ':app'\n";
            writeFile(settingsFile, settingsContent);

            // build.gradle (root)
            File rootBuildFile = new File(projectDir, "build.gradle");
            String rootBuildContent = 
                "plugins {\n" +
                "    id 'com.android.application' version '8.7.0' apply false\n" +
                "}\n";
            writeFile(rootBuildFile, rootBuildContent);

            // gradle.properties
            File gradleProps = new File(projectDir, "gradle.properties");
            File runtimeTmp = RuntimeTempManager.ensureRuntimeTempDir(filesDir);
            File processHome = RuntimeTempManager.ensureProcessHome(filesDir);
            String propsContent = "org.gradle.daemon=false\n"
                    + "org.gradle.parallel=false\n"
                    + "org.gradle.jvmargs=-Xmx512m -Xms64m -XX:MaxMetaspaceSize=256m -Dfile.encoding=UTF-8"
                    + " -Djava.io.tmpdir=" + runtimeTmp.getAbsolutePath()
                    + " -Duser.home=" + processHome.getAbsolutePath() + "\n"
                    + "systemProp.java.io.tmpdir=" + runtimeTmp.getAbsolutePath() + "\n"
                    + "systemProp.user.home=" + processHome.getAbsolutePath() + "\n";
            if (aapt2Bin != null && aapt2Bin.exists()) {
                propsContent += "android.aapt2FromMavenOverride=" + aapt2Bin.getAbsolutePath() + "\n";
            }
            writeFile(gradleProps, propsContent);

            // app/build.gradle
            File appDir = new File(projectDir, "app");
            File appBuildFile = new File(appDir, "build.gradle");
            appDir.mkdirs();
            String appBuildContent = 
                "plugins {\n" +
                "    id 'com.android.application'\n" +
                "}\n" +
                "android {\n" +
                "    namespace 'com.example.smoke'\n" +
                "    compileSdk 36\n" +
                "    defaultConfig {\n" +
                "        applicationId 'com.example.smoke'\n" +
                "        minSdk 23\n" +
                "        targetSdk 36\n" +
                "        versionCode 1\n" +
                "        versionName '1.0'\n" +
                "    }\n" +
                "    compileOptions {\n" +
                "        sourceCompatibility JavaVersion.VERSION_17\n" +
                "        targetCompatibility JavaVersion.VERSION_17\n" +
                "    }\n" +
                "}\n";
            writeFile(appBuildFile, appBuildContent);

            // AndroidManifest.xml
            File manifestFile = new File(appDir, "src/main/AndroidManifest.xml");
            manifestFile.getParentFile().mkdirs();
            String manifestContent = 
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
                "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n" +
                "    <application\n" +
                "        android:label=\"@string/app_name\"\n" +
                "        android:theme=\"@android:style/Theme.NoTitleBar\">\n" +
                "        <activity\n" +
                "            android:name=\".MainActivity\"\n" +
                "            android:exported=\"true\">\n" +
                "            <intent-filter>\n" +
                "                <action android:name=\"android.intent.action.MAIN\" />\n" +
                "                <category android:name=\"android.intent.category.LAUNCHER\" />\n" +
                "            </intent-filter>\n" +
                "        </activity>\n" +
                "    </application>\n" +
                "</manifest>\n";
            writeFile(manifestFile, manifestContent);

            // strings.xml
            File stringsFile = new File(appDir, "src/main/res/values/strings.xml");
            stringsFile.getParentFile().mkdirs();
            String stringsContent = 
                "<resources>\n" +
                "    <string name=\"app_name\">AaptSmokeTest</string>\n" +
                "</resources>\n";
            writeFile(stringsFile, stringsContent);

            // MainActivity.java
            File javaFile = new File(appDir, "src/main/java/com/example/smoke/MainActivity.java");
            javaFile.getParentFile().mkdirs();
            String javaContent = 
                "package com.example.smoke;\n\n" +
                "import android.app.Activity;\n" +
                "import android.os.Bundle;\n" +
                "import android.widget.TextView;\n\n" +
                "public class MainActivity extends Activity {\n" +
                "    @Override\n" +
                "    protected void onCreate(Bundle savedInstanceState) {\n" +
                "        super.onCreate(savedInstanceState);\n" +
                "        TextView tv = new TextView(this);\n" +
                "        tv.setText(\"AAPT2 build test successful\");\n" +
                "        setContentView(tv);\n" +
                "    }\n" +
                "}\n";
            writeFile(javaFile, javaContent);

            log(logCallback, TerminalLogEntry.LineKind.SUCCESS, "[SmokeTest] Smoke test project successfully created.");
            return true;
        } catch (Exception e) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "[SmokeTest] Error creating smoke test project: " + e.getMessage());
            return false;
        }
    }

    public SmokeTestResult runSmokeTestBuild(File filesDir, LiveBuildLogCallback logCallback) {
        File projectDir = getSmokeTestProjectDir(filesDir);
        File aapt2Bin = getAapt2Binary(filesDir);
        if (!projectDir.exists()) {
            if (!createSmokeTestProject(filesDir, aapt2Bin, logCallback)) {
                return new SmokeTestResult(false, "Failed to create smoke test project", null);
            }
        }

        log(logCallback, TerminalLogEntry.LineKind.STDOUT, "[SmokeTest] Running gradle assembleDebug on smoke test project...");
        GradleToolchainManager gradleManager = GradleToolchainManager.getInstance();

        try {
            File localProps = new File(projectDir, "local.properties");
            writeFile(localProps, "sdk.dir=" + getAndroidSdkDir(filesDir).getAbsolutePath() + "\n");
        } catch (Exception ignored) {}

        List<String> args = Arrays.asList("assembleDebug", "--stacktrace", "--info");
        GradleToolchainManager.ProcessOutput output = gradleManager.executeGradleCommand(filesDir, projectDir, args, logCallback);

        File apkFile = new File(projectDir, "app/build/outputs/apk/debug/app-debug.apk");
        boolean success = output.exitCode == 0 && apkFile.exists() && apkFile.length() > 0;

        if (success) {
            log(logCallback, TerminalLogEntry.LineKind.SUCCESS, "[SmokeTest] SUCCESS! APK generated at " + apkFile.getAbsolutePath() + " (size: " + apkFile.length() + " bytes)");
            return new SmokeTestResult(true, "APK successfully built", apkFile);
        } else {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "[SmokeTest] Build failed or APK not found. Exit code: " + output.exitCode);
            return new SmokeTestResult(false, "Build failed", null);
        }
    }

    public static class SmokeTestResult {
        public final boolean success;
        public final String message;
        public final File apkFile;

        public SmokeTestResult(boolean success, String message, File apkFile) {
            this.success = success;
            this.message = message;
            this.apkFile = apkFile;
        }
    }

    private void writeFile(File file, String content) throws Exception {
        file.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        }
    }

    private boolean downloadFileResumable(String urlStr, File destFile, String tag, LiveBuildLogCallback logCallback) {
        File sizeMetaFile = new File(destFile.getParentFile(), destFile.getName() + ".size");
        long existingLength = destFile.exists() ? destFile.length() : 0L;
        long expectedTotalSize = readExpectedSize(sizeMetaFile);

        if (expectedTotalSize > 100000L && existingLength == expectedTotalSize) {
            log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                    String.format("%s Cached archive already complete (%.1f MB).", tag, existingLength / (1024.0 * 1024.0)));
            return true;
        } else if (expectedTotalSize > 0 && existingLength > expectedTotalSize) {
            destFile.delete();
            sizeMetaFile.delete();
            existingLength = 0L;
        }

        String currentUrl = urlStr;
        int redirectCount = 0;
        final int MAX_REDIRECTS = 10;

        while (redirectCount < MAX_REDIRECTS) {
            HttpURLConnection conn = null;
            try {
                existingLength = destFile.exists() ? destFile.length() : 0L;
                URL url = new URL(currentUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(25000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android; DevBin-IDE/AndroidSdkManager)");

                boolean resumeRequested = false;
                if (existingLength > 0) {
                    conn.setRequestProperty("Range", "bytes=" + existingLength + "-");
                    resumeRequested = true;
                }

                conn.connect();
                int responseCode = conn.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_MOVED_PERM
                        || responseCode == HttpURLConnection.HTTP_MOVED_TEMP
                        || responseCode == HttpURLConnection.HTTP_SEE_OTHER
                        || responseCode == 307
                        || responseCode == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location != null && !location.isEmpty()) {
                        if (!location.startsWith("http")) {
                            URL base = new URL(currentUrl);
                            location = new URL(base, location).toString();
                        }
                        currentUrl = location;
                        redirectCount++;
                        continue;
                    }
                }

                boolean append = false;
                long contentLength = conn.getContentLengthLong();
                long totalBytes;

                if (resumeRequested && responseCode == HttpURLConnection.HTTP_PARTIAL) {
                    append = true;
                    totalBytes = (contentLength > 0) ? (existingLength + contentLength) : expectedTotalSize;
                    if (totalBytes > 0) {
                        writeExpectedSize(sizeMetaFile, totalBytes);
                    }
                    log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                            String.format("%s Resuming download from %.1f MB (HTTP 206)...", tag, existingLength / (1024.0 * 1024.0)));
                } else if (responseCode == HttpURLConnection.HTTP_OK) {
                    append = false;
                    existingLength = 0L;
                    totalBytes = contentLength;
                    if (totalBytes > 0) {
                        writeExpectedSize(sizeMetaFile, totalBytes);
                    }
                } else if (responseCode == 416) {
                    if (existingLength > 100000L) {
                        log(logCallback, TerminalLogEntry.LineKind.STDOUT, tag + " File already completely downloaded (HTTP 416).");
                        return true;
                    }
                    destFile.delete();
                    sizeMetaFile.delete();
                    existingLength = 0L;
                    redirectCount++;
                    continue;
                } else {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR, tag + " HTTP error code: " + responseCode);
                    return false;
                }

                long downloaded = existingLength;
                long lastLogTime = System.currentTimeMillis();
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream out = new FileOutputStream(destFile, append)) {
                    byte[] buf = new byte[65536];
                    int len;
                    while ((len = in.read(buf)) != -1) {
                        out.write(buf, 0, len);
                        downloaded += len;
                        long now = System.currentTimeMillis();
                        if (now - lastLogTime > 1500) {
                            if (totalBytes > 0) {
                                int pct = (int) ((downloaded * 100) / totalBytes);
                                log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                                        String.format("%s Progress: %d%% (%.1f MB / %.1f MB)",
                                                tag, pct, downloaded / (1024.0 * 1024.0), totalBytes / (1024.0 * 1024.0)));
                            } else {
                                log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                                        String.format("%s Progress: %.1f MB received", tag, downloaded / (1024.0 * 1024.0)));
                            }
                            lastLogTime = now;
                        }
                    }
                    out.flush();
                }

                if (totalBytes > 0 && downloaded < totalBytes) {
                    log(logCallback, TerminalLogEntry.LineKind.STDERR,
                            String.format("%s Stream ended early at %.1f MB / %.1f MB. Partial file saved for resume.",
                                    tag, downloaded / (1024.0 * 1024.0), totalBytes / (1024.0 * 1024.0)));
                    return false;
                }

                log(logCallback, TerminalLogEntry.LineKind.STDOUT,
                        String.format("%s Download complete (%.1f MB).", tag, downloaded / (1024.0 * 1024.0)));
                return true;
            } catch (Exception e) {
                log(logCallback, TerminalLogEntry.LineKind.STDERR,
                        tag + " Download interrupted (" + e.getMessage() + "). Partial progress saved for resume.");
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

    private void extractZipSafe(File zipFile, File destDir) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)))) {
            ZipEntry entry;
            String canonicalDestDirPath = destDir.getCanonicalPath();
            while ((entry = zis.getNextEntry()) != null) {
                File f = new File(destDir, entry.getName());
                String canonicalPath = f.getCanonicalPath();
                if (!canonicalPath.startsWith(canonicalDestDirPath + File.separator) && !canonicalPath.equals(canonicalDestDirPath)) {
                    throw new java.io.IOException("Blocked zip-slip entry: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    f.mkdirs();
                } else {
                    f.getParentFile().mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(f)) {
                        byte[] buf = new byte[8192];
                        int len;
                        while ((len = zis.read(buf)) != -1) {
                            fos.write(buf, 0, len);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
    }

    private void setExecutableRecursive(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                setExecutableRecursive(child);
            } else {
                child.setExecutable(true, false);
            }
        }
    }

    private void copyDirectory(File source, File dest) throws Exception {
        if (source.isDirectory()) {
            if (!dest.exists()) {
                dest.mkdirs();
            }
            String[] list = source.list();
            if (list != null) {
                for (String file : list) {
                    copyDirectory(new File(source, file), new File(dest, file));
                }
            }
        } else {
            try (InputStream in = new FileInputStream(source);
                 FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buffer = new byte[8192];
                int length;
                while ((length = in.read(buffer)) > 0) {
                    out.write(buffer, 0, length);
                }
            }
        }
    }

    private static boolean deleteRecursively(File fileOrDir) {
        if (fileOrDir == null || !fileOrDir.exists()) return true;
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

    private GradleToolchainManager.ProcessOutput runProcess(List<String> cmd, File cwd, Map<String, String> env, LiveBuildLogCallback logCallback) {
        return runProcessWithInput(cmd, cwd, env, logCallback, null);
    }

    private GradleToolchainManager.ProcessOutput runProcessWithInput(List<String> cmd, File cwd, Map<String, String> env, LiveBuildLogCallback logCallback, String input) {
        try {
            ProcessBuilder pb = ToolchainProcessBuilder.create(cwd, env, cmd);
            pb.redirectErrorStream(true);

            Process process = pb.start();
            if (input != null && !input.isEmpty()) {
                try {
                    process.getOutputStream().write(input.getBytes(StandardCharsets.UTF_8));
                    process.getOutputStream().flush();
                    process.getOutputStream().close();
                } catch (Exception ignored) {}
            }

            StringBuilder stdout = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    stdout.append(line).append("\n");
                    log(logCallback, TerminalLogEntry.LineKind.STDOUT, line);
                }
            }
            int exitCode = process.waitFor();
            return new GradleToolchainManager.ProcessOutput(exitCode, stdout.toString(), "");
        } catch (Exception e) {
            log(logCallback, TerminalLogEntry.LineKind.STDERR, "[Process] Error executing command: " + e.getMessage());
            return new GradleToolchainManager.ProcessOutput(-1, "", e.getMessage());
        }
    }
}
