package com.example.core.lsp

import com.example.core.completion.CompletionCandidate
import com.example.core.completion.SuggestionKind
import org.json.JSONArray
import org.json.JSONObject

internal data class LspEdit(val start: Int, val end: Int, val text: String)
internal data class LspEditedText(val text: String, val cursor: Int)

internal object LspEdits {
    fun position(text: String, offset: Int): JSONObject {
        val end = offset.coerceIn(0, text.length)
        var line = 0
        var start = 0
        var i = 0
        while (i < end) {
            if (text[i] == '\r' || text[i] == '\n') {
                if (text[i] == '\r' && i + 1 < end && text[i + 1] == '\n') i++
                line++
                start = i + 1
            }
            i++
        }
        return json("line" to line, "character" to (end - start))
    }

    fun offset(text: String, position: JSONObject): Int {
        val target = position.getInt("line")
        val character = position.getInt("character")
        require(target >= 0 && character >= 0)
        var line = 0
        var start = 0
        while (line < target) {
            while (start < text.length && text[start] != '\n' && text[start] != '\r') start++
            require(start < text.length)
            if (text[start++] == '\r' && start < text.length && text[start] == '\n') start++
            line++
        }
        var end = start
        while (end < text.length && text[end] != '\n' && text[end] != '\r') end++
        require(character <= end - start)
        return start + character
    }

    fun edit(text: String, value: JSONObject): LspEdit {
        val range = value.optJSONObject("range") ?: value.getJSONObject("replace")
        return LspEdit(offset(text, range.getJSONObject("start")), offset(text, range.getJSONObject("end")), value.getString("newText"))
    }

    fun apply(source: String, primary: LspEdit, additional: List<LspEdit>): LspEditedText {
        val edits = (additional + primary).sortedWith(compareBy<LspEdit> { it.start }.thenBy { it.end })
        var previousEnd = 0
        var previous: LspEdit? = null
        for (edit in edits) {
            require(edit.start >= previousEnd && edit.end in edit.start..source.length)
            require(previous?.start != edit.start)
            previousEnd = edit.end
            previous = edit
        }
        val result = StringBuilder(source)
        edits.asReversed().forEach { result.replace(it.start, it.end, it.text) }
        val shift = additional.filter { it.end <= primary.start }.sumOf { it.text.length - (it.end - it.start) }
        return LspEditedText(result.toString(), primary.start + primary.text.length + shift)
    }

    fun applyAll(source: String, edits: List<LspEdit>): String {
        val ordered = edits.sortedWith(compareBy<LspEdit> { it.start }.thenBy { it.end })
        var previousEnd = 0
        var previousStart = -1
        for (edit in ordered) {
            require(edit.start >= previousEnd && edit.end in edit.start..source.length)
            require(edit.start != previousStart) { "Ambiguous overlapping edits" }
            previousStart = edit.start
            previousEnd = edit.end
        }
        val result = StringBuilder(source)
        ordered.asReversed().forEach { result.replace(it.start, it.end, it.text) }
        return result.toString()
    }

    fun prefixStart(text: String, cursor: Int): Int {
        var start = cursor.coerceIn(0, text.length)
        while (start > 0 && (Character.isJavaIdentifierPart(text[start - 1]) || text[start - 1] == '-')) start--
        return start
    }

