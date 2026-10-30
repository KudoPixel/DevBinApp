package com.example.core.buildchain;

/**
 * Immutable single line entry in the build terminal log.
 * Responsibility: Carry line type (command, stdout, stderr, status) and raw text content.
 */
public final class TerminalLogEntry {

    public enum LineKind {
        COMMAND,
        STDOUT,
        STDERR,
        SUCCESS
    }

    private final LineKind kind;
    private final String text;

    public TerminalLogEntry(LineKind kind, String text) {
        this.kind = kind;
        this.text = text != null ? text : "";
    }

    public LineKind getKind() {
        return kind;
    }

    public String getText() {
        return text;
    }
}
