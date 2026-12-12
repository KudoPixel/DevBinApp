package com.example;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import com.example.core.toolchain.packages.LuminaPackageManager;
import com.example.core.toolchain.packages.ToolchainPackageManager;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class LuminaRuntimeTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    private void check(File files, File executable, String... arguments) throws Exception {
        assertTrue("Missing " + executable, executable.isFile());
        String[] command = new String[arguments.length + 1];
        command[0] = executable.getAbsolutePath();
        System.arraycopy(arguments, 0, command, 1, arguments.length);
        File log = File.createTempFile("toolchain-", ".log", context.getCacheDir());
        java.lang.Process process = ToolchainProcessBuilder.create(files, command)
                .redirectErrorStream(true).redirectOutput(log).start();
        try {
            assertTrue("Process timed out: " + executable, process.waitFor(60, TimeUnit.SECONDS));
            String result = new String(java.nio.file.Files.readAllBytes(log.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
            System.out.println(executable.getName() + ": " + result);
            assertEquals(result, 0, process.exitValue());
        } finally {
            if (process.isAlive()) process.destroyForcibly();
            log.delete();
        }
    }

    @Test public void installAndRunPublishedToolchain() throws Exception {
        File files = context.getFilesDir();
        RuntimeTempManager.initAppDirs(files, context.getCacheDir());
        assertEquals(36, context.getApplicationInfo().targetSdkVersion);
        assertTrue((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0);
        assertEquals("x86_64", LuminaPackageManager.architecture());
        ToolchainPackageManager manager = ToolchainPackageManager.getInstance();
        manager.installPackage(files, ToolchainPackageManager.TOOL_OPENJDK, System.out::println);
        manager.installPackage(files, ToolchainPackageManager.TOOL_AAPT2, System.out::println);
        manager.installPackage(files, ToolchainPackageManager.TOOL_GIT, System.out::println);
        File prefix = LuminaPackageManager.root(files);
        check(files, new File(prefix, "bin/pacman"), "--version");
        check(files, new File(prefix, "lib/jvm/java-25-openjdk/bin/java"), "-version");
        check(files, new File(prefix, "lib/jvm/java-25-openjdk/bin/javac"), "-version");
        check(files, new File(prefix, "bin/aapt2"), "version");
        check(files, new File(prefix, "bin/git"), "--version");
    }
}
