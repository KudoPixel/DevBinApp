package com.example.core.installer;

/**
 * Immutable metadata model for a compiled APK ready for installation.
 */
public final class InstalledApkInfo {

    private final String fileName;
    private final String relativePath;
    private final String folderRelativePath;
    private final String projectName;
    private final String packageName;
    private final long sizeBytes;
    private final String previewGreetingText;

    public InstalledApkInfo(
            String fileName,
            String relativePath,
            String folderRelativePath,
            String projectName,
            String packageName,
            long sizeBytes,
            String previewGreetingText
    ) {
        this.fileName = fileName != null ? fileName : "";
        this.relativePath = relativePath != null ? relativePath : "";
        this.folderRelativePath = folderRelativePath != null ? folderRelativePath : "";
        this.projectName = projectName != null ? projectName : "";
        this.packageName = packageName != null ? packageName : "";
        this.sizeBytes = sizeBytes;
        this.previewGreetingText = previewGreetingText != null ? previewGreetingText : "";
    }

    public String getFileName() {
        return fileName;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public String getFolderRelativePath() {
        return folderRelativePath;
    }

    public String getProjectName() {
        return projectName;
    }

    public String getPackageName() {
        return packageName;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getPreviewGreetingText() {
        return previewGreetingText;
    }
}
