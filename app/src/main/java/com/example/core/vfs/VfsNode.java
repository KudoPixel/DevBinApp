package com.example.core.vfs;

/**
 * Immutable representation of a file or folder entry in the project tree.
 * Responsibility: Carry path, hierarchy depth, extension, and metadata without UI state.
 */
public final class VfsNode {
    private final String path;
    private final String parentPath;
    private final String name;
    private final VfsNodeType type;
    private final String extension;
    private final int depth;
    private final int sizeBytes;

    public VfsNode(
            String path,
            String parentPath,
            String name,
            VfsNodeType type,
            String extension,
            int depth,
            int sizeBytes
    ) {
        this.path = path;
        this.parentPath = parentPath;
        this.name = name;
        this.type = type;
        this.extension = extension;
        this.depth = depth;
        this.sizeBytes = sizeBytes;
    }

    public String getPath() {
        return path;
    }

    public String getParentPath() {
        return parentPath;
    }

    public String getName() {
        return name;
    }

    public VfsNodeType getType() {
        return type;
    }

    public String getExtension() {
        return extension;
    }

    public int getDepth() {
        return depth;
    }

    public int getSizeBytes() {
        return sizeBytes;
    }

    public boolean isDirectory() {
        return type == VfsNodeType.DIRECTORY;
    }
}
