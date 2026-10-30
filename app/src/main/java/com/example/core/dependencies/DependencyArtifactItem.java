package com.example.core.dependencies;

/**
 * Immutable model representing a library dependency artifact in a Maven repository.
 */
public final class DependencyArtifactItem {

    private final String groupId;
    private final String artifactId;
    private final String version;
    private final String displayName;
    private final String description;
    private final String category;
    private final String configurationScope;
    private final MavenRepositorySource repository;

    public DependencyArtifactItem(
            String groupId,
            String artifactId,
            String version,
            String displayName,
            String description,
            String category,
            String configurationScope,
            MavenRepositorySource repository
    ) {
        this.groupId = groupId != null ? groupId.trim() : "";
        this.artifactId = artifactId != null ? artifactId.trim() : "";
        this.version = version != null ? version.trim() : "1.0.0";
        this.displayName = displayName != null ? displayName.trim() : "";
        this.description = description != null ? description.trim() : "";
        this.category = category != null ? category.trim() : "Library";
        this.configurationScope = (configurationScope != null && !configurationScope.isEmpty())
                ? configurationScope.trim()
                : "implementation";
        this.repository = repository != null ? repository : MavenRepositorySource.GOOGLE_MAVEN;
    }

    public String getModuleKey() {
        return groupId + ":" + artifactId;
    }

    public String getCoordinate() {
        return groupId + ":" + artifactId + ":" + version;
    }

    public String getGradleStatement() {
        return configurationScope + " '" + getCoordinate() + "'";
    }

    public String getGroupId() {
        return groupId;
    }

    public String getArtifactId() {
        return artifactId;
    }

    public String getVersion() {
        return version;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    public String getCategory() {
        return category;
    }

    public String getConfigurationScope() {
        return configurationScope;
    }

    public MavenRepositorySource getRepository() {
        return repository;
    }
}
