package com.example.core.lsp

import com.example.core.analyzer.CodeDiagnostic
import com.example.core.completion.CompletionCandidate
import com.example.core.completion.JavaSignatureHelpEngine
import com.example.core.tabbuffer.TabBufferItem
import com.example.core.toolchain.ToolchainProcessBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** One active workspace/language session; a failed server never disables the internal editor. */
internal class LanguageService(
    private val files: File,
    private val onDiagnostics: (File, String, String, List<CodeDiagnostic>) -> Unit,
    private val onError: (String) -> Unit
) : AutoCloseable {
    data class Result(
        val prefix: String,
        val candidates: List<CompletionCandidate>,
        val signature: JavaSignatureHelpEngine.Help?
    )

    private data class Document(val tab: TabBufferItem, val uri: String, val version: Int)
    private var session: Session? = null
    private var failedKey = ""
    private var retryAt = 0L
    @Volatile private var disposed = false

    @Synchronized fun query(project: File?, active: TabBufferItem?, tabs: List<TabBufferItem>,
        complete: Boolean): Result? {
        if (disposed) return null
        val server = active?.let { LanguageServer.forExtension(it.extension) }
        if (project == null || active == null || server == null || !server.installed(files)) {
            stopSession()
            return null
        }
        val root = project.canonicalFile
        val uri = uri(root, active.id) ?: return null
        val key = root.path + ":" + server.packageName
        if (key == failedKey && android.os.SystemClock.elapsedRealtime() < retryAt) return null
        try {
            var current = session
            if (current == null || current.root != root || current.server != server || !current.rpc.alive) {
                stopSession()
                current = Session(root, server)
                session = current
                current.initialize()
            }
            current.sync(tabs, active)
            val content = active.content
            val position = LspEdits.position(content, active.cursorIndex)
            val params = json("textDocument" to json("uri" to uri), "position" to position)
            val candidates = if (complete && current.supports("completionProvider")) {
                LspEdits.completion(content, active.cursorIndex,
                    runCatching { current.rpc.request("textDocument/completion", params, 5) }.getOrNull())
            } else emptyList()
            val signature = if (current.supports("signatureHelpProvider")) {
                val response = runCatching { current.rpc.request("textDocument/signatureHelp", params, 3) }.getOrNull() as? JSONObject
                signature(content, active.cursorIndex, response)
            } else null
            return Result(content.substring(LspEdits.prefixStart(content, active.cursorIndex), active.cursorIndex), candidates, signature)
        } catch (e: Exception) {
            stopSession()
            failedKey = key
            retryAt = android.os.SystemClock.elapsedRealtime() + 15_000
            onError("${server.title}: ${e.cause?.message ?: e.message ?: "Connection failed"}")
            return null
        }
    }

    @Synchronized fun reset() {
        stopSession()
        failedKey = ""
        retryAt = 0
    }

    override fun close() {
        disposed = true
        synchronized(this) { stopSession() }
    }

    private fun stopSession() {
        val previous = session
        session = null
        previous?.close()
    }

    private fun uri(root: File, path: String): String? = runCatching {
        val file = File(root, path).canonicalFile
        if (!file.path.startsWith(root.path + File.separator)) null else fileUri(file)
    }.getOrNull()

    private fun fileUri(file: File): String =
        java.net.URI("file", "", file.absolutePath, null).toASCIIString()

    private inner class Session(val root: File, val server: LanguageServer) : AutoCloseable {
        private val documents = ConcurrentHashMap<String, Document>()
        private var version = 0
        private var capabilities = JSONObject()
        private var syncKind = 1
        private val folder = json("uri" to fileUri(root), "name" to root.name)
        private val settings = json("java" to json("import" to json("gradle" to json("enabled" to true))))
        private val process = ToolchainProcessBuilder.create(root, server.command(files, root)).start()
        val rpc = LspRpc(process, ::notification, ::serverRequest)

        fun initialize() {
            val result = rpc.request("initialize", json(
                "processId" to android.os.Process.myPid(),
                "clientInfo" to json("name" to "DevBin"),
                "rootUri" to folder.getString("uri"),
                "rootPath" to root.absolutePath,
                "workspaceFolders" to JSONArray().put(folder),
                "capabilities" to json(
                    "general" to json("positionEncodings" to JSONArray().put("utf-16")),
                    "workspace" to json("configuration" to true, "workspaceFolders" to true, "applyEdit" to false),
                    "textDocument" to json(
                        "synchronization" to json("didSave" to true),
                        "completion" to json("completionItem" to json("snippetSupport" to false)),
                        "publishDiagnostics" to json("versionSupport" to true),
                        "signatureHelp" to json("signatureInformation" to json("parameterInformation" to json("labelOffsetSupport" to true)))
                    )
                ),
                "initializationOptions" to json("settings" to settings)
            ), 45) as? JSONObject ?: error("Invalid initialize response")
            capabilities = result.getJSONObject("capabilities")
            val encoding = capabilities.optString("positionEncoding", "utf-16")
            require(encoding == "utf-16") { "Unsupported LSP position encoding: $encoding" }
            syncKind = capabilities.optJSONObject("textDocumentSync")?.optInt("change", 0)
                ?: capabilities.optInt("textDocumentSync", 0)
            rpc.notify("initialized", JSONObject())
            rpc.notify("workspace/didChangeConfiguration", json("settings" to settings))
        }

        fun supports(name: String): Boolean = when (val value = capabilities.opt(name)) {
            is Boolean -> value
            is JSONObject -> true
            else -> false
        }

        fun sync(tabs: List<TabBufferItem>, active: TabBufferItem) {
            val wanted = (tabs + active).distinctBy { it.id }
                .filter { LanguageServer.forExtension(it.extension) == server }
                .mapNotNull { tab -> uri(root, tab.id)?.let { it to tab } }.toMap()
            for (old in documents.keys.toList()) {
                if (old !in wanted) {
                    documents.remove(old)
                    rpc.notify("textDocument/didClose", json("textDocument" to json("uri" to old)))
                }
            }
            for ((uri, tab) in wanted) {
                val old = documents[uri]
                if (old == null) {
                    val doc = Document(tab, uri, ++version)
                    documents[uri] = doc
                    rpc.notify("textDocument/didOpen", json("textDocument" to json(
                        "uri" to uri, "languageId" to LanguageServer.languageId(tab.extension),
                        "version" to doc.version, "text" to tab.content)))
                } else if (old.tab.content != tab.content) {
                    if (syncKind == 0) {
                        rpc.notify("textDocument/didClose", json("textDocument" to json("uri" to uri)))
                        val doc = Document(tab, uri, ++version)
                        documents[uri] = doc
                        rpc.notify("textDocument/didOpen", json("textDocument" to json(
                            "uri" to uri, "languageId" to LanguageServer.languageId(tab.extension),
                            "version" to doc.version, "text" to tab.content)))
                    } else {
                        val doc = Document(tab, uri, ++version)
                        documents[uri] = doc
                        val change = json("text" to tab.content)
                        if (syncKind == 2) change.put("range", json(
                            "start" to LspEdits.position(old.tab.content, 0),
                            "end" to LspEdits.position(old.tab.content, old.tab.content.length)))
                        rpc.notify("textDocument/didChange", json("textDocument" to json(
                            "uri" to uri, "version" to doc.version), "contentChanges" to JSONArray().put(change)))
                    }
                }
                if (old != null && old.tab.isModified && !tab.isModified) {
                    val save = capabilities.optJSONObject("textDocumentSync")?.opt("save")
                    if (save == true || save is JSONObject) {
                        val params = json("textDocument" to json("uri" to uri))
                        if (save is JSONObject && save.optBoolean("includeText")) params.put("text", tab.content)
                        rpc.notify("textDocument/didSave", params)
                    }
                }
                documents.computeIfPresent(uri) { _, doc -> doc.copy(tab = tab) }
            }
        }

        private fun notification(method: String, params: JSONObject) {
            if (method != "textDocument/publishDiagnostics") return
            val rawUri = params.optString("uri")
            val normalized = runCatching { fileUri(File(java.net.URI(rawUri))) }.getOrDefault(rawUri)
            val doc = documents[normalized] ?: return
            if (params.has("version") && !params.isNull("version") && params.optInt("version") != doc.version) return
            val values = params.optJSONArray("diagnostics") ?: JSONArray()
            val diagnostics = (0 until minOf(values.length(), 500)).mapNotNull { i ->
                runCatching {
                    val item = values.getJSONObject(i)
                    val start = item.getJSONObject("range").getJSONObject("start")
                    val severity = when (item.optInt("severity", 1)) {
                        1 -> CodeDiagnostic.Severity.ERROR
                        2 -> CodeDiagnostic.Severity.WARNING
                        else -> CodeDiagnostic.Severity.INFO
                    }
                    CodeDiagnostic(severity, item.getString("message"), start.getInt("line") + 1, start.getInt("character") + 1)
                }.getOrNull()
            }
            onDiagnostics(root, doc.tab.id, doc.tab.content, diagnostics)
        }

        private fun serverRequest(method: String, params: JSONObject): Any? = when (method) {
            "workspace/workspaceFolders" -> JSONArray().put(folder)
            "workspace/configuration" -> {
                val items = params.optJSONArray("items") ?: JSONArray()
                JSONArray().apply {
                    for (i in 0 until items.length()) {
                        var value: Any? = settings
                        val section = items.getJSONObject(i).optString("section")
                        if (section.isNotEmpty()) for (part in section.split('.')) value = (value as? JSONObject)?.opt(part)
                        put(value ?: JSONObject.NULL)
                    }
                }
            }
            "client/registerCapability", "client/unregisterCapability", "window/workDoneProgress/create", "window/showMessageRequest" -> null
            "workspace/applyEdit" -> json("applied" to false, "failureReason" to "Server-initiated edits require explicit user action")
            else -> throw UnsupportedOperationException(method)
        }

        override fun close() {
            if (rpc.alive) {
                documents.keys.forEach { runCatching { rpc.notify("textDocument/didClose", json("textDocument" to json("uri" to it))) } }
                runCatching { rpc.request("shutdown", seconds = 1) }
                runCatching { rpc.notify("exit") }
            }
            runCatching { rpc.close() }
            documents.clear()
        }
    }

    private fun signature(text: String, cursor: Int, result: JSONObject?): JavaSignatureHelpEngine.Help? {
        val list = result?.optJSONArray("signatures") ?: return null
        val signatures = (0 until minOf(list.length(), 30)).mapNotNull { i ->
            runCatching {
                val item = list.getJSONObject(i)
                val label = item.getString("label")
                val params = item.optJSONArray("parameters") ?: JSONArray()
                val names = (0 until params.length()).map { j ->
                    when (val value = params.getJSONObject(j).get("label")) {
                        is JSONArray -> label.substring(value.getInt(0), value.getInt(1))
                        else -> value.toString()
                    }
                }
                JavaSignatureHelpEngine.Signature(label.substringBefore('('), "", names)
            }.getOrNull()
        }
        if (signatures.isEmpty()) return null
        val selected = result.optInt("activeSignature", 0).coerceIn(0, signatures.lastIndex)
        val active = list.optJSONObject(selected)?.optInt("activeParameter", result.optInt("activeParameter", 0)) ?: 0
        return JavaSignatureHelpEngine.fromLanguageServer(text, cursor, signatures, selected, active)
    }
}
