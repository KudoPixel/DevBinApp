package com.example;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Process;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import com.example.core.toolchain.android.AndroidSdkAndAapt2Manager;
import com.example.core.toolchain.gradle.GradleToolchainManager;
import com.example.core.toolchain.openjdk25.OpenJdk25ToolchainManager;
import com.example.core.toolchain.packages.LuminaPackageManager;
import com.example.core.toolchain.packages.ToolchainPackageManager;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class LuminaRuntimeTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final List<String> failures = new ArrayList<>();
    private File report;

    private void log(String message) {
        System.out.println(message);
        try (FileOutputStream output = new FileOutputStream(report, true)) {
            output.write((message + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private interface Task { void run() throws Exception; }

    private void step(String name, Task task) {
        log("\n=== " + name + " ===");
        try {
            task.run();
            log("PASS: " + name);
        } catch (Exception | AssertionError failure) {
            StringWriter details = new StringWriter();
            failure.printStackTrace(new PrintWriter(details));
            log("FAIL: " + name + "\n" + details);
            failures.add(name + ": " + failure.getMessage());
        }
    }

    private void check(File work, String command) throws Exception {
        log("$ " + command);
        File output = File.createTempFile("command-", ".log", context.getCacheDir());
        java.lang.Process child = null;
        try {
            child = ToolchainProcessBuilder.create(work, "/system/bin/sh", "-c", command)
                    .redirectErrorStream(true).redirectOutput(output).start();
            child.getOutputStream().close();
            if (!child.waitFor(120, TimeUnit.SECONDS)) throw new IOException("Command timeout");
            log("exit=" + child.exitValue());
            log(new String(java.nio.file.Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8));
            assertEquals("Command exit status: " + command, 0, child.exitValue());
        } finally {
            if (child != null && child.isAlive()) child.destroyForcibly();
            output.delete();
        }
    }

    @Test public void installAndRunPublishedToolchain() throws Exception {
        File files = context.getFilesDir();
        RuntimeTempManager.initAppDirs(files, context.getCacheDir());
        report = new File(files, "lumina-runtime.log");
        if (report.exists()) assertTrue(report.delete());
        log("uid=" + Process.myUid() + " abi=" + LuminaPackageManager.architecture()
                + " targetSdk=" + context.getApplicationInfo().targetSdkVersion);
        assertEquals(36, context.getApplicationInfo().targetSdkVersion);
        assertTrue((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0);
        assertEquals("x86_64", LuminaPackageManager.architecture());
        assertTrue(Process.myUid() >= 10000);

        File work = new File(files, "runtime-validation");
        assertTrue(work.isDirectory() || work.mkdirs());
        ToolchainPackageManager manager = ToolchainPackageManager.getInstance();
        OpenJdk25ToolchainManager jdk = OpenJdk25ToolchainManager.getInstance();
        GradleToolchainManager gradle = GradleToolchainManager.getInstance();
        AndroidSdkAndAapt2Manager sdk = AndroidSdkAndAapt2Manager.getInstance();

        step("Android SDK command-line tools installation", () ->
                assertTrue(sdk.downloadAndExtractAndroidSdk(files, entry -> log(entry.text))));
        step("OpenJDK package installation", () ->
                assertTrue(jdk.installOpenJdk25(files, null, entry -> log(entry.text))));
        step("Android build tools package installation", () ->
                manager.installPackage(files, ToolchainPackageManager.TOOL_AAPT2, this::log));
        step("Gradle distribution installation", () ->
                assertTrue(gradle.installGradle(files, null, entry -> log(entry.text))));

        Map<String, String> env = ToolchainProcessBuilder.buildCentralEnvironment(files);
        for (String key : Arrays.asList("PATH", "LD_LIBRARY_PATH", "JAVA_HOME", "GRADLE_HOME",
                "ANDROID_HOME", "ANDROID_SDK_ROOT", "LUMINA_ROOT")) log(key + "=" + env.get(key));

        step("Pacman version", () -> check(work, "pacman --version"));
        step("Java version", () -> check(work, "java -version"));
        step("Javac version", () -> check(work, "javac -version"));
        step("AAPT version", () -> check(work, "aapt version"));
        step("AAPT2 version", () -> check(work, "aapt2 version"));
        step("AIDL", () -> {
            try (FileOutputStream output = new FileOutputStream(new File(work, "IExample.aidl"))) {
                output.write("interface IExample { int value(); }\n".getBytes(StandardCharsets.UTF_8));
            }
            check(work, "aidl --include=. -o. IExample.aidl");
        });
        step("Zipalign", () -> {
            try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(new File(work, "probe.zip")))) {
                zip.putNextEntry(new ZipEntry("probe.txt"));
                zip.write("probe".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            check(work, "zipalign -f 4 probe.zip aligned.zip");
            check(work, "zipalign -c 4 aligned.zip");
        });
        step("Gradle version", () -> check(work, "sh \"$GRADLE_HOME/bin/gradle\" --version"));
        step("SDK manager version", () -> check(work, "sh \"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager\" --version"));
        log("\nFailures: " + failures.size());
        assertTrue(String.join("\n", failures), failures.isEmpty());
    }
}
