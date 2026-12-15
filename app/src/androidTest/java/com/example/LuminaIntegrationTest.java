package com.example;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Process;
import android.util.Log;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.core.buildchain.ProjectBuildToolchainModule;
import com.example.core.buildchain.engine.LiveBuildLogCallback;
import com.example.core.storage.PrivateProjectStorageModule;
import com.example.core.templates.AndroidJavaProjectTemplateModule;
import com.example.core.templates.ProjectTemplateBlueprint;
import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import com.example.core.toolchain.android.AndroidSdkAndAapt2Manager;
import com.example.core.toolchain.gradle.GradleToolchainManager;
import com.example.core.toolchain.openjdk25.OpenJdk25ToolchainManager;
import com.example.core.toolchain.packages.ToolchainPackageManager;
import com.example.core.zsh.ZshManager;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class LuminaIntegrationTest {
    private static final String TAG = "DevBinIntegration";

    private static void report(String message) {
        Log.i(TAG, message);
        android.os.Bundle progress = new android.os.Bundle();
        progress.putString("stream", message + "\n");
        InstrumentationRegistry.getInstrumentation().sendStatus(2, progress);
    }

    @Test
    public void installToolchainAndBuildTemplate() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File files = context.getFilesDir();
        assertEquals(context.getApplicationInfo().uid, Process.myUid());
        assertTrue("Expected an ordinary application UID", Process.myUid() >= 10000);
        RuntimeTempManager.initAppDirs(files, context.getCacheDir());
        ToolchainProcessBuilder.initializeNativeLibraryDirectory(context.getApplicationInfo().nativeLibraryDir);
        File prefix = ToolchainProcessBuilder.luminaRoot(files);
        assertFalse("A fresh installation must download its own bootstrap", prefix.exists());
        assertFalse(new File(files, "tools/gradle").exists());
        assertFalse(new File(files, "tools/android-sdk").exists());
        assertTrue(new File(context.getApplicationInfo().nativeLibraryDir, "librealexe.so").isFile());

        LiveBuildLogCallback log = entry -> report(entry.getKind() + ": " + entry.getText());
        OpenJdk25ToolchainManager jdk = OpenJdk25ToolchainManager.getInstance();
        GradleToolchainManager gradle = GradleToolchainManager.getInstance();
        AndroidSdkAndAapt2Manager sdk = AndroidSdkAndAapt2Manager.getInstance();
        ToolchainPackageManager packages = ToolchainPackageManager.getInstance();

        report("Install OpenJDK and bootstrap");
        assertTrue("OpenJDK installation failed", jdk.installOpenJdk25(files, log));
        assertTrue(jdk.isJdkInstalled(files));
        assertTrue(packages.isInstalled(files, ToolchainPackageManager.TOOL_OPENJDK));
        checkCommand(files, new File(prefix, "bin/java"), "-version");

        report("Install shell and network tools");
        assertTrue("Shell toolchain installation failed", ZshManager.INSTANCE.installZshIfNeeded(context, message -> {
            report(message);
            return kotlin.Unit.INSTANCE;
        }));
        for (String name : Arrays.asList("zsh", "curl", "git")) {
            assertTrue("Missing package: " + name, packages.isInstalled(files, name));
            checkCommand(files, new File(prefix, "bin/" + name), "--version");
        }

        report("Install Gradle and Android SDK");
        assertTrue("Gradle installation failed", gradle.installGradle(files, null, log));
        assertTrue(gradle.isGradleInstalled(files));
        assertTrue("SDK command-line tools installation failed", sdk.downloadAndExtractAndroidSdk(files, log));
        assertTrue("SDK package installation failed", sdk.installSdkPackages(files, log));
        assertTrue(sdk.isAndroidSdkInstalled(files));
        assertTrue("Native Android build tools installation failed", sdk.downloadAndExtractAapt2(files, log));
        assertTrue(sdk.isAapt2Installed(files));
        assertTrue(packages.isInstalled(files, ToolchainPackageManager.TOOL_AAPT2));

        report("Generate private Android project from the DevBin template");
        ProjectTemplateBlueprint blueprint = new ProjectTemplateBlueprint("LuminaIntegration", "com.devbin.integration");
        AndroidJavaProjectTemplateModule template = new AndroidJavaProjectTemplateModule();
        PrivateProjectStorageModule storage = new PrivateProjectStorageModule(context, files);
        File project = storage.initializeAndActivateProject(blueprint,
                template.generateProjectEntries(blueprint), template.getMainActivityPath(blueprint));
        assertNotNull(project);
        assertTrue("Project must reside in application-private storage",
                project.getCanonicalPath().startsWith(files.getCanonicalPath() + File.separator));
        assertTrue(new File(project, template.getMainActivityPath(blueprint)).isFile());
        assertTrue(new File(sdk.getAndroidSdkDir(files),
                "platforms/android-" + blueprint.getTargetSdk() + "/android.jar").isFile());
        Files.write(new File(project, "local.properties").toPath(),
                ("sdk.dir=" + sdk.getAndroidSdkDir(files).getAbsolutePath() + "\n").getBytes(StandardCharsets.UTF_8));

        report("Build template with DevBin Gradle manager");
        GradleToolchainManager.ProcessOutput result = gradle.executeGradleCommand(files, project,
                Collections.singletonList("assembleDebug"), log);
        assertEquals("Gradle failed: " + result.stderr, 0, result.exitCode);
        File apk = new File(project, ProjectBuildToolchainModule.OUTPUT_APK_RELATIVE_PATH);
        assertTrue("Generated APK missing", apk.isFile() && apk.length() > 0);
        PackageInfo info = context.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
        assertNotNull("Generated APK manifest is invalid", info);
        assertEquals(blueprint.getPackageName(), info.packageName);
        report("APK generated: " + apk.getAbsolutePath() + " (" + apk.length() + " bytes)");
        LanguageServerValidation.verify(files, project, LuminaIntegrationTest::report);
    }

    private static void checkCommand(File files, File executable, String argument) throws Exception {
        assertTrue("Missing executable " + executable, executable.isFile());
        java.lang.Process child = ToolchainProcessBuilder.create(
                RuntimeTempManager.ensureProcessHome(files), executable.getAbsolutePath(), argument)
                .redirectErrorStream(true).start();
        child.getOutputStream().close();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) report(line);
        }
        assertEquals(executable.getName() + " failed", 0, child.waitFor());
    }
}
