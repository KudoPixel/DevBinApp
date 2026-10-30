package com.example.core.templates;

/**
 * Immutable single entry (directory or file with content) produced by a project template generator.
 * Responsibility: Hold relative path and initial text payload without coupling to storage or UI.
 */
public final class TemplateFileEntry {
    private final String relativePath;
    private final String content;
    private final boolean directory;

    private TemplateFileEntry(String relativePath, String content, boolean directory) {
        this.relativePath = relativePath;
        this.content = content != null ? content : "";
        this.directory = directory;
    }

    public static TemplateFileEntry directory(String relativePath) {
        return new TemplateFileEntry(relativePath, "", true);
    }

    public static TemplateFileEntry file(String relativePath, String content) {
        return new TemplateFileEntry(relativePath, content, false);
    }

    public String getRelativePath() {
        return relativePath;
    }

    public String getContent() {
        return content;
    }

    public boolean isDirectory() {
        return directory;
    }
}
