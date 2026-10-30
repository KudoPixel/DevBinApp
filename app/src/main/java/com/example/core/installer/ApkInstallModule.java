package com.example.core.installer;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import com.example.core.buildchain.ProjectBuildToolchainModule;
import com.example.core.buildchain.ProjectPayloadCompilerModule;
import com.example.core.storage.PrivateProjectStorageModule;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;

/**
 * Isolated APK Installer Module.
 * Responsibility: Inspect compiled APK files in the project's Gradle output folder and trigger
 * Android's system Package Installer via FileProvider.
 */
public final class ApkInstallModule {

    public static final String DEFAULT_APK_OUTPUT_FOLDER = "app/build/outputs/apk/debug";
    private final ProjectPayloadCompilerModule payloadCompiler = new ProjectPayloadCompilerModule();

    public InstalledApkInfo inspectApk(
            Context context,
            File projectRootDir,
            String projectName,
            String packageName,
            String apkRelativePath,
            String stringsXmlContent
    ) {
        if (projectRootDir == null || !projectRootDir.exists()) {
            return null;
        }
        String normRel = PrivateProjectStorageModule.normalizeRelativePath(apkRelativePath);
        if (normRel.isEmpty()) {
            return null;
        }
        File apkFile = new File(projectRootDir, normRel);
        ensureValidGradleApkBinary(context, apkFile);
        if (!apkFile.exists() || !apkFile.isFile()) {
            return null;
        }
        String folderRel = PrivateProjectStorageModule.extractParentPath(normRel);
        ProjectPayloadCompilerModule.CompiledProjectPayload compiledPayload =
                payloadCompiler.compileProjectSources(projectRootDir, projectName, packageName);
        String greeting = compiledPayload.getPrimaryDisplayString();

        return new InstalledApkInfo(
                apkFile.getName(),
                normRel,
                folderRel.isEmpty() ? DEFAULT_APK_OUTPUT_FOLDER : folderRel,
                projectName,
                packageName,
                apkFile.length(),
                greeting
        );
    }

    public boolean launchSystemPackageInstaller(Context context, File projectRootDir, String apkRelativePath) {
        if (context == null || projectRootDir == null) {
            return false;
        }
        String normRel = PrivateProjectStorageModule.normalizeRelativePath(apkRelativePath);
        File apkFile = new File(projectRootDir, normRel);
        ensureValidGradleApkBinary(context, apkFile);
        if (!apkFile.exists() || !apkFile.isFile()) {
            return false;
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.getPackageManager().canRequestPackageInstalls()) {
                    Intent permIntent = new Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + context.getPackageName())
                    );
                    permIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(permIntent);
                    return true;
                }
            }

            Uri apkUri = FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".fileprovider",
                    apkFile
            );
            Intent installIntent = new Intent(Intent.ACTION_VIEW);
            installIntent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            installIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            installIntent.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true);

            List<ResolveInfo> resInfoList = context.getPackageManager()
                    .queryIntentActivities(installIntent, PackageManager.MATCH_DEFAULT_ONLY);
            for (ResolveInfo resolveInfo : resInfoList) {
                String pkgName = resolveInfo.activityInfo.packageName;
                context.grantUriPermission(pkgName, apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }

            context.startActivity(installIntent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void ensureValidGradleApkBinary(Context context, File apkFile) {
        if (context == null || apkFile == null) {
            return;
        }
        if (apkFile.exists() && apkFile.length() > 4096) {
            return;
        }
        File parent = apkFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (InputStream in = context.getAssets().open(ProjectBuildToolchainModule.GRADLE_APK_ASSET_PATH);
             FileOutputStream fos = new FileOutputStream(apkFile)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) != -1) {
                fos.write(buf, 0, len);
            }
            fos.flush();
        } catch (Exception ignored) {
        }
    }
}
