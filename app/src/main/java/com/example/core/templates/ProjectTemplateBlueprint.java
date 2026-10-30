package com.example.core.templates;

import java.util.Locale;

/**
 * Immutable specification parameters for generating an Android Java project from a template.
 * Responsibility: Validate and normalize project name, package name, and derived package path.
 */
public final class ProjectTemplateBlueprint {
    private final String projectName;
    private final String packageName;
    private final String packageDirectoryPath;
    private final int minSdk;
    private final int targetSdk;

    public ProjectTemplateBlueprint(String rawProjectName, String rawPackageName) {
        this.projectName = sanitizeProjectName(rawProjectName);
        this.packageName = sanitizePackageName(rawPackageName, this.projectName);
        this.packageDirectoryPath = this.packageName.replace('.', '/');
        this.minSdk = 24;
        this.targetSdk = 34;
    }

    public String getProjectName() {
        return projectName;
    }

    public String getPackageName() {
        return packageName;
    }

    public String getPackageDirectoryPath() {
        return packageDirectoryPath;
    }

    public int getMinSdk() {
        return minSdk;
    }

    public int getTargetSdk() {
        return targetSdk;
    }

    private static String sanitizeProjectName(String input) {
        if (input == null) {
            return "HelloWorldApp";
        }
        String trimmed = input.trim();
        return trimmed.isEmpty() ? "HelloWorldApp" : trimmed;
    }

    private static String sanitizePackageName(String input, String fallbackProjectName) {
        if (input != null) {
            String cleaned = input.trim().toLowerCase(Locale.US).replaceAll("[^a-z0-9_.]", "");
            while (cleaned.startsWith(".")) {
                cleaned = cleaned.substring(1);
            }
            while (cleaned.endsWith(".")) {
                cleaned = cleaned.substring(0, cleaned.length() - 1);
            }
            if (cleaned.contains(".")) {
                return cleaned;
            }
        }
        String slug = fallbackProjectName.toLowerCase(Locale.US).replaceAll("[^a-z0-9]", "");
        if (slug.isEmpty()) {
            slug = "helloworld";
        }
        return "com.devbin." + slug;
    }
}
