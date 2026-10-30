package com.example.core.dependencies;

/**
 * Isolated enum representing standard Android & Java dependency repositories.
 */
public enum MavenRepositorySource {
    GOOGLE_MAVEN(
            "google",
            "Google Maven",
            "maven.google.com",
            "google()"
    ),
    MAVEN_CENTRAL(
            "maven_central",
            "Maven Central",
            "repo.maven.apache.org/maven2",
            "mavenCentral()"
    ),
    GRADLE_PORTAL(
            "gradle_portal",
            "Gradle Portal",
            "plugins.gradle.org/m2",
            "gradlePluginPortal()"
    );

    private final String id;
    private final String displayName;
    private final String hostLabel;
    private final String gradleDslCall;

    MavenRepositorySource(String id, String displayName, String hostLabel, String gradleDslCall) {
        this.id = id;
        this.displayName = displayName;
        this.hostLabel = hostLabel;
        this.gradleDslCall = gradleDslCall;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getHostLabel() {
        return hostLabel;
    }

    public String getGradleDslCall() {
        return gradleDslCall;
    }
}
