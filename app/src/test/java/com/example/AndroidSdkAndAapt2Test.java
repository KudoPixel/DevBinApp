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

    @Test
    public void testWorkspaceListingAndConfirmDirectoryAsProjectHome() {
        File tempFilesDir = new File(System.getProperty("java.io.tmpdir"), "test_workspaces_" + System.currentTimeMillis());
        tempFilesDir.mkdirs();
        tempFilesDir.deleteOnExit();

        try {
            com.example.core.storage.PrivateProjectStorageModule storage =
                    new com.example.core.storage.PrivateProjectStorageModule(tempFilesDir);
            com.example.core.templates.AndroidJavaProjectTemplateModule template =
                    new com.example.core.templates.AndroidJavaProjectTemplateModule();

            // 1. Create two projects in Default Workspace and verify neither wipes the other
            com.example.core.templates.ProjectTemplateBlueprint bp1 =
                    new com.example.core.templates.ProjectTemplateBlueprint("FirstApp", "com.devbin.first");
            storage.initializeAndActivateProject(bp1, template.generateProjectEntries(bp1), template.getMainActivityPath(bp1));

            com.example.core.templates.ProjectTemplateBlueprint bp2 =
                    new com.example.core.templates.ProjectTemplateBlueprint("SecondApp", "com.devbin.second");
            storage.initializeAndActivateProject(bp2, template.generateProjectEntries(bp2), template.getMainActivityPath(bp2));

            storage.closeActiveProject();
            Assert.assertFalse(storage.hasActiveProject());

            // 2. List workspaces -> Default Workspace is present
            java.util.List<com.example.core.storage.PrivateProjectStorageModule.WorkspaceItem> workspaces =
                    storage.listWorkspaces();
            Assert.assertFalse(workspaces.isEmpty());
            Assert.assertEquals(
                    com.example.core.storage.PrivateProjectStorageModule.DEFAULT_WORKSPACE_ID,
                    workspaces.get(0).getId()
            );

            // 3. List directories inside Default Workspace -> both FirstApp and SecondApp exist
            java.util.List<com.example.core.vfs.VfsNode> dirs = storage.listWorkspaceDirectories(
                    com.example.core.storage.PrivateProjectStorageModule.DEFAULT_WORKSPACE_ID,
                    ""
            );
            Assert.assertEquals(2, dirs.size());
            Assert.assertEquals("FirstApp", dirs.get(0).getName());
            Assert.assertEquals("SecondApp", dirs.get(1).getName());

            // 4. Confirm FirstApp directory as Project Home -> activates FirstApp in Project File Manager
            boolean opened = storage.openWorkspaceDirectoryAsProject(
                    com.example.core.storage.PrivateProjectStorageModule.DEFAULT_WORKSPACE_ID,
                    "FirstApp"
            );
            Assert.assertTrue(opened);
            Assert.assertTrue(storage.hasActiveProject());
            Assert.assertEquals("FirstApp", storage.getActiveProjectName());
            Assert.assertEquals("com.devbin.first", storage.getActivePackageName());

            // 5. Verify persistence across restart
            com.example.core.storage.PrivateProjectStorageModule reloaded =
                    new com.example.core.storage.PrivateProjectStorageModule(tempFilesDir);
            Assert.assertTrue(reloaded.hasActiveProject());
            Assert.assertEquals("FirstApp", reloaded.getActiveProjectName());
            Assert.assertEquals("com.devbin.first", reloaded.getActivePackageName());

            // 6. Verify creating a project explicitly targeting Default Workspace ID
            com.example.core.templates.ProjectTemplateBlueprint bp3 =
                    new com.example.core.templates.ProjectTemplateBlueprint("ThirdApp", "com.devbin.third");
            File thirdRoot = reloaded.initializeAndActivateProject(
                    com.example.core.storage.PrivateProjectStorageModule.DEFAULT_WORKSPACE_ID,
                    bp3,
                    template.generateProjectEntries(bp3),
                    template.getMainActivityPath(bp3)
            );
            Assert.assertNotNull(thirdRoot);
            Assert.assertTrue(thirdRoot.exists());
            Assert.assertEquals("ThirdApp", reloaded.getActiveProjectName());
            Assert.assertEquals("com.devbin.third", reloaded.getActivePackageName());
        } finally {
            deleteRecursively(tempFilesDir);
        }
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
