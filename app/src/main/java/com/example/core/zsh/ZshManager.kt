package com.example.core.zsh

import android.content.Context
import android.util.Log
import com.example.core.toolchain.RuntimeTempManager
import com.example.core.toolchain.ToolchainProcessBuilder
import com.example.core.toolchain.packages.ToolchainPackageManager
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import java.io.File

object ZshManager {
    private const val TAG = "ZshManager"
    private const val ENV_CONFIG_VERSION = "10"
    private const val IDE_OPEN_QUEUE_FILE_NAME = "ide_open_request.queue"
    private const val OSC_IDE_OPEN_PREFIX = "DEVBIN_IDE_OPEN:"
    private val curlInstallLock = Any()
    private val gitInstallLock = Any()
    private val ideQueueLock = Any()

    // Persistent terminal view mode (0 = Build Logs, 1 = Zsh Shell) across sheet close/reopen
    @Volatile
    var currentTerminalViewMode: Int = 0

    private const val PREFS_NAME = "devbin_zsh_terminal_prefs"
    private const val KEY_TERMINAL_TEXT_SIZE_PX = "terminal_text_size_px"
    private const val MIN_TERMINAL_TEXT_SIZE_PX = 18
    private const val MAX_TERMINAL_TEXT_SIZE_PX = 72

    // Persistent terminal font/zoom size in px across Terminal screen open/close & app restarts
    @Volatile
    private var cachedTerminalTextSizePx: Int = -1

    fun getSavedTerminalTextSizePx(context: Context): Int {
        val cached = cachedTerminalTextSizePx
        if (cached in MIN_TERMINAL_TEXT_SIZE_PX..MAX_TERMINAL_TEXT_SIZE_PX) {
            return cached
        }
        val defaultPx = (13f * context.resources.displayMetrics.scaledDensity)
            .toInt()
            .coerceAtLeast(24)
            .coerceIn(MIN_TERMINAL_TEXT_SIZE_PX, MAX_TERMINAL_TEXT_SIZE_PX)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getInt(KEY_TERMINAL_TEXT_SIZE_PX, defaultPx)
            .coerceIn(MIN_TERMINAL_TEXT_SIZE_PX, MAX_TERMINAL_TEXT_SIZE_PX)
        cachedTerminalTextSizePx = stored
        return stored
    }

