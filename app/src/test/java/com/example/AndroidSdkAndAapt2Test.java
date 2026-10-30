package com.example;

import com.example.core.toolchain.android.AndroidSdkAndAapt2Manager;
import org.junit.Assert;
import org.junit.Test;
import java.io.File;

public class AndroidSdkAndAapt2Test {

    @Test
    public void testSmokeProjectCreationAndPaths() {
        AndroidSdkAndAapt2Manager manager = AndroidSdkAndAapt2Manager.getInstance();
        File tempFilesDir = new File(System.getProperty("java.io.tmpdir"), "test_sdk_files_" + System.currentTimeMillis());
        tempFilesDir.mkdirs();
        tempFilesDir.deleteOnExit();

        File sdkDir = manager.getAndroidSdkDir(tempFilesDir);
        Assert.assertNotNull(sdkDir);

        File projectDir = manager.getSmokeTestProjectDir(tempFilesDir);
        boolean created = manager.createSmokeTestProject(tempFilesDir, null, null);
        Assert.assertTrue("Smoke test project should be created successfully", created);
        Assert.assertTrue("Project directory must exist", projectDir.exists());
        Assert.assertTrue("settings.gradle must exist", new File(projectDir, "settings.gradle").exists());
        Assert.assertTrue("app/build.gradle must exist", new File(projectDir, "app/build.gradle").exists());
        Assert.assertTrue("AndroidManifest.xml must exist", new File(projectDir, "app/src/main/AndroidManifest.xml").exists());
        Assert.assertTrue("MainActivity.java must exist", new File(projectDir, "app/src/main/java/com/example/smoke/MainActivity.java").exists());
        Assert.assertTrue("strings.xml must exist", new File(projectDir, "app/src/main/res/values/strings.xml").exists());

        deleteRecursively(projectDir);
        deleteRecursively(tempFilesDir);
    }

    private static void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) {
                    deleteRecursively(c);
                }
            }
        }
        f.delete();
    }
}
