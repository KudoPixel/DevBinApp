package com.example.core.lsp

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

internal fun json(vararg fields: Pair<String, Any?>): JSONObject = JSONObject().apply {
    fields.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) }
}

internal object LspFraming {
    private const val MAX_MESSAGE = 16 * 1024 * 1024

    fun read(input: InputStream): JSONObject {
        var length = -1
        var headerBytes = 0
        while (true) {
            val line = ByteArrayOutputStream()
            while (true) {
                val c = input.read()
                if (c == -1) throw EOFException("Language server closed stdout")
                if (++headerBytes > 8192) throw IOException("LSP header too large")
                if (c == 10) break
                line.write(c)
            }
            val header = line.toString("US-ASCII").trimEnd('\r')
            if (header.isEmpty()) break
            if (header.substringBefore(':').equals("Content-Length", true))
                length = header.substringAfter(':').trim().toIntOrNull() ?: -1
        }
        if (length !in 1..MAX_MESSAGE) throw IOException("Invalid LSP Content-Length")
        val bytes = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val n = input.read(bytes, offset, length - offset)
            if (n < 0) throw EOFException("Incomplete LSP message")
            offset += n
        }
        return JSONObject(String(bytes, Charsets.UTF_8))
    }

    fun write(output: OutputStream, message: JSONObject) {
        val bytes = message.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_MESSAGE)
        output.write("Content-Length: ${bytes.size}\r\n\r\n".toByteArray(Charsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }
}

/** One bidirectional JSON-RPC connection. Stdout is reserved for framed messages. */
internal class LspRpc(
    private val process: Process,
    private val notification: (String, JSONObject) -> Unit,
    private val serverRequest: (String, JSONObject) -> Any?
) : AutoCloseable {
    private val ids = AtomicInteger()
    private val pending = ConcurrentHashMap<Int, CompletableFuture<JSONObject>>()
    private val output = process.outputStream
    @Volatile private var closed = false
    private val reader = Thread({
        try {
            val input = BufferedInputStream(process.inputStream)
            while (!closed) dispatch(LspFraming.read(input))
        } catch (e: Exception) {
            if (!closed) Log.d("DevBinLSP", "Language server connection closed", e)
        } finally {
            pending.values.forEach { it.completeExceptionally(IOException("Language server disconnected")) }
            process.destroy()
        }
    }, "devbin-lsp-reader").apply { isDaemon = true; start() }
    private val errors = Thread({
        try {
            process.errorStream.bufferedReader().useLines { lines ->
                lines.forEach { Log.d("DevBinLSP", it.take(2048)) }
            }
        } catch (_: IOException) {}
    }, "devbin-lsp-stderr").apply { isDaemon = true; start() }

    val alive: Boolean get() = !closed && process.isAlive

    @Synchronized private fun send(message: JSONObject) {
        check(alive) { "Language server is not running" }
        LspFraming.write(output, message)
    }

    fun notify(method: String, params: JSONObject? = null) {
        val message = json("jsonrpc" to "2.0", "method" to method)
        if (params != null) message.put("params", params)
        send(message)
    }

    fun request(method: String, params: JSONObject? = null, seconds: Long = 8,
        isCancelled: () -> Boolean = { false }): Any? {
        if (isCancelled()) throw CancellationException(method)
        val id = ids.incrementAndGet()
        val future = CompletableFuture<JSONObject>()
        pending[id] = future
        try {
            val message = json("jsonrpc" to "2.0", "id" to id, "method" to method)
            if (params != null) message.put("params", params)
            send(message)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
            var received: JSONObject? = null
            while (received == null) {
                if (isCancelled()) throw CancellationException(method)
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0) throw TimeoutException(method)
                try {
                    received = future.get(minOf(remaining, TimeUnit.MILLISECONDS.toNanos(100)), TimeUnit.NANOSECONDS)
                } catch (_: TimeoutException) {
                    // Poll cancellation without interrupting the transport or server session.
                }
            }
            val response = checkNotNull(received)
            if (response.has("error")) throw IOException(response.getJSONObject("error").optString("message", method))
            return response.opt("result").takeUnless { it == JSONObject.NULL }
        } catch (e: Exception) {
            runCatching { notify("$/cancelRequest", json("id" to id)) }
            throw e
        } finally {
            pending.remove(id)
        }
    }

    private fun dispatch(message: JSONObject) {
        val method = message.optString("method")
        val params = message.optJSONObject("params") ?: JSONObject()
        if (method.isEmpty()) {
            pending[message.optInt("id", -1)]?.complete(message)
        } else if (message.has("id")) {
            val id = message.get("id")
            val response = try {
                json("jsonrpc" to "2.0", "id" to id, "result" to serverRequest(method, params))
            } catch (_: UnsupportedOperationException) {
                json("jsonrpc" to "2.0", "id" to id, "error" to json("code" to -32601, "message" to "Method not supported"))
            } catch (e: Exception) {
                json("jsonrpc" to "2.0", "id" to id, "error" to json("code" to -32603, "message" to (e.message ?: "Request failed")))
            }
            send(response)
        } else {
            notification(method, params)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        pending.values.forEach { it.completeExceptionally(IOException("Language server closed")) }
        runCatching { output.close() }
        process.destroy()
        if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly()
    }
}