    fun saveTerminalTextSizePx(context: Context, textSizePx: Int): Int {
        val clamped = textSizePx.coerceIn(MIN_TERMINAL_TEXT_SIZE_PX, MAX_TERMINAL_TEXT_SIZE_PX)
        cachedTerminalTextSizePx = clamped
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_TERMINAL_TEXT_SIZE_PX, clamped)
            .apply()
        return clamped
    }

    // Callback invoked on the main thread when the `ide <path>` command requests opening a file in the IDE editor
    @Volatile
    var onIdeOpenFileRequest: ((String) -> Unit)? = null

    @Volatile
    private var lastKnownFilesDir: File? = null

    // Persistent Zsh TerminalSession so closing/reopening the bottom sheet never resets the session
    @Volatile
    private var activeZshSession: TerminalSession? = null

    @Volatile
    private var activeSessionEnvVersion: String = ""

    fun getIdeOpenQueueFile(filesDir: File): File {
        val tempDir = RuntimeTempManager.ensureRuntimeTempDir(filesDir)
        return File(tempDir, IDE_OPEN_QUEUE_FILE_NAME)
    }

    fun pollAndDispatchIdeOpenRequests(filesDir: File? = lastKnownFilesDir) {
        val dir = filesDir ?: return
        val listener = onIdeOpenFileRequest ?: return
        val pendingPaths = mutableListOf<String>()
        synchronized(ideQueueLock) {
            val queueFile = getIdeOpenQueueFile(dir)
            if (queueFile.exists() && queueFile.isFile && queueFile.length() > 0L) {
                try {
                    queueFile.readLines().forEach { line ->
                        val trimmed = line.trim()
                        if (trimmed.isNotEmpty()) {
                            pendingPaths.add(trimmed)
                        }
                    }
                    queueFile.delete()
                } catch (e: Exception) {
                    Log.w(TAG, "Failed reading IDE open queue: ${e.message}")
                }
            }
        }
        for (path in pendingPaths) {
            listener.invoke(path)
        }
    }

    private class DelegatingSessionClient : TerminalSessionClient {
        @Volatile
        var activeDelegate: TerminalSessionClient? = null

        override fun onTextChanged(changedSession: TerminalSession) {
            pollAndDispatchIdeOpenRequests()
            activeDelegate?.onTextChanged(changedSession)
        }

        override fun onTitleChanged(changedSession: TerminalSession) {
            val title = changedSession.title
            if (title != null && title.startsWith(OSC_IDE_OPEN_PREFIX)) {
                val pathFromOsc = title.removePrefix(OSC_IDE_OPEN_PREFIX).trim()
                val queueFilesDir = lastKnownFilesDir
                if (queueFilesDir != null) {
                    val queueFile = getIdeOpenQueueFile(queueFilesDir)
                    if (queueFile.exists()) {
                        pollAndDispatchIdeOpenRequests(queueFilesDir)
                    } else if (pathFromOsc.isNotEmpty()) {
                        onIdeOpenFileRequest?.invoke(pathFromOsc)
                    }
                } else if (pathFromOsc.isNotEmpty()) {
                    onIdeOpenFileRequest?.invoke(pathFromOsc)
                }
            } else {
                pollAndDispatchIdeOpenRequests()
            }
            activeDelegate?.onTitleChanged(changedSession)
        }

        override fun onSessionFinished(finishedSession: TerminalSession) {
            if (activeZshSession === finishedSession) {
                activeZshSession = null
            }
            activeDelegate?.onSessionFinished(finishedSession)
        }

        override fun onCopyTextToClipboard(session: TerminalSession, text: String) {
            activeDelegate?.onCopyTextToClipboard(session, text)
        }

        override fun onPasteTextFromClipboard(session: TerminalSession) {
            activeDelegate?.onPasteTextFromClipboard(session)
        }

        override fun onBell(session: TerminalSession) {
            activeDelegate?.onBell(session)
        }

        override fun onColorsChanged(session: TerminalSession) {
            activeDelegate?.onColorsChanged(session)
        }

        override fun onTerminalCursorStateChange(state: Boolean) {
            activeDelegate?.onTerminalCursorStateChange(state)
        }

        override fun getTerminalCursorStyle(): Int {
            return activeDelegate?.getTerminalCursorStyle() ?: 0
        }

        override fun logError(tag: String, message: String) {
            activeDelegate?.logError(tag, message)
        }

        override fun logWarn(tag: String, message: String) {
            activeDelegate?.logWarn(tag, message)
        }

        override fun logInfo(tag: String, message: String) {
            activeDelegate?.logInfo(tag, message)
        }

        override fun logDebug(tag: String, message: String) {
            activeDelegate?.logDebug(tag, message)
        }

        override fun logVerbose(tag: String, message: String) {
            activeDelegate?.logVerbose(tag, message)
        }

        override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) {
            activeDelegate?.logStackTraceWithMessage(tag, message, e)
        }

        override fun logStackTrace(tag: String, e: Exception) {
            activeDelegate?.logStackTrace(tag, e)
        }
    }

    private val delegatingClient = DelegatingSessionClient()

    fun getUserHomeDir(filesDir: File): File = RuntimeTempManager.ensureProcessHome(filesDir)
    fun getUserHomeDir(context: Context): File = getUserHomeDir(context.filesDir)

    fun getBinZshFile(filesDir: File): File = File(ToolchainProcessBuilder.luminaRoot(filesDir), "bin/zsh")
    fun getBinZshFile(context: Context): File = getBinZshFile(context.filesDir)

    private fun installed(filesDir: File, name: String, executable: String): Boolean {
        return File(ToolchainProcessBuilder.luminaRoot(filesDir), "bin/" + executable).isFile &&
                ToolchainPackageManager.getInstance().isInstalled(filesDir, name)
    }

    fun isZshInstalled(filesDir: File): Boolean = installed(filesDir, ToolchainPackageManager.TOOL_ZSH, "zsh")
    fun isZshInstalled(context: Context): Boolean = isZshInstalled(context.filesDir)
    fun isCurlInstalled(filesDir: File): Boolean = installed(filesDir, ToolchainPackageManager.TOOL_CURL, "curl")
    fun isCurlInstalled(context: Context): Boolean = isCurlInstalled(context.filesDir)
    fun isGitInstalled(filesDir: File): Boolean = installed(filesDir, ToolchainPackageManager.TOOL_GIT, "git")
    fun isGitInstalled(context: Context): Boolean = isGitInstalled(context.filesDir)

    fun buildToolchainEnvironmentMap(filesDir: File): Map<String, String> =
        ToolchainProcessBuilder.buildCentralEnvironment(filesDir) + ("TERM" to "xterm-256color")

    fun buildToolchainEnvironmentMap(context: Context): Map<String, String> =
        buildToolchainEnvironmentMap(context.filesDir)

    private fun installIdeCommand(filesDir: File, envMap: Map<String, String>) {
        val userHomePath = envMap["HOME"] ?: getUserHomeDir(filesDir).absolutePath
        val ideQueuePath = getIdeOpenQueueFile(filesDir).absolutePath
        val ideWrapper = File(File(filesDir, "bin").apply { mkdirs() }, "ide")
        val ideScript = """#!/system/bin/sh
if [ ${'$'}# -eq 0 ]; then
    echo "Usage: ide <path/to/file>" >&2
    exit 1
fi

RAW_ARG="${'$'}1"
HOME_DIR="${'$'}{HOME:-$userHomePath}"
QUEUE_FILE="$ideQueuePath"

case "${'$'}RAW_ARG" in
    "~")
        TARGET_CANDIDATE="${'$'}HOME_DIR"
        ;;
    "~/"*)
        TARGET_CANDIDATE="${'$'}HOME_DIR/${'$'}{RAW_ARG#\~/}"
        ;;
    /*)
        TARGET_CANDIDATE="${'$'}RAW_ARG"
        ;;
    *)
        TARGET_CANDIDATE="${'$'}(pwd)/${'$'}RAW_ARG"
        ;;
esac

if [ ! -e "${'$'}TARGET_CANDIDATE" ]; then
    echo "ide: file not found: ${'$'}RAW_ARG" >&2
    exit 1
fi

if [ -d "${'$'}TARGET_CANDIDATE" ]; then
    echo "ide: '${'$'}RAW_ARG' is a directory (please specify a text file)" >&2
    exit 1
fi

if [ ! -f "${'$'}TARGET_CANDIDATE" ]; then
    echo "ide: '${'$'}RAW_ARG' is not a regular file" >&2
    exit 1
fi

if [ ! -r "${'$'}TARGET_CANDIDATE" ]; then
    echo "ide: permission denied reading '${'$'}RAW_ARG'" >&2
    exit 1
fi

TARGET_PARENT_DIR="${'$'}(cd -P -- "${'$'}(dirname -- "${'$'}TARGET_CANDIDATE")" 2>/dev/null && pwd -P)"
if [ -z "${'$'}TARGET_PARENT_DIR" ]; then
    echo "ide: cannot resolve path: ${'$'}RAW_ARG" >&2
    exit 1
fi
TARGET_BASE_NAME="${'$'}(basename -- "${'$'}TARGET_CANDIDATE")"
RESOLVED_PATH="${'$'}TARGET_PARENT_DIR/${'$'}TARGET_BASE_NAME"

LOWER_NAME="${'$'}(echo "${'$'}TARGET_BASE_NAME" | tr 'A-Z' 'a-z' 2>/dev/null)"
case "${'$'}LOWER_NAME" in
    *.apk|*.jar|*.aar|*.dex|*.class|*.so|*.o|*.a|*.elf|*.bin|*.dat|*.png|*.jpg|*.jpeg|*.webp|*.gif|*.bmp|*.ico|*.pdf|*.zip|*.tar|*.gz|*.tgz|*.bz2|*.xz|*.7z|*.rar|*.ttf|*.otf|*.woff|*.woff2|*.mp3|*.mp4|*.wav|*.ogg|*.webm|*.der|*.pk8|*.keystore|*.jks|*.bks|*.db|*.sqlite|*.sqlite3|*.prof|*.profm)
        echo "ide: cannot open '${'$'}RAW_ARG' — binary file is not allowed in the text editor" >&2
        exit 1
        ;;
esac

if [ -s "${'$'}RESOLVED_PATH" ]; then
    RAW_COUNT="${'$'}(head -c 4096 "${'$'}RESOLVED_PATH" 2>/dev/null | wc -c 2>/dev/null | tr -d ' \t\r\n')"
    CLEAN_COUNT="${'$'}(head -c 4096 "${'$'}RESOLVED_PATH" 2>/dev/null | tr -d '\000' 2>/dev/null | wc -c 2>/dev/null | tr -d ' \t\r\n')"
    if [ -n "${'$'}RAW_COUNT" ] && [ -n "${'$'}CLEAN_COUNT" ] && [ "${'$'}RAW_COUNT" != "${'$'}CLEAN_COUNT" ]; then
        echo "ide: cannot open '${'$'}RAW_ARG' — binary file detected" >&2
        exit 1
    fi
fi

mkdir -p "${'$'}(dirname -- "${'$'}QUEUE_FILE")" 2>/dev/null || true
printf "%s\n" "${'$'}RESOLVED_PATH" >> "${'$'}QUEUE_FILE"
printf "\033]0;DEVBIN_IDE_OPEN:%s\007" "${'$'}RESOLVED_PATH"
echo "Opened in IDE editor: ${'$'}RESOLVED_PATH"
exit 0
"""
        writeExecutableScript(ideWrapper, ideScript)
    }

    private fun writeExecutableScript(file: File, content: String) {
        try {
            if (!file.exists() || file.readText() != content) {
                file.writeText(content)
            }
            file.setReadable(true, false)
            file.setWritable(true, true)
            file.setExecutable(true, false)
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing wrapper ${file.name}: ${e.message}")
        }
    }

    fun ensureUserHomeConfigured(context: Context) = ensureUserHomeConfigured(context.filesDir)

    fun ensureUserHomeConfigured(filesDir: File) {
        lastKnownFilesDir = filesDir
        getUserHomeDir(filesDir)
        installIdeCommand(filesDir, buildToolchainEnvironmentMap(filesDir))
    }

    @Throws(Exception::class)
    fun installZshIfNeeded(context: Context, onProgress: (String) -> Unit): Boolean {
        if (!installZshPackageOnly(context, onProgress)) return false
        if (!installCurlIfNeeded(context, onProgress)) return false
        return installGitIfNeeded(context, onProgress)
    }

    @Throws(Exception::class)
    fun installZshPackageOnly(context: Context, onProgress: (String) -> Unit): Boolean {
        if (!isZshInstalled(context)) {
            ToolchainPackageManager.getInstance().installPackage(context.filesDir, ToolchainPackageManager.TOOL_ZSH) { onProgress(it) }
        }
        ensureUserHomeConfigured(context)
        return isZshInstalled(context)
    }

    @Throws(Exception::class)
    fun installCurlIfNeeded(context: Context, onProgress: (String) -> Unit): Boolean {
        if (!isCurlInstalled(context)) {
            ToolchainPackageManager.getInstance().installPackage(context.filesDir, ToolchainPackageManager.TOOL_CURL) { onProgress(it) }
        }
        return isCurlInstalled(context)
    }

    @Throws(Exception::class)
    fun installGitIfNeeded(context: Context, onProgress: (String) -> Unit): Boolean {
        if (!isGitInstalled(context)) {
            ToolchainPackageManager.getInstance().installPackage(context.filesDir, ToolchainPackageManager.TOOL_GIT) { onProgress(it) }
        }
        return isGitInstalled(context)
    }

    fun uninstallZsh(filesDir: File): Boolean {
        try {
            activeZshSession?.finishIfRunning()
        } catch (_: Exception) {
        }
        activeZshSession = null
        return ToolchainPackageManager.getInstance().uninstallPackage(filesDir, ToolchainPackageManager.TOOL_ZSH)
    }

    fun uninstallCurl(filesDir: File): Boolean {
        synchronized(curlInstallLock) {
            return ToolchainPackageManager.getInstance().uninstallPackage(filesDir, ToolchainPackageManager.TOOL_CURL)
        }
    }

    fun uninstallGit(filesDir: File): Boolean {
        synchronized(gitInstallLock) {
            return ToolchainPackageManager.getInstance().uninstallPackage(filesDir, ToolchainPackageManager.TOOL_GIT)
        }
    }

    @Synchronized
    fun getOrCreateZshSession(context: Context, clientDelegate: TerminalSessionClient): TerminalSession {
        delegatingClient.activeDelegate = clientDelegate

        ensureUserHomeConfigured(context)

        val existing = activeZshSession
        if (existing != null && existing.isRunning && activeSessionEnvVersion == ENV_CONFIG_VERSION) {
            return existing
        }

        val cwd = getUserHomeDir(context).absolutePath
        val binary = getBinZshFile(context)
        val executable = if (binary.isFile) ToolchainProcessBuilder.linkerPath() else "/system/bin/sh"
        val args = if (binary.isFile) arrayOf(executable, binary.absolutePath, "-i")
                   else arrayOf(executable, "-i")

        val envMap = buildToolchainEnvironmentMap(context)
        val env = envMap.entries.map { "${it.key}=${it.value}" }.toTypedArray()

        val newSession = TerminalSession(
            executable,
            cwd,
            args,
            env,
            2000,
            delegatingClient
        )
        activeZshSession = newSession
        activeSessionEnvVersion = ENV_CONFIG_VERSION
        return newSession
    }

    fun detachUiClient(clientDelegate: TerminalSessionClient) {
        if (delegatingClient.activeDelegate === clientDelegate) {
            delegatingClient.activeDelegate = null
        }
    }
}
