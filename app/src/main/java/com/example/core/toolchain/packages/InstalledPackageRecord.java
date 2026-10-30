package com.example.core.toolchain.packages;

/**
 * Persistent record of an installed package stored in the local JSON package registry.
 */
public final class InstalledPackageRecord {

    private final String id;
    private final String name;
    private final String version;
    private final String filename;
    private final String downloadUrl;
    private final String installDir;
    private final String pathEntry;
    private final long installedAt;
    private final int manifestVersion;

    public InstalledPackageRecord(
            String id,
            String name,
            String version,
            String filename,
            String downloadUrl,
            String installDir,
            String pathEntry,
            long installedAt,
            int manifestVersion
    ) {
        this.id = id != null ? id : "";
        this.name = name != null ? name : "";
        this.version = version != null ? version : "";
        this.filename = filename != null ? filename : "";
        this.downloadUrl = downloadUrl != null ? downloadUrl : "";
        this.installDir = installDir != null ? installDir : "";
        this.pathEntry = pathEntry != null ? pathEntry : "";
        this.installedAt = installedAt;
        this.manifestVersion = manifestVersion;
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

    public String getInstallDir() {
        return installDir;
    }

    public String getPathEntry() {
        return pathEntry;
    }

    public long getInstalledAt() {
        return installedAt;
    }

    public int getManifestVersion() {
        return manifestVersion;
    }
}
