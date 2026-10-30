package com.example.core.analyzer;

/**
 * Immutable structural or syntactic diagnostic item.
 * Responsibility: Represent a single code issue at a specific line and column.
 */
public final class CodeDiagnostic {

    public enum Severity {
        INFO,
        WARNING,
        ERROR
    }

    private final Severity severity;
    private final String message;
    private final int lineNumber;
    private final int column;

    public CodeDiagnostic(Severity severity, String message, int lineNumber, int column) {
        this.severity = severity;
        this.message = message;
        this.lineNumber = lineNumber;
        this.column = column;
    }

    public Severity getSeverity() {
        return severity;
    }

    public String getMessage() {
        return message;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public int getColumn() {
        return column;
    }
}
