package com.example.core.lsp

import com.example.core.analyzer.CodeDiagnostic
import com.example.core.completion.CompletionCandidate
import com.example.core.completion.JavaSignatureHelpEngine
import com.example.core.tabbuffer.TabBufferItem
import com.example.core.toolchain.ToolchainProcessBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Owns the active workspace/language session and document synchronization. */
internal class LanguageService(
    private val files: File,
    private val onDiagnostics: (File, String, String, List<CodeDiagnostic>) -> Unit,
    private val onError: (String) -> Unit,
    private val onStatus: (File, LanguageServer, String?) -> Unit = { _, _, _ -> }
) : AutoCloseable {
    data class Result(
        val prefix: String,
        val candidates: List<CompletionCandidate>,
        val signature: JavaSignatureHelpEngine.Help?,
        val ready: Boolean
    )

    private data class Document(val tab: TabBufferItem, val uri: String, val version: Int)
    private var session: Session? = null
    private var failedKey = ""
    private var retryAt = 0L
    @Volatile private var disposed = false

    @Synchronized fun query(project: File?, active: TabBufferItem?, tabs: List<TabBufferItem>,
        complete: Boolean, isCancelled: () -> Boolean = { false }): Result? {
        if (disposed || isCancelled()) return null
        val server = active?.let { LanguageServer.forExtension(it.extension) }
        if (project == null || active == null || server == null) {
            stopSession()
            return null
        }
        if (!server.installed(files)) {
            stopSession()
            onStatus(project.canonicalFile, server, "${server.title} is not installed")
            return null
        }
        val root = project.canonicalFile
        val uri = uri(root, active.id) ?: run {
            stopSession()
            onError("Document is outside the language server workspace: ${active.id}")
            onStatus(root, server, "Language server document is outside the workspace")
            return null
        }
        val key = root.path + ":" + server.packageName
        if (key == failedKey && android.os.SystemClock.elapsedRealtime() < retryAt) return null
        try {
            var current = session
            if (current == null || current.root != root || current.server != server || !current.rpc.alive) {
                stopSession()
                onStatus(root, server, "Starting ${server.title}…")
                android.util.Log.i("DevBinLSP", "Starting ${server.title} for ${root.path}")
                current = Session(root, server)
                session = current
                current.initialize()
                failedKey = ""
                retryAt = 0L
            }
            if (isCancelled()) return null
            current.sync(tabs, active)
            val content = active.content
            val position = LspEdits.position(content, active.cursorIndex)
            val params = json("textDocument" to json("uri" to uri), "position" to position)
            val candidates = if (complete && current.supports("completionProvider")) {
                val response = try {
                    val completionParams = json("textDocument" to params.getJSONObject("textDocument"),
                        "position" to position, "context" to json("triggerKind" to 1))
                    current.rpc.request("textDocument/completion", completionParams,
                        if (server == LanguageServer.JAVA) 35 else 8, isCancelled)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onError(server.title + " completion: " + (e.cause?.message ?: e.message ?: "Request failed"))
                    null
                }
                LspEdits.completion(content, active.cursorIndex, response).also {
                    val count = when (response) {
                        is JSONArray -> response.length()
                        is JSONObject -> response.optJSONArray("items")?.length() ?: 0
                        else -> 0
                    }
                    android.util.Log.d("DevBinLSP", "${server.title}: completion items=$count, accepted=${it.size}")
                    if (it.isNotEmpty()) current.markReady()
                }
            } else emptyList()
            if (isCancelled()) return null
            val before = content.substring(0, active.cursorIndex)
            val signature = if (current.supports("signatureHelpProvider") &&
                before.lastIndexOf('(') > before.lastIndexOf(')')) {
                val response = try {
                    current.rpc.request("textDocument/signatureHelp", params, 3, isCancelled) as? JSONObject
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) { null }
                signature(content, active.cursorIndex, response)
            } else null
            check(current.rpc.alive) { "Language server disconnected" }
            return Result(content.substring(LspEdits.prefixStart(content, active.cursorIndex), active.cursorIndex),
                candidates, signature, current.ready)
        } catch (_: CancellationException) {
            return null
        } catch (e: Exception) {
            stopSession()
            failedKey = key
            retryAt = android.os.SystemClock.elapsedRealtime() + 15_000
            val message = "${server.title}: ${e.cause?.message ?: e.message ?: "Connection failed"}"
            onError(message)
            onStatus(root, server, message)
            return null
        }
    }

    @Synchronized fun action(project: File, active: TabBufferItem, tabs: List<TabBufferItem>,
        action: LanguageAction, argument: String): LanguagePanel {
        val ready = query(project, active, tabs, false)
        val current = session
        if (ready == null || current == null) return LanguagePanel(action.title, "Language server unavailable")
        if (!current.supports(action.capability)) return LanguagePanel(action.title, "This language server does not support the operation")
        return try {
            val target = uri(current.root, active.id) ?: error("Document is outside the project")
            val position = LspEdits.position(active.content, active.cursorIndex)
            val params = json("textDocument" to json("uri" to target), "position" to position)
            when (action) {
                LanguageAction.REFERENCES -> params.put("context", json("includeDeclaration" to true))
                LanguageAction.RENAME -> params.put("newName", argument)
                LanguageAction.FIXES -> {
                    params.remove("position")
                    params.put("range", json("start" to position, "end" to position))
                    params.put("context", json("diagnostics" to current.diagnosticsAt(target, position)))
                }
                LanguageAction.FORMAT -> {
                    params.remove("position")
                    params.put("options", json("tabSize" to 4, "insertSpaces" to true))
                }
                else -> Unit
            }
            val result = current.rpc.request(action.method, params, 15)
            fun source(path: String): String? = tabs.firstOrNull { it.id == path }?.content
                ?: File(current.root, path).takeIf { it.isFile && it.length() <= 2_000_000 }?.readText()
            fun changes(edit: JSONObject): List<LanguageFileChange> {
                current.validateVersions(edit)
                return LspActions.workspaceChanges(current.root, edit, ::source)
            }
            when (action) {
                LanguageAction.HOVER -> LanguagePanel(action.title, LspActions.hover(result).ifEmpty { "No information available" })
                LanguageAction.DEFINITION, LanguageAction.REFERENCES -> {
                    val locations = LspActions.locations(current.root, result)
                    LanguagePanel(action.title, if (locations.isEmpty()) "No locations in the current project" else "${locations.size} locations", locations)
                }
                LanguageAction.RENAME -> {
                    val edit = result as? JSONObject
                    val files = if (edit == null) emptyList() else changes(edit)
                    LanguagePanel(action.title, if (files.isEmpty()) "No changes" else "Review changes before applying",
                        choices = if (files.isEmpty()) emptyList() else listOf(LanguageChoice("Rename to $argument", files)))
                }
                LanguageAction.FORMAT -> {
                    val edits = result as? JSONArray ?: JSONArray()
                    val files = changes(json("changes" to json(target to edits)))
                    LanguagePanel(action.title, if (files.isEmpty()) "No changes" else "Review formatting changes",
                        choices = if (files.isEmpty()) emptyList() else listOf(LanguageChoice("Format document", files)))
                }
                LanguageAction.FIXES -> {
                    val values = result as? JSONArray ?: JSONArray()
                    val choices = (0 until minOf(values.length(), 100)).mapNotNull { i ->
                        runCatching {
                            val item = values.getJSONObject(i)
                            if (item.has("disabled") || item.has("command")) return@runCatching null
                            var edit = item.optJSONObject("edit")
                            if (edit == null && item.has("data") && current.supportsResolveCodeAction()) {
                                val resolved = current.rpc.request("codeAction/resolve", item, 5) as? JSONObject
                                if (resolved?.has("command") == true) return@runCatching null
                                edit = resolved?.optJSONObject("edit")
                            }
                            val files = edit?.let(::changes).orEmpty()
                            if (files.isEmpty()) null else LanguageChoice(item.getString("title"), files)
                        }.getOrNull()
                    }
                    LanguagePanel(action.title, if (choices.isEmpty()) "No supported text-edit actions" else "Choose an action to review", choices = choices)
                }
            }
        } catch (e: Exception) {
            LanguagePanel(action.title, e.message ?: "Language server request failed")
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
        private val rawDiagnostics = ConcurrentHashMap<String, JSONArray>()
        private var version = 0
        private var capabilities = JSONObject()
        private var syncKind = 1
        @Volatile var ready = false
            private set

        fun markReady() {
            if (!ready) {
                ready = true
                onStatus(root, server, null)
                android.util.Log.i("DevBinLSP", "${server.title} ready")
            }
        }
        private val folder = json("uri" to fileUri(root), "name" to root.name)
        private val settings = if (server == LanguageServer.JAVA) JdtProjectConfiguration.settings(files, root) else JSONObject()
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
                        "codeAction" to json("codeActionLiteralSupport" to json(
                            "codeActionKind" to json("valueSet" to JSONArray(listOf("", "quickfix", "refactor", "source")))),
                            "resolveSupport" to json("properties" to JSONArray().put("edit"))),
                        "signatureHelp" to json("signatureInformation" to json("parameterInformation" to json("labelOffsetSupport" to true)))
                    )
                ),
                "initializationOptions" to json("settings" to settings, "workspaceFolders" to JSONArray().put(folder.getString("uri")))
            ), 45) as? JSONObject ?: error("Invalid initialize response")
            capabilities = result.getJSONObject("capabilities")
            val encoding = capabilities.optString("positionEncoding", "utf-16")
            require(encoding == "utf-16") { "Unsupported LSP position encoding: $encoding" }
            syncKind = capabilities.optJSONObject("textDocumentSync")?.optInt("change", 0)
                ?: capabilities.optInt("textDocumentSync", 0)
            if (server == LanguageServer.JAVA && !ready) onStatus(root, server, "Indexing Java project…")
            rpc.notify("initialized", JSONObject())
            rpc.notify("workspace/didChangeConfiguration", json("settings" to settings))
            if (server != LanguageServer.JAVA) markReady()
            android.util.Log.i("DevBinLSP", "${server.title} initialized; completion=${supports("completionProvider")}")
        }

        fun supports(name: String): Boolean = when (val value = capabilities.opt(name)) {
            is Boolean -> value
            is JSONObject -> true
            else -> false
        }

        fun sync(tabs: List<TabBufferItem>, active: TabBufferItem) {
            val wanted = (listOf(active) + tabs).distinctBy { it.id }
                .filter { LanguageServer.forExtension(it.extension) == server }
                .mapNotNull { tab -> uri(root, tab.id)?.let { it to tab } }.toMap()
            for (old in documents.keys.toList()) {
                if (old !in wanted) {
                    documents.remove(old)
                    rawDiagnostics.remove(old)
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
                    rawDiagnostics.remove(uri)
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
            if (method == "window/logMessage" || method == "language/status") {
                val message = params.optString("message")
                if (method == "language/status") {
                    when (params.optString("type")) {
                        "ServiceReady" -> markReady()
                        "Starting", "Message", "Started" -> if (!ready && message.isNotBlank())
                            onStatus(root, server, message.take(160))
                        "Error" -> if (!ready) onStatus(root, server, message.take(160))
                    }
                }
                if (message.isNotBlank()) android.util.Log.d("DevBinLSP", server.title + ": " + message)
                if (method == "window/logMessage" && params.optInt("type") == 1 && message.isNotBlank())
                    onError(server.title + ": " + message.take(2000))
                return
            }
            if (method != "textDocument/publishDiagnostics") return
            val rawUri = params.optString("uri")
            val normalized = runCatching { fileUri(File(java.net.URI(rawUri))) }.getOrDefault(rawUri)
            val doc = documents[normalized] ?: return
            if (params.has("version") && !params.isNull("version") && params.optInt("version") != doc.version) return
            val values = params.optJSONArray("diagnostics") ?: JSONArray()
            rawDiagnostics[normalized] = values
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

        fun diagnosticsAt(uri: String, position: JSONObject): JSONArray {
            val values = rawDiagnostics[uri] ?: return JSONArray()
            val line = position.getInt("line")
            return JSONArray().apply {
                for (i in 0 until values.length()) {
                    val item = values.optJSONObject(i) ?: continue
                    val range = item.optJSONObject("range") ?: continue
                    val start = range.optJSONObject("start") ?: continue
                    val end = range.optJSONObject("end") ?: continue
                    if (line in start.getInt("line")..end.getInt("line")) put(item)
                }
            }
        }

        fun supportsResolveCodeAction(): Boolean =
            capabilities.optJSONObject("codeActionProvider")?.optBoolean("resolveProvider") == true

        fun validateVersions(edit: JSONObject) {
            val changes = edit.optJSONArray("documentChanges") ?: return
            for (i in 0 until changes.length()) {
                val doc = changes.getJSONObject(i).optJSONObject("textDocument") ?: continue
                if (!doc.has("version") || doc.isNull("version")) continue
                val uri = fileUri(File(java.net.URI(doc.getString("uri"))))
                require(documents[uri]?.version == doc.getInt("version")) { "Document changed since server analysis" }
            }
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
            "window/workDoneProgress/create", "window/showMessageRequest" -> null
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
            rawDiagnostics.clear()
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
