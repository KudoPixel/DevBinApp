package com.example.core.dependencies;

import androidx.compose.runtime.Immutable;
import java.util.Objects;

/**
 * Immutable model representing a library dependency artifact in a Maven repository.
 */
@Immutable
public final class DependencyArtifactItem {

    private final String groupId;
    private final String artifactId;
    private final String version;
    private final String displayName;
    private final String description;
    private final String category;
    private final String configurationScope;
    private final MavenRepositorySource repository;
    private final String moduleKey;
    private final String coordinate;
    private final String gradleStatement;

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
        this.moduleKey = this.groupId + ":" + this.artifactId;
        this.coordinate = this.moduleKey + ":" + this.version;
        this.gradleStatement = this.configurationScope + " '" + this.coordinate + "'";
    }

    public String getModuleKey() {
        return moduleKey;
    }

    public String getCoordinate() {
        return coordinate;
    }

    public String getGradleStatement() {
        return gradleStatement;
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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DependencyArtifactItem)) return false;
        DependencyArtifactItem that = (DependencyArtifactItem) o;
        return Objects.equals(coordinate, that.coordinate)
                && Objects.equals(displayName, that.displayName)
                && Objects.equals(description, that.description)
                && Objects.equals(category, that.category)
                && Objects.equals(configurationScope, that.configurationScope)
                && repository == that.repository;
    }

    @Override
    public int hashCode() {
        return Objects.hash(coordinate, displayName, category, configurationScope, repository);
    }
}
