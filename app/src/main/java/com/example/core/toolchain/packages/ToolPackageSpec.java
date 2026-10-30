package com.example.core.toolchain.packages;

import java.util.Objects;

/**
 * Immutable specification for a single downloadable tool package defined in the Lumina Manifest.
 */
public final class ToolPackageSpec {

    private final String id;
    private final String name;
    private final String version;
    private final String filename;
    private final String downloadUrl;

    public ToolPackageSpec(
            String id,
            String name,
            String version,
            String filename,
            String downloadUrl
    ) {
        this.id = Objects.requireNonNull(id, "id cannot be null").trim();
        this.name = Objects.requireNonNull(name, "name cannot be null").trim();
        this.version = Objects.requireNonNull(version, "version cannot be null").trim();
        this.filename = Objects.requireNonNull(filename, "filename cannot be null").trim();
        this.downloadUrl = Objects.requireNonNull(downloadUrl, "downloadUrl cannot be null").trim();
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getVersion() {
        return version;
    }

    public String getFilename() {
        return filename;
    }

    public String getDownloadUrl() {
        return downloadUrl;
    }

    @Override
    public String toString() {
        return "ToolPackageSpec{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", version='" + version + '\'' +
                ", filename='" + filename + '\'' +
                ", downloadUrl='" + downloadUrl + '\'' +
                '}';
    }
}
