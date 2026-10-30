package com.example.core.toolchain.packages;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Immutable representation of the Lumina Packages Repository manifest.json.
 */
public final class PackageManifest {

    private final String schemaVersion;
    private final int manifestVersion;
    private final String platform;
    private final String architecture;
    private final String updatedAt;
    private final List<ToolPackageSpec> tools;

    public PackageManifest(
            String schemaVersion,
            int manifestVersion,
            String platform,
            String architecture,
            String updatedAt,
            List<ToolPackageSpec> tools
    ) {
        this.schemaVersion = schemaVersion != null ? schemaVersion : "1.0.0";
        this.manifestVersion = manifestVersion;
        this.platform = platform != null ? platform : "android";
        this.architecture = architecture != null ? architecture : "aarch64";
        this.updatedAt = updatedAt != null ? updatedAt : "";
        this.tools = Collections.unmodifiableList(new ArrayList<>(tools != null ? tools : Collections.emptyList()));
    }

    public String getSchemaVersion() {
        return schemaVersion;
    }

    public int getManifestVersion() {
        return manifestVersion;
    }

    public String getPlatform() {
        return platform;
    }

    public String getArchitecture() {
        return architecture;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public List<ToolPackageSpec> getTools() {
        return tools;
    }

    /**
     * Looks up a tool specification by its unique identifier (e.g., "git", "curl", "openjdk", "zsh", "aapt2").
     */
    public ToolPackageSpec findToolById(String toolId) {
        if (toolId == null || toolId.trim().isEmpty()) {
            return null;
        }
        String normalized = toolId.trim().toLowerCase(Locale.US);
        for (ToolPackageSpec spec : tools) {
            if (spec.getId().toLowerCase(Locale.US).equals(normalized)) {
                return spec;
            }
        }
        return null;
    }
}
