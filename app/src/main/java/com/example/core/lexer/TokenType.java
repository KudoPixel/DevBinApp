package com.example.core.lexer;

/**
 * Pure lexical category definitions for Java source code.
 * Responsibility: Represent token types only, with zero knowledge of UI or styling.
 */
public enum TokenType {
    KEYWORD,
    TYPE_IDENTIFIER,
    ANNOTATION,
    STRING_LITERAL,
    CHAR_LITERAL,
    NUMBER_LITERAL,
    COMMENT,
    METHOD_IDENTIFIER,
    IDENTIFIER,
    OPERATOR,
    BRACKET_DELIMITER,
    PUNCTUATION,
    WHITESPACE
}
