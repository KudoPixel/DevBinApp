package com.example.core.lexer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * High-speed O(N) single-pass Java lexical scanner.
 * Responsibility: Convert a raw CharSequence into an ordered list of {@link TokenSpan}s.
 * Zero knowledge of colors, UI frameworks, or editor state.
 */
public final class JavaFastLexer {

    private static final Set<String> JAVA_KEYWORDS = new HashSet<>(Arrays.asList(
            "abstract", "assert", "break", "case", "catch", "class", "const", "continue",
            "default", "do", "else", "enum", "extends", "final", "finally", "for",
            "goto", "if", "implements", "import", "instanceof", "interface", "native",
            "new", "package", "private", "protected", "public", "return", "static",
            "strictfp", "super", "switch", "synchronized", "this", "throw", "throws",
            "transient", "try", "volatile", "while", "true", "false", "null", "var", "record", "sealed"
    ));

    private static final Set<String> PRIMITIVE_TYPES = new HashSet<>(Arrays.asList(
            "boolean", "byte", "char", "double", "float", "int", "long", "short", "void"
    ));

    public List<TokenSpan> tokenize(CharSequence source) {
        if (source == null || source.length() == 0) {
            return Collections.emptyList();
        }

        final int length = source.length();
        final List<TokenSpan> tokens = new ArrayList<>(Math.max(16, length / 6));
        int i = 0;

        while (i < length) {
            char c = source.charAt(i);

            // 1. Whitespace run
            if (Character.isWhitespace(c)) {
                int start = i;
                while (i < length && Character.isWhitespace(source.charAt(i))) {
                    i++;
                }
                tokens.add(new TokenSpan(start, i, TokenType.WHITESPACE));
                continue;
            }

            // 2. Single-line or multi-line comment
            if (c == '/' && i + 1 < length) {
                char next = source.charAt(i + 1);
                if (next == '/') {
                    int start = i;
                    i += 2;
                    while (i < length && source.charAt(i) != '\n') {
                        i++;
                    }
                    tokens.add(new TokenSpan(start, i, TokenType.COMMENT));
                    continue;
                } else if (next == '*') {
                    int start = i;
                    i += 2;
                    while (i < length) {
                        if (source.charAt(i) == '*' && i + 1 < length && source.charAt(i + 1) == '/') {
                            i += 2;
                            break;
                        }
                        i++;
                    }
                    tokens.add(new TokenSpan(start, i, TokenType.COMMENT));
                    continue;
                }
            }

            // 3. Annotation (@Override, @NonNull, etc.)
            if (c == '@') {
                int start = i;
                i++;
                while (i < length && (Character.isJavaIdentifierPart(source.charAt(i)) || source.charAt(i) == '.')) {
                    i++;
                }
                tokens.add(new TokenSpan(start, i, TokenType.ANNOTATION));
                continue;
            }

            // 4. String literal
            if (c == '"') {
                int start = i;
                i++;
                while (i < length) {
                    char ch = source.charAt(i);
                    if (ch == '\\' && i + 1 < length) {
                        i += 2;
                        continue;
                    }
                    i++;
                    if (ch == '"' || ch == '\n') {
                        break;
                    }
                }
                tokens.add(new TokenSpan(start, i, TokenType.STRING_LITERAL));
                continue;
            }

            // 5. Character literal
            if (c == '\'') {
                int start = i;
                i++;
                while (i < length) {
                    char ch = source.charAt(i);
                    if (ch == '\\' && i + 1 < length) {
                        i += 2;
                        continue;
                    }
                    i++;
                    if (ch == '\'' || ch == '\n') {
                        break;
                    }
                }
                tokens.add(new TokenSpan(start, i, TokenType.CHAR_LITERAL));
                continue;
            }

            // 6. Numeric literal (decimal, hex, binary, float)
            if (Character.isDigit(c)) {
                int start = i;
                i++;
                while (i < length) {
                    char ch = source.charAt(i);
                    if (Character.isLetterOrDigit(ch) || ch == '.' || ch == '_') {
                        i++;
                    } else {
                        break;
                    }
                }
                tokens.add(new TokenSpan(start, i, TokenType.NUMBER_LITERAL));
                continue;
            }

            // 7. Identifier, Keyword, Type, or Method call/declaration
            if (Character.isJavaIdentifierStart(c)) {
                int start = i;
                i++;
                while (i < length && Character.isJavaIdentifierPart(source.charAt(i))) {
                    i++;
                }
                TokenType tokenType;
                if (Character.isUpperCase(c)) {
                    tokenType = TokenType.TYPE_IDENTIFIER;
                } else {
                    int wordLen = i - start;
                    if (wordLen >= 2 && wordLen <= 12 && c >= 'a' && c <= 'z') {
                        String word = source.subSequence(start, i).toString();
                        if (JAVA_KEYWORDS.contains(word)) {
                            tokenType = TokenType.KEYWORD;
                        } else if (PRIMITIVE_TYPES.contains(word)) {
                            tokenType = TokenType.TYPE_IDENTIFIER;
                        } else if (isFollowedByOpenParen(source, i, length)) {
                            tokenType = TokenType.METHOD_IDENTIFIER;
                        } else {
                            tokenType = TokenType.IDENTIFIER;
                        }
                    } else if (isFollowedByOpenParen(source, i, length)) {
                        tokenType = TokenType.METHOD_IDENTIFIER;
                    } else {
                        tokenType = TokenType.IDENTIFIER;
                    }
                }
                tokens.add(new TokenSpan(start, i, tokenType));
                continue;
            }

            // 8. Brackets and structural delimiters
            if (c == '{' || c == '}' || c == '(' || c == ')' || c == '[' || c == ']') {
                tokens.add(new TokenSpan(i, i + 1, TokenType.BRACKET_DELIMITER));
                i++;
                continue;
            }

            // 9. Punctuation
            if (c == ';' || c == ',' || c == '.') {
                tokens.add(new TokenSpan(i, i + 1, TokenType.PUNCTUATION));
                i++;
                continue;
            }

            // 10. Operators
            tokens.add(new TokenSpan(i, i + 1, TokenType.OPERATOR));
            i++;
        }

        return tokens;
    }

    private static boolean isFollowedByOpenParen(CharSequence source, int index, int length) {
        int probe = index;
        while (probe < length) {
            char ch = source.charAt(probe);
            if (ch == ' ' || ch == '\t') {
                probe++;
            } else {
                return ch == '(';
            }
        }
        return false;
    }
}
