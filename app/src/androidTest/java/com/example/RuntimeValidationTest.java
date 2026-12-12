package com.example;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Process;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import com.example.core.toolchain.gradle.GradleToolchainManager;
import com.example.core.toolchain.openjdk25.OpenJdk25ToolchainManager;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class RuntimeValidationTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void applicationConfiguration() throws Exception {
        assertEquals(36, context.getApplicationInfo().targetSdkVersion);
        assertTrue((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0);
        assertTrue(Process.myUid() >= 10000);
        RuntimeTempManager.initAppDirs(context.getFilesDir(), context.getCacheDir());
        java.lang.Process child = ToolchainProcessBuilder.create(
                context.getFilesDir(), "/system/bin/sh", "-c", "exit 17").start();
        try {
            assertTrue(child.waitFor(20, TimeUnit.SECONDS));
            assertEquals(17, child.exitValue());
        } finally {
            child.destroy();
        }
    }

    private static void write(File file, String content) throws Exception {
        File parent = file.getParentFile();
        assertTrue(parent.isDirectory() || parent.mkdirs());
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test public void gradleFailureIsReturnedOnce() throws Exception {
        File files = new File(context.getCacheDir(), "gradle-fixture/files");
        assertTrue(files.isDirectory() || files.mkdirs());
        RuntimeTempManager.initAppDirs(files, context.getCacheDir());
        GradleToolchainManager gradle = GradleToolchainManager.getInstance();
        File jdk = OpenJdk25ToolchainManager.getInstance().getJavaHome(files);
        File gradleHome = gradle.getGradleHome(files);
        File work = new File(files, "runtime-validation");
        assertFalse("Test requires an empty JDK installation", jdk.exists());
        assertFalse("Test requires an empty Gradle installation", gradleHome.exists());
        assertTrue(work.isDirectory() || work.mkdirs());
        try {
            File java = new File(jdk, "bin/java");
            File calls = new File(work, "gradle-calls");
            File javac = new File(jdk, "bin/javac");
            write(java, "");
            write(javac, "");
            assertTrue(java.setExecutable(true));
            assertTrue(javac.setExecutable(true));
            write(new File(jdk, "bin/jar"), "");
            write(new File(jdk, "lib/server/libjvm.so"), "");
            write(new File(jdk, "release"), "");
            try (RandomAccessFile modules = new RandomAccessFile(new File(jdk, "lib/modules"), "rw")) {
                modules.setLength(5000001);
            }
            write(gradle.getGradleLauncherJar(files), "");
            write(gradle.getGradleBinary(files), "#!/system/bin/sh\nprintf x >> '" + calls + "'\nexit 17\n");
            GradleToolchainManager.ProcessOutput result = gradle.executeGradleCommand(
                    files, work, Collections.singletonList("help"), null);
            assertEquals(result.stderr, 17, result.exitCode);
            assertEquals(1L, calls.length());
        } finally {
            GradleToolchainManager.deleteRecursively(jdk);
            GradleToolchainManager.deleteRecursively(gradleHome);
            GradleToolchainManager.deleteRecursively(work);
            RuntimeTempManager.initAppDirs(context.getFilesDir(), context.getCacheDir());
            GradleToolchainManager.deleteRecursively(files.getParentFile());
        }
    }
}
