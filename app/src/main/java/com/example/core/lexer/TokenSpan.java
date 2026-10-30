package com.example.core.lexer;

/**
 * Immutable half-open character range [start, end) tagged with a lexical {@link TokenType}.
 * Responsibility: Carry token coordinate boundaries without holding substring copies.
 */
public final class TokenSpan {
    private final int start;
    private final int end;
    private final TokenType type;

    public TokenSpan(int start, int end, TokenType type) {
        this.start = start;
        this.end = end;
        this.type = type;
    }

    public int getStart() {
        return start;
    }

    public int getEnd() {
        return end;
    }

    public TokenType getType() {
        return type;
    }

    public int length() {
        return end - start;
    }
}
