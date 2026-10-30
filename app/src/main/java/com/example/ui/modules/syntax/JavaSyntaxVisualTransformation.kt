package com.example.ui.modules.syntax

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.example.core.lexer.JavaFastLexer
import com.example.core.lexer.TokenSpan
import com.example.core.lexer.TokenType
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatBlueBright
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatGreenBright
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatPurpleBright
import com.example.ui.theme.TextLowContrast
import com.example.ui.theme.TextMediumContrast

/**
 * High-performance UI syntax-highlighting mapper with memoization and span coalescing.
 * Responsibility:
 * 1. Convert lexical [TokenSpan]s into a Compose [AnnotatedString] using shared singleton [SpanStyle]s.
 * 2. Omit redundant styles for plain identifiers/whitespace (which already match the base TextStyle),
 *    and coalesce adjacent identical styles to minimize MultiParagraph span layout overhead on large files.
 * 3. Cache the last [TransformedText] so cursor movement, scrolling, and UI state updates return in O(1)
 *    with zero allocations and preserve Compose's internal text layout cache.
 */
class JavaSyntaxVisualTransformation(
    private val lexer: JavaFastLexer = JavaFastLexer()
) : VisualTransformation {

    @Volatile
    private var cachedRawText: String? = null

    @Volatile
    private var cachedRawHash: Int = 0

    @Volatile
    private var cachedTransformed: TransformedText? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) {
            return EMPTY_TRANSFORMED_TEXT
        }

        val rawHash = raw.hashCode()
        val prevRaw = cachedRawText
        val prevTransformed = cachedTransformed
        if (prevTransformed != null && prevRaw != null && raw.length == prevRaw.length && rawHash == cachedRawHash && raw == prevRaw) {
            return prevTransformed
        }

        val spans: List<TokenSpan> = lexer.tokenize(raw)
        val builder = AnnotatedString.Builder(raw)
        val rawLen = raw.length

        var pendingStyle: SpanStyle? = null
        var pendingStart = -1
        var pendingEnd = -1

        for (i in 0 until spans.size) {
            val span = spans[i]
            val style = mapTokenStyle(span.type) ?: continue
            val safeStart = span.start.coerceIn(0, rawLen)
            val safeEnd = span.end.coerceIn(safeStart, rawLen)
            if (safeStart >= safeEnd) continue

            if (pendingStyle != null &&
                pendingStyle === style &&
                canMergeAcrossGap(raw, pendingEnd, safeStart, style)
            ) {
                pendingEnd = safeEnd
            } else {
                if (pendingStyle != null && pendingStart < pendingEnd) {
                    builder.addStyle(pendingStyle, pendingStart, pendingEnd)
                }
                pendingStyle = style
                pendingStart = safeStart
                pendingEnd = safeEnd
            }
        }

        if (pendingStyle != null && pendingStart < pendingEnd) {
            builder.addStyle(pendingStyle, pendingStart, pendingEnd)
        }

        val result = TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
        cachedRawText = raw
        cachedRawHash = rawHash
        cachedTransformed = result
        return result
    }

    private fun canMergeAcrossGap(raw: String, prevEnd: Int, nextStart: Int, style: SpanStyle): Boolean {
        if (prevEnd == nextStart) return true
        if (nextStart < prevEnd || nextStart - prevEnd > 8 || style.fontStyle == FontStyle.Italic) {
            return false
        }
        for (idx in prevEnd until nextStart) {
            if (raw[idx] != ' ') {
                return false
            }
        }
        return true
    }

    private fun mapTokenStyle(type: TokenType): SpanStyle? {
        return when (type) {
            // 1. Flat Saturated Purple for Java Keywords & Annotations
            TokenType.KEYWORD -> KEYWORD_STYLE
            TokenType.ANNOTATION -> ANNOTATION_STYLE

            // 2. Flat Saturated Blue for Types, Classes, and Method Identifiers
            TokenType.TYPE_IDENTIFIER -> TYPE_IDENTIFIER_STYLE
            TokenType.METHOD_IDENTIFIER -> METHOD_IDENTIFIER_STYLE

            // 3. Flat Saturated Green for String, Char, and Numeric Literals
            TokenType.STRING_LITERAL,
            TokenType.CHAR_LITERAL -> STRING_LITERAL_STYLE
            TokenType.NUMBER_LITERAL -> NUMBER_LITERAL_STYLE

            // 4. Neutral Dark Gray tones for comments, delimiters, and operators
            TokenType.COMMENT -> COMMENT_STYLE
            TokenType.BRACKET_DELIMITER -> BRACKET_DELIMITER_STYLE
            TokenType.OPERATOR,
            TokenType.PUNCTUATION -> OPERATOR_PUNCTUATION_STYLE

            // Plain identifiers and whitespace use the editor's base TextStyle (TextHighContrast)
            TokenType.IDENTIFIER,
            TokenType.WHITESPACE -> null
        }
    }

    companion object {
        private val EMPTY_TRANSFORMED_TEXT = TransformedText(AnnotatedString(""), OffsetMapping.Identity)

        private val KEYWORD_STYLE = SpanStyle(
            color = FlatPurpleBright,
            fontWeight = FontWeight.SemiBold
        )
        private val ANNOTATION_STYLE = SpanStyle(
            color = FlatPurple,
            fontWeight = FontWeight.Medium
        )
        private val TYPE_IDENTIFIER_STYLE = SpanStyle(
            color = FlatBlueBright,
            fontWeight = FontWeight.Medium
        )
        private val METHOD_IDENTIFIER_STYLE = SpanStyle(
            color = FlatBlue,
            fontWeight = FontWeight.Normal
        )
        private val STRING_LITERAL_STYLE = SpanStyle(
            color = FlatGreenBright
        )
        private val NUMBER_LITERAL_STYLE = SpanStyle(
            color = FlatGreen,
            fontWeight = FontWeight.Medium
        )
        private val COMMENT_STYLE = SpanStyle(
            color = TextLowContrast,
            fontStyle = FontStyle.Italic
        )
        private val BRACKET_DELIMITER_STYLE = SpanStyle(
            color = FlatPurpleBright,
            fontWeight = FontWeight.Medium
        )
        private val OPERATOR_PUNCTUATION_STYLE = SpanStyle(
            color = TextMediumContrast
        )
    }
}