    /** Convert unexpected snippet proposals to a plain insertion and a single initial caret. */
    private fun plainSnippet(snippet: String): Pair<String, Int> {
        val out = StringBuilder()
        var first = Int.MAX_VALUE
        var caret = -1
        var i = 0
        while (i < snippet.length) {
            val ch = snippet[i++]
            if (ch == '\\' && i < snippet.length) {
                out.append(snippet[i++])
            } else if (ch == '
        val items = when (result) {
            is JSONArray -> result
            is JSONObject -> result.optJSONArray("items")
            else -> null
        } ?: return emptyList()
        val defaults = (result as? JSONObject)?.optJSONObject("itemDefaults")
        return (0 until minOf(items.length(), 300)).mapNotNull { index ->
            runCatching {
                val item = items.getJSONObject(index)
                val snippet = item.optInt("insertTextFormat", defaults?.optInt("insertTextFormat", 1) ?: 1) == 2
                val label = item.getString("label")
                val kindId = item.optInt("kind")
                val fallback = item.optString("filterText").ifEmpty {
                    if (kindId in 2..4) label.substringBefore('(').substringBefore(" : ").trim()
                    else label.substringBefore(" : ").trim()
                }
                val insert = item.optString("insertText", fallback)
                val defaultRange = defaults?.optJSONObject("editRange")
                val rawPrimary = item.optJSONObject("textEdit")?.let { edit(text, it) }
                    ?: defaultRange?.let {
                        edit(text, json("range" to (it.optJSONObject("replace") ?: it), "newText" to item.optString("textEditText", insert)))
                    } ?: LspEdit(prefixStart(text, cursor), cursor, insert)
                val expanded = if (snippet) plainSnippet(rawPrimary.text) else rawPrimary.text to 0
                val primary = rawPrimary.copy(text = expanded.first)
                val extra = item.optJSONArray("additionalTextEdits")
                val additional = if (extra == null) emptyList() else (0 until extra.length()).map { edit(text, extra.getJSONObject(it)) }
                // Validate before exposing a candidate.
                apply(text, primary, additional)
                val kind = when (item.optInt("kind")) {
                    2, 3, 4 -> SuggestionKind.METHOD
                    5, 6, 10, 12, 13, 20, 21 -> SuggestionKind.FIELD
                    14 -> SuggestionKind.KEYWORD
                    15 -> SuggestionKind.SNIPPET
                    else -> SuggestionKind.CLASS_TYPE
                }
                LspCompletionCandidate(label, primary.text, item.optString("detail"), kind, text, cursor, primary, additional, index, expanded.second)
            }.getOrNull()
        }.take(80)
    }
}

internal class LspCompletionCandidate(
    label: String, insert: String, detail: String, kind: SuggestionKind,
    private val source: String, private val cursor: Int,
    private val primary: LspEdit, private val additional: List<LspEdit>, rank: Int, private val caretBack: Int = 0
) : CompletionCandidate(label, insert, detail, "LSP", kind, 0, 1000 - rank) {
    fun applyTo(text: String, offset: Int): LspEditedText? =
        if (text == source && cursor == offset) runCatching {
            LspEdits.apply(text, primary, additional).let { it.copy(cursor = (it.cursor - caretBack).coerceIn(0, it.text.length)) }
        }.getOrNull() else null
}
 && i < snippet.length) {
                val braced = snippet[i] == '{'
                if (braced) i++
                val start = i
                while (i < snippet.length && snippet[i].isDigit()) i++
                val index = snippet.substring(start, i).toIntOrNull()
                require(index != null) { "Unsupported snippet variable" }
                val rank = if (index == 0) Int.MAX_VALUE - 1 else index
                if (rank < first) { first = rank; caret = out.length }
                if (braced) {
                    val end = snippet.indexOf('}', i)
                    require(end >= i) { "Unclosed snippet placeholder" }
                    val body = snippet.substring(i, end)
                    when {
                        body.isEmpty() -> Unit
                        body.startsWith(":") -> out.append(body.substring(1))
                        body.startsWith("|") && body.endsWith("|") -> out.append(body.substring(1, body.length - 1).substringBefore(','))
                        else -> error("Unsupported snippet placeholder")
                    }
                    i = end + 1
                }
            } else out.append(ch)
        }
        return out.toString() to (if (caret < 0) 0 else out.length - caret)
    }

    fun completion(text: String, cursor: Int, result: Any?): List<CompletionCandidate> {
        val items = when (result) {
            is JSONArray -> result
            is JSONObject -> result.optJSONArray("items")
            else -> null
        } ?: return emptyList()
        val defaults = (result as? JSONObject)?.optJSONObject("itemDefaults")
        return (0 until minOf(items.length(), 300)).mapNotNull { index ->
            runCatching {
                val item = items.getJSONObject(index)
                val snippet = item.optInt("insertTextFormat", defaults?.optInt("insertTextFormat", 1) ?: 1) == 2
                val label = item.getString("label")
                val kindId = item.optInt("kind")
                val fallback = item.optString("filterText").ifEmpty {
                    if (kindId in 2..4) label.substringBefore('(').substringBefore(" : ").trim()
                    else label.substringBefore(" : ").trim()
                }
                val insert = item.optString("insertText", fallback)
                val defaultRange = defaults?.optJSONObject("editRange")
                val rawPrimary = item.optJSONObject("textEdit")?.let { edit(text, it) }
                    ?: defaultRange?.let {
                        edit(text, json("range" to (it.optJSONObject("replace") ?: it), "newText" to item.optString("textEditText", insert)))
                    } ?: LspEdit(prefixStart(text, cursor), cursor, insert)
                val expanded = if (snippet) plainSnippet(rawPrimary.text) else rawPrimary.text to 0
                val primary = rawPrimary.copy(text = expanded.first)
                val extra = item.optJSONArray("additionalTextEdits")
                val additional = if (extra == null) emptyList() else (0 until extra.length()).map { edit(text, extra.getJSONObject(it)) }
                // Validate before exposing a candidate.
                apply(text, primary, additional)
                val kind = when (item.optInt("kind")) {
                    2, 3, 4 -> SuggestionKind.METHOD
                    5, 6, 10, 12, 13, 20, 21 -> SuggestionKind.FIELD
                    14 -> SuggestionKind.KEYWORD
                    15 -> SuggestionKind.SNIPPET
                    else -> SuggestionKind.CLASS_TYPE
                }
                LspCompletionCandidate(label, primary.text, item.optString("detail"), kind, text, cursor, primary, additional, index, expanded.second)
            }.getOrNull()
        }.take(80)
    }
}

internal class LspCompletionCandidate(
    label: String, insert: String, detail: String, kind: SuggestionKind,
    private val source: String, private val cursor: Int,
    private val primary: LspEdit, private val additional: List<LspEdit>, rank: Int
) : CompletionCandidate(label, insert, detail, "LSP", kind, 0, 1000 - rank) {
    fun applyTo(text: String, offset: Int): LspEditedText? =
        if (text == source && cursor == offset) runCatching { LspEdits.apply(text, primary, additional) }.getOrNull() else null
}
