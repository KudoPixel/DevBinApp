package com.example.core.lsp

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI

enum class LanguageAction(val title: String, internal val method: String, internal val capability: String) {
    HOVER("Symbol information", "textDocument/hover", "hoverProvider"),
    DEFINITION("Go to definition", "textDocument/definition", "definitionProvider"),
    REFERENCES("Find references", "textDocument/references", "referencesProvider"),
    RENAME("Rename symbol", "textDocument/rename", "renameProvider"),
    FIXES("Code actions", "textDocument/codeAction", "codeActionProvider"),
    FORMAT("Format with language server", "textDocument/formatting", "documentFormattingProvider")
}

data class LanguageLocation(val path: String, val line: Int, val column: Int)
data class LanguageFileChange(val path: String, val before: String, val after: String)
data class LanguageChoice(val title: String, val changes: List<LanguageFileChange>)
data class LanguagePanel(
    val title: String,
    val message: String = "",
    val locations: List<LanguageLocation> = emptyList(),
    val choices: List<LanguageChoice> = emptyList()
)

internal object LspActions {
    fun relative(root: File, uri: String): String? = runCatching {
        val file = File(URI(uri)).canonicalFile
        val parent = root.canonicalFile
        if (!file.path.startsWith(parent.path + File.separator) || !file.isFile) null
        else file.relativeTo(parent).invariantSeparatorsPath
    }.getOrNull()

    fun locations(root: File, result: Any?): List<LanguageLocation> {
        val values = when (result) {
            is JSONObject -> JSONArray().put(result)
            is JSONArray -> result
            else -> JSONArray()
        }
        return (0 until minOf(values.length(), 500)).mapNotNull { i ->
            runCatching {
                val location = values.getJSONObject(i)
                val path = relative(root, location.optString("targetUri", location.optString("uri"))) ?: return@runCatching null
                val range = location.optJSONObject("targetSelectionRange") ?: location.getJSONObject("range")
                val start = range.getJSONObject("start")
                LanguageLocation(path, start.getInt("line"), start.getInt("character"))
            }.getOrNull()
        }.distinct()
    }

    fun hover(result: Any?): String {
        val contents = (result as? JSONObject)?.opt("contents") ?: return ""
        fun render(value: Any?): String = when (value) {
            is JSONObject -> value.optString("value")
            is JSONArray -> (0 until value.length()).joinToString("\n\n") { render(value.opt(it)) }
            is String -> value
            else -> ""
        }
        return render(contents).take(16_000)
    }

    fun workspaceChanges(root: File, edit: JSONObject, source: (String) -> String?): List<LanguageFileChange> {
        val grouped = linkedMapOf<String, MutableList<JSONObject>>()
        fun add(uri: String, edits: JSONArray) {
            val path = relative(root, uri) ?: error("Edit target is outside the current project or is not a file")
            val list = grouped.getOrPut(path) { mutableListOf() }
            require(edits.length() <= 10_000) { "Too many edits" }
            for (i in 0 until edits.length()) list.add(edits.getJSONObject(i))
        }
        val changes = edit.optJSONObject("changes")
        val documents = edit.optJSONArray("documentChanges")
        if (documents != null) {
            for (i in 0 until documents.length()) {
                val doc = documents.getJSONObject(i)
                require(!doc.has("kind")) { "File creation, deletion and renaming are not supported" }
                add(doc.getJSONObject("textDocument").getString("uri"), doc.getJSONArray("edits"))
            }
        } else if (changes != null) {
            for (uri in changes.keys()) add(uri, changes.getJSONArray(uri))
        }
        require(grouped.size <= 100) { "Too many changed files" }
        return grouped.mapNotNull { (path, edits) ->
            val before = source(path) ?: error("Cannot read $path")
            val after = LspEdits.applyAll(before, edits.map { LspEdits.edit(before, it) })
            if (before == after) null else LanguageFileChange(path, before, after)
        }
    }
}
