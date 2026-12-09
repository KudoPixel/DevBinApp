package com.example.ui.modules.editor

import com.example.core.lexer.JavaFastLexer
import com.example.core.lexer.TokenSpan

internal class EditorLineIndex(
    val text: String,
    val lineStarts: IntArray,
    val maxLineCharLength: Int
) {
    val lineCount: Int get() = lineStarts.size
    private val cachedLines = arrayOfNulls<String>(lineStarts.size)
    private val cachedTokens = arrayOfNulls<List<TokenSpan>>(lineStarts.size)

    fun lineStart(lineNumber1Based: Int): Int {
        val idx = (lineNumber1Based - 1).coerceIn(0, lineStarts.size - 1)
        return lineStarts[idx]
    }

    fun lineEnd(lineNumber1Based: Int): Int {
        val idx = (lineNumber1Based - 1).coerceIn(0, lineStarts.size - 1)
        return if (idx + 1 < lineStarts.size) {
            val nextStart = lineStarts[idx + 1]
            if (nextStart > 0 && text[nextStart - 1] == '\n') nextStart - 1 else nextStart
        } else {
            text.length
        }
    }

    fun getLineText(lineNumber1Based: Int): String {
        val idx = (lineNumber1Based - 1).coerceIn(0, lineStarts.size - 1)
        val existing = cachedLines[idx]
        if (existing != null) return existing
        val start = lineStarts[idx]
        val end = if (idx + 1 < lineStarts.size) {
            val nextStart = lineStarts[idx + 1]
            if (nextStart > 0 && text[nextStart - 1] == '\n') nextStart - 1 else nextStart
        } else {
            text.length
        }
        val slice = if (start < end) text.substring(start, end) else ""
        cachedLines[idx] = slice
        return slice
    }

    fun getLineTokens(lineNumber1Based: Int, lexer: JavaFastLexer): List<TokenSpan> {
        val idx = (lineNumber1Based - 1).coerceIn(0, lineStarts.size - 1)
        val existing = cachedTokens[idx]
        if (existing != null) return existing
        val lineStr = getLineText(lineNumber1Based)
        val tokens = if (lineStr.isEmpty()) emptyList() else lexer.tokenize(lineStr)
        cachedTokens[idx] = tokens
        return tokens
    }

    // Reuse unchanged line strings and syntax spans after a localized edit.
    fun updated(newText: String): EditorLineIndex {
        if (text == newText) return this
        val limit = minOf(text.length, newText.length)
        var prefix = 0
        while (prefix < limit && text[prefix] == newText[prefix]) prefix++
        var suffix = 0
        while (suffix < limit - prefix &&
            text[text.length - 1 - suffix] == newText[newText.length - 1 - suffix]) suffix++
        val startLine = lineAndColumnAt(prefix).first - 1
        val startOffset = lineStarts[startLine]
        val oldSuffixStart = text.length - suffix
        // Reuse only complete, unchanged suffix lines.
        var tailLine = startLine + 1
        while (tailLine < lineStarts.size && lineStarts[tailLine] <= oldSuffixStart) tailLine++
        val delta = newText.length - text.length
        val newTailStart = if (tailLine < lineStarts.size) lineStarts[tailLine] + delta else newText.length
        val starts = ArrayList<Int>(lineStarts.size + 8)
        for (i in 0..startLine) starts.add(lineStarts[i])
        for (i in startOffset until newTailStart) {
            if (newText[i] == '\n') starts.add(i + 1)
        }
        for (i in tailLine until lineStarts.size) {
            val offset = lineStarts[i] + delta
            if (offset > starts.last()) starts.add(offset)
        }
        val offsets = starts.toIntArray()
        var maxLength = 0
        for (i in offsets.indices) {
            val end = if (i + 1 < offsets.size) offsets[i + 1] - 1 else newText.length
            maxLength = maxOf(maxLength, end - offsets[i])
        }
        val next = EditorLineIndex(newText, offsets, maxLength)
        for (i in 0 until startLine) {
            next.cachedLines[i] = cachedLines[i]
            next.cachedTokens[i] = cachedTokens[i]
        }
        for (i in tailLine until lineStarts.size) {
            val newIndex = offsets.size - (lineStarts.size - i)
            if (newIndex in offsets.indices && offsets[newIndex] == lineStarts[i] + delta) {
                next.cachedLines[newIndex] = cachedLines[i]
                next.cachedTokens[newIndex] = cachedTokens[i]
            }
        }
        return next
    }

    fun lineAndColumnAt(offset: Int): Pair<Int, Int> {
        val safeOffset = offset.coerceIn(0, text.length)
        var low = 0
        var high = lineStarts.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lineStarts[mid] <= safeOffset) {
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        val lineIdx = high.coerceAtLeast(0)
        return (lineIdx + 1) to (safeOffset - lineStarts[lineIdx] + 1)
    }
}

internal fun buildEditorLineIndex(text: String): EditorLineIndex {
    val len = text.length
    var count = 1
    for (i in 0 until len) {
        if (text[i] == '\n') count++
    }
    val starts = IntArray(count)
    starts[0] = 0
    var lineIdx = 1
    var prevStart = 0
    var maxLineChars = 0
    for (i in 0 until len) {
        if (text[i] == '\n') {
            val lineLen = i - prevStart
            if (lineLen > maxLineChars) maxLineChars = lineLen
            starts[lineIdx++] = i + 1
            prevStart = i + 1
        }
    }
    val tailLen = len - prevStart
    if (tailLen > maxLineChars) maxLineChars = tailLen
    return EditorLineIndex(text, starts, maxLineChars)
}

