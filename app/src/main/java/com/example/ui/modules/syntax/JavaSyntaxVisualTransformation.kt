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
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextLowContrast
import com.example.ui.theme.TextMediumContrast

/**
 * Pure UI syntax-highlighting mapper.
 * Responsibility: Convert lexical {@link TokenSpan}s into a Compose {@link AnnotatedString}
 * using the three flat primary colors (Purple, Blue, Green) and Dark Gray neutral tones.
 */
class JavaSyntaxVisualTransformation(
    private val lexer: JavaFastLexer = JavaFastLexer()
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) {
            return TransformedText(AnnotatedString(""), OffsetMapping.Identity)
        }
        val spans: List<TokenSpan> = lexer.tokenize(raw)
        val builder = AnnotatedString.Builder(raw)

        for (span in spans) {
            val style = mapTokenStyle(span.type) ?: continue
            val safeStart = span.start.coerceIn(0, raw.length)
            val safeEnd = span.end.coerceIn(safeStart, raw.length)
            if (safeStart < safeEnd) {
                builder.addStyle(style, safeStart, safeEnd)
            }
        }

        return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
    }

    private fun mapTokenStyle(type: TokenType): SpanStyle? {
        return when (type) {
            // 1. Flat Saturated Purple for Java Keywords & Annotations
            TokenType.KEYWORD -> SpanStyle(
                color = FlatPurpleBright,
                fontWeight = FontWeight.SemiBold
            )
            TokenType.ANNOTATION -> SpanStyle(
                color = FlatPurple,
                fontWeight = FontWeight.Medium
            )

            // 2. Flat Saturated Blue for Types, Classes, and Method Identifiers
            TokenType.TYPE_IDENTIFIER -> SpanStyle(
                color = FlatBlueBright,
                fontWeight = FontWeight.Medium
            )
            TokenType.METHOD_IDENTIFIER -> SpanStyle(
                color = FlatBlue,
                fontWeight = FontWeight.Normal
            )

            // 3. Flat Saturated Green for String, Char, and Numeric Literals
            TokenType.STRING_LITERAL,
            TokenType.CHAR_LITERAL -> SpanStyle(
                color = FlatGreenBright
            )
            TokenType.NUMBER_LITERAL -> SpanStyle(
                color = FlatGreen,
                fontWeight = FontWeight.Medium
            )

            // 4. Neutral Dark Gray tones for comments, delimiters, and operators
            TokenType.COMMENT -> SpanStyle(
                color = TextLowContrast,
                fontStyle = FontStyle.Italic
            )
            TokenType.BRACKET_DELIMITER -> SpanStyle(
                color = FlatPurpleBright,
                fontWeight = FontWeight.Medium
            )
            TokenType.OPERATOR,
            TokenType.PUNCTUATION -> SpanStyle(
                color = TextMediumContrast
            )
            TokenType.IDENTIFIER -> SpanStyle(
                color = TextHighContrast
            )
            TokenType.WHITESPACE -> null
        }
    }
}
