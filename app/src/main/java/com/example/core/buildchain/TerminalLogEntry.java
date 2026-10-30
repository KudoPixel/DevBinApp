package com.example.core.buildchain;

import androidx.compose.runtime.Immutable;
import java.util.Objects;

/**
 * Immutable single line entry in the build terminal log.
 * Responsibility: Carry line type (command, stdout, stderr, status) and raw text content.
 */
@Immutable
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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TerminalLogEntry)) return false;
        TerminalLogEntry that = (TerminalLogEntry) o;
        return kind == that.kind && Objects.equals(text, that.text);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, text);
    }
}
