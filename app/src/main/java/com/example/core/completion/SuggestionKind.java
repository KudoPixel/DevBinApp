package com.example.core.completion;

/**
 * Pure classification of code completion candidates.
 * Responsibility: Categorize a completion item without UI or rendering knowledge.
 */
public enum SuggestionKind {
    KEYWORD,
    CLASS_TYPE,
    METHOD,
    FIELD,
    SNIPPET
}
