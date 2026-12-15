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
                // The client advertises plain text insertion; unsupported snippet items are omitted.
                if (item.optInt("insertTextFormat", defaults?.optInt("insertTextFormat", 1) ?: 1) != 1) return@runCatching null
                val label = item.getString("label")
                val insert = item.optString("insertText", label)
                val defaultRange = defaults?.optJSONObject("editRange")
                val primary = item.optJSONObject("textEdit")?.let { edit(text, it) }
                    ?: defaultRange?.let {
                        edit(text, json("range" to (it.optJSONObject("replace") ?: it), "newText" to item.optString("textEditText", insert)))
                    } ?: LspEdit(prefixStart(text, cursor), cursor, insert)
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
                LspCompletionCandidate(label, primary.text, item.optString("detail"), kind, text, cursor, primary, additional, index)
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
