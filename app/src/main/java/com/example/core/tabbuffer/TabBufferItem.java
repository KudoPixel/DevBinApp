package com.example.core.tabbuffer;

/**
 * Immutable snapshot of an open editor document tab.
 * Responsibility: Carry buffer identity, text content, cursor position, and modification state.
 */
public final class TabBufferItem {
    private final String id;
    private final String title;
    private final String extension;
    private final String content;
    private final int cursorIndex;
    private final boolean modified;

    public TabBufferItem(
            String id,
            String title,
            String extension,
            String content,
            int cursorIndex,
            boolean modified
    ) {
        this.id = id;
        this.title = title;
        this.extension = extension;
        this.content = content != null ? content : "";
        this.cursorIndex = Math.max(0, Math.min(cursorIndex, this.content.length()));
        this.modified = modified;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getExtension() {
        return extension;
    }

    public String getContent() {
        return content;
    }

    public int getCursorIndex() {
        return cursorIndex;
    }

    public boolean isModified() {
        return modified;
    }

    public TabBufferItem withContentAndCursor(String newContent, int newCursor, boolean isModified) {
        return new TabBufferItem(id, title, extension, newContent, newCursor, isModified);
    }
}
