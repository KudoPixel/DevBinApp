package com.example.core.zsh

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.core.toolchain.RuntimeTempManager
import com.example.core.toolchain.ToolchainProcessBuilder
import com.example.core.toolchain.android.AndroidSdkAndAapt2Manager
import com.example.core.toolchain.gradle.GradleToolchainManager
import com.example.core.toolchain.packages.ToolchainPackageManager
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import java.io.File

object ZshManager {
    private const val TAG = "ZshManager"
    private const val MARKER_VERSION = "v2.0"
    private const val CURL_MARKER_VERSION = "v2.0"
    private const val GIT_MARKER_VERSION = "v2.0"
    private const val ENV_CONFIG_VERSION = "v9"
    private const val MANAGED_BLOCK_START = "# >>> DEVBIN TOOLCHAIN ENV START >>>"
    private const val MANAGED_BLOCK_END = "# <<< DEVBIN TOOLCHAIN ENV END <<<"
    private const val IDE_OPEN_QUEUE_FILE_NAME = "ide_open_request.queue"
    private const val OSC_IDE_OPEN_PREFIX = "DEVBIN_IDE_OPEN:"
    private val curlInstallLock = Any()
    private val gitInstallLock = Any()
    private val ideQueueLock = Any()

    // Genuine compiled ncurses terminfo binary for xterm-256color (ensures ZLE knows cub1=\b and el=\E[K for Backspace erasing)
    private const val XTERM_256COLOR_TERMINFO_BASE64 =
        "HgIlACYADwCdAVoGeHRlcm0tMjU2Y29sb3J8eHRlcm0gd2l0aCAyNTYgY29sb3JzAAABAAABAAAAAQAAAAABAQAAAAAAAAABAAABAAEBAAAAAAAAAAABAFAAAAAIAAAAGAAAAP////////////////////////////////////////////////////8AAQAAAAABAAAABAAGAAgAGQAeACYAKgAuAP//OQBKAEwAUABXAP//WQBmAP//agBuAHgAfAD/////gACEAIkAjgD//6AApQCqAP//rwC0ALkAvgDHAMsA0gD//+QA6QDvAPUA////////BwH///////8ZAf//HQH///////8fAf//JAH//////////ygBLAEyATYBOgE+AUQBSgFQAVYBXAFgAf//ZQH//2kBbgFzAXcBfgH//4UBiQGRAf////////////////////////////+ZAaIBqwH//64BtwHAAckB0gHbAeQB7QH2Af8B////////CAIMAhECFgIqAjMC/////0UCSAJTAlYCWAJbArgC//+7Av//////////vQLBAsUCyQLNAv/////RAv//BgP/////CgMQA/////////////8WA/////////////8aAx4D//////////////////////////////////////////////////////////////////8iA/////8pA///////////MAM3Az4D/////0UD//9MA////////1MD/////////////1oDYANmA20DdAN7A4IDigOSA5oDogOqA7IDugPCA8kD0APXA94D5gPuA/YD/gMGBA4EFgQeBCUELAQzBDoEQgRKBFIEWgRiBGoEcgR6BIEEiASPBJYEngSmBK4EtgS+BMYEzgTWBN0E5ATrBPAE///////////////////////////////////////////////////////////3BAIFBwUaBR4FJwUuBf////////////////////////////+MBf///////////////////////5EF/////////////////////////////////////////////////////5cFqAX/////////////////////////////ugX///////++Bf0F//////////////////89Bv///////////////////////////////////////////////////////////////////////////////////////////////////////////////1QGVwYbW1oABwANABtbJWklcDElZDslcDIlZHIAG1szZwAbW0gbWzJKABtbSwAbW0oAG1slaSVwMSVkRwAbWyVpJXAxJWQ7JXAyJWRIAAoAG1tIABtbPzI1bAAIABtbPzEybBtbPzI1aAAbW0MAG1tBABtbPzEyOzI1aAAbW1AAG1tNABsoMAAbWzVtABtbMW0AG1s/MTA0OWgbWzIyOzA7MHQAG1sybQAbWzRoABtbOG0AG1s3bQAbWzdtABtbNG0AG1slcDElZFgAGyhCABsoQhtbbQAbWz8xMDQ5bBtbMjM7MDswdAAbWzRsABtbMjdtABtbMjRtABtbPzVoJDwxMDAvPhtbPzVsABtbIXAbWz8zOzRsG1s0bBs+ABtbTAB/ABtbM34AG09CABtPUAAbWzIxfgAbT1EAG09SABtPUwAbWzE1fgAbWzE3fgAbWzE4fgAbWzE5fgAbWzIwfgAbT0gAG1syfgAbT0QAG1s2fgAbWzV+ABtPQwAbWzE7MkIAG1sxOzJBABtPQQAbWz8xbBs+ABtbPzFoGz0AG1s/MTAzNGwAG1s/MTAzNGgAG0UAG1slcDElZFAAG1slcDElZE0AG1slcDElZEIAG1slcDElZEAAG1slcDElZFMAG1slcDElZEwAG1slcDElZEQAG1slcDElZEMAG1slcDElZFQAG1slcDElZEEAG1tpABtbNGkAG1s1aQAlcDElYxtbJXAyJXsxfSUtJWRiABtjG10xMDQHABtbIXAbWz8zOzRsG1s0bBs+ABs4ABtbJWklcDElZGQAGzcACgAbTQAlPyVwOSV0GygwJWUbKEIlOxtbMCU/JXA2JXQ7MSU7JT8lcDUldDsyJTslPyVwMiV0OzQlOyU/JXAxJXAzJXwldDs3JTslPyVwNCV0OzUlOyU/JXA3JXQ7OCU7bQAbSAAJABtPdwAbT3kAG091ABtPcQAbT3MAYGBhYWZmZ2dpaWpqa2tsbG1tbm5vb3BwcXFycnNzdHR1dXZ2d3d4eHl5enp7e3x8fX1+fgAbW1oAG1s/N2gAG1s/N2wAG09FABtPRgAbT00AG1szOzJ+ABtbMTsyRgAbWzE7MkgAG1syOzJ+ABtbMTsyRAAbWzY7Mn4AG1s1OzJ+ABtbMTsyQwAbWzIzfgAbWzI0fgAbWzE7MlAAG1sxOzJRABtbMTsyUgAbWzE7MlMAG1sxNTsyfgAbWzE3OzJ+ABtbMTg7Mn4AG1sxOTsyfgAbWzIwOzJ+ABtbMjE7Mn4AG1syMzsyfgAbWzI0OzJ+ABtbMTs1UAAbWzE7NVEAG1sxOzVSABtbMTs1UwAbWzE1OzV+ABtbMTc7NX4AG1sxODs1fgAbWzE5OzV+ABtbMjA7NX4AG1syMTs1fgAbWzIzOzV+ABtbMjQ7NX4AG1sxOzZQABtbMTs2UQAbWzE7NlIAG1sxOzZTABtbMTU7Nn4AG1sxNzs2fgAbWzE4OzZ+ABtbMTk7Nn4AG1syMDs2fgAbWzIxOzZ+ABtbMjM7Nn4AG1syNDs2fgAbWzE7M1AAG1sxOzNRABtbMTszUgAbWzE7M1MAG1sxNTszfgAbWzE3OzN+ABtbMTg7M34AG1sxOTszfgAbWzIwOzN+ABtbMjE7M34AG1syMzszfgAbWzI0OzN+ABtbMTs0UAAbWzE7NFEAG1sxOzRSABtbMUsAG1s/NjlsABtbJWklZDslZFIAG1s2bgAbWz8lWzswMTIzNDU2Nzg5XWMAG1tjABtbMzk7NDltABtdMTA0BwAbXTQ7JXAxJWQ7cmdiOiVwMiV7MjU1fSUqJXsxMDAwfSUvJTIuMlgvJXAzJXsyNTV9JSolezEwMDB9JS8lMi4yWC8lcDQlezI1NX0lKiV7MTAwMH0lLyUyLjJYG1wAG1szbQAbWzIzbQAbWz82OWgbWyVpJXAxJWRzABtbPzY5aBtbJWk7JXAxJWRzABtbPAAbWyU/JXAxJXs4fSU8JXQzJXAxJWQlZSVwMSV7MTZ9JTwldDklcDElezh9JS0lZCVlMzg7NTslcDElZCU7bQAbWyU/JXAxJXs4fSU8JXQ0JXAxJWQlZSVwMSV7MTZ9JTwldDEwJXAxJXs4fSUtJWQlZTQ4OzU7JXAxJWQlO20AG1s/NjloG1slaSVwMSVkOyVwMiVkcwAbbAAbbQACAAAATgCeANgDAQEAAAkAEgAZACUAKgA8AEMASgBQAFoAegCBAIgAjwCWAJ0ApACrALIAuQDAAMcAzgDVANwA4wDqAPEA+AD/AAYBDQEUARsBIgEpATABNwE+AUUBTAFTAVoBYQFoAW8BdgF9AYQBiwGSAZkBoAGnAa4BtQG8AcMBygHRAdgB3wHmAeoB7gHyAfYB+gH+AQICBgIKAg4CEgIWAhwCIQIAAAMABgAJAAwADwASABUAGAAbAB4AIQAkACcALAAxADYAOwBAAEQASQBOAFMAWABdAGMAaQBvAHUAewCBAIcAjQCTAJkAngCjAKgArQCyALgAvgDEAMoA0ADWANwA4gDoAO4A9AD6AAABBgEMARIBGAEeASQBKgEuATMBOAE9AUIBRwFLAU8BUwFXAVsBYQFnAW0BcwF5AX8BhQGKAY8BG1s/MjAwNGwAG1s/MjAwNGgAG10xMTIHABtdMTI7JXAxJXMHABtbM0oAG101MjslcDElczslcDIlcwcAG1syMDF+ABtbMjAwfgAbWzIgcQAbWyVwMSVkIHEAG1s/MTAwNjsxMDAwJT8lcDElezF9JT0ldGglZWwlOwAbWzM7M34AG1szOzR+ABtbMzs1fgAbWzM7Nn4AG1szOzd+ABtbMTsyQgAbWzE7M0IAG1sxOzRCABtbMTs1QgAbWzE7NkIAG1sxOzdCABtbMTszRgAbWzE7NEYAG1sxOzVGABtbMTs2RgAbWzE7N0YAG1sxOzNIABtbMTs0SAAbWzE7NUgAG1sxOzZIABtbMTs3SAAbWzI7M34AG1syOzR+ABtbMjs1fgAbWzI7Nn4AG1syOzd+ABtbMTszRAAbWzE7NEQAG1sxOzVEABtbMTs2RAAbWzE7N0QAG1s2OzN+ABtbNjs0fgAbWzY7NX4AG1s2OzZ+ABtbNjs3fgAbWzU7M34AG1s1OzR+ABtbNTs1fgAbWzU7Nn4AG1s1Ozd+ABtbMTszQwAbWzE7NEMAG1sxOzVDABtbMTs2QwAbWzE7N0MAG1sxOzJBABtbMTszQQAbWzE7NEEAG1sxOzVBABtbMTs2QQAbWzE7N0EAG094ABtPdAAbT3YAG09yABtPRQAbT2sAG09sABtPbwAbT24AG09qABtPbQAbT3AAG1syOW0AG1s5bQAbWzwlaSVwMyVkOyVwMSVkOyVwMiVkOyU/JXA0JXRNJWVtJTsAQVgAWFQAQkQAQkUAQ3IAQ3MARTMATXMAUEUAUFMAU2UAU3MAWE0Aa0RDMwBrREM0AGtEQzUAa0RDNgBrREM3AGtETgBrRE4zAGtETjQAa0RONQBrRE42AGtETjcAa0VORDMAa0VORDQAa0VORDUAa0VORDYAa0VORDcAa0hPTTMAa0hPTTQAa0hPTTUAa0hPTTYAa0hPTTcAa0lDMwBrSUM0AGtJQzUAa0lDNgBrSUM3AGtMRlQzAGtMRlQ0AGtMRlQ1AGtMRlQ2AGtMRlQ3AGtOWFQzAGtOWFQ0AGtOWFQ1AGtOWFQ2AGtOWFQ3AGtQUlYzAGtQUlY0AGtQUlY1AGtQUlY2AGtQUlY3AGtSSVQzAGtSSVQ0AGtSSVQ1AGtSSVQ2AGtSSVQ3AGtVUABrVVAzAGtVUDQAa1VQNQBrVVA2AGtVUDcAa2EyAGtiMQBrYjMAa2MyAGtwNQBrcEFERABrcENNQQBrcERJVgBrcERPVABrcE1VTABrcFNVQgBrcFpSTwBybXh4AHNteHgAeG0A"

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

    /**
     * Dedicated user HOME directory directly under filesDir (/data/.../files/home),
     * completely separate from the Zsh installation directory (/data/.../files/tools/zsh).
     */
    fun getUserHomeDir(filesDir: File): File {
        val home = RuntimeTempManager.ensureProcessHome(filesDir)
        RuntimeTempManager.ensureAllProgramHomes(filesDir)
        return home
    }

    fun getUserHomeDir(context: Context): File {
        return getUserHomeDir(context.filesDir)
    }

    fun getZshRootDir(filesDir: File): File {
        return ToolchainProcessBuilder.resolveZshRootDir(filesDir)
    }

    fun getZshRootDir(context: Context): File {
        return getZshRootDir(context.filesDir)
    }

    fun getLaunchZshFile(filesDir: File): File {
        return File(getZshRootDir(filesDir), "launch-zsh")
    }

    fun getLaunchZshFile(context: Context): File {
        return getLaunchZshFile(context.filesDir)
    }

    fun getBinZshFile(filesDir: File): File {
        return File(getZshRootDir(filesDir), "bin/zsh")
    }

    fun getBinZshFile(context: Context): File {
        return getBinZshFile(context.filesDir)
    }

    fun getCurlRootDir(filesDir: File): File {
        return ToolchainProcessBuilder.resolveCurlRootDir(filesDir)
    }

    fun getCurlRootDir(context: Context): File {
        return getCurlRootDir(context.filesDir)
    }

    fun getCurlLauncherFile(context: Context): File {
        return File(getCurlRootDir(context), "curl")
    }

    fun getCurlBinFile(context: Context): File {
        return File(getCurlRootDir(context), "bin/curl")
    }

    fun isCurlInstalled(filesDir: File): Boolean {
        val root = getCurlRootDir(filesDir)
        val launcher = File(root, "curl")
        val binCurl = File(root, "bin/curl")
        val libDir = File(root, "lib")
        val cacert = File(root, "share/cacert.pem")
        val configDir = File(root, "config")
        val marker = File(root, "installed_marker_$CURL_MARKER_VERSION")
        return root.exists() &&
            launcher.exists() &&
            binCurl.exists() &&
            libDir.exists() &&
            cacert.exists() &&
            (configDir.exists() || configDir.mkdirs()) &&
            (marker.exists() || ToolchainPackageManager.getInstance().registry.isPackageRegisteredAndPresent(filesDir, ToolchainPackageManager.TOOL_CURL))
    }

    fun isCurlInstalled(context: Context): Boolean {
        return isCurlInstalled(context.filesDir)
    }

    fun getGitRootDir(filesDir: File): File {
        return ToolchainPackageManager.getInstance().getToolInstallDir(filesDir, ToolchainPackageManager.TOOL_GIT)
    }

    fun getGitRootDir(context: Context): File {
        return getGitRootDir(context.filesDir)
    }

    fun getGitLauncherFile(context: Context): File {
        return File(getGitRootDir(context), "git")
    }

    fun getGitBinFile(context: Context): File {
        return File(getGitRootDir(context), "bin/git")
    }

    fun isGitInstalled(filesDir: File): Boolean {
        val root = getGitRootDir(filesDir)
        val launcher = File(root, "git")
        val binDir = File(root, "bin")
        val libDir = File(root, "lib")
        val libexecDir = File(root, "libexec")
        val shareDir = File(root, "share")
        val etcDir = File(root, "etc")
        val marker = File(root, "installed_marker_$GIT_MARKER_VERSION")
        return root.exists() &&
            launcher.exists() &&
            binDir.exists() &&
            libDir.exists() &&
            libexecDir.exists() &&
            shareDir.exists() &&
            etcDir.exists() &&
            (marker.exists() || ToolchainPackageManager.getInstance().registry.isPackageRegisteredAndPresent(filesDir, ToolchainPackageManager.TOOL_GIT))
    }

    fun isGitInstalled(context: Context): Boolean {
        return isGitInstalled(context.filesDir)
    }

    fun isZshInstalled(filesDir: File): Boolean {
        getUserHomeDir(filesDir)
        val root = getZshRootDir(filesDir)
        val launchScript = getLaunchZshFile(filesDir)
        val binZsh = getBinZshFile(filesDir)
        val marker = File(root, "installed_marker_$MARKER_VERSION")
        return root.exists() &&
            launchScript.exists() &&
            binZsh.exists() &&
            (marker.exists() || ToolchainPackageManager.getInstance().registry.isPackageRegisteredAndPresent(filesDir, ToolchainPackageManager.TOOL_ZSH))
    }

    fun isZshInstalled(context: Context): Boolean {
        return isZshInstalled(context.filesDir)
    }

    /**
     * Ensures valid compiled `xterm-256color` and `xterm` terminfo binaries exist in
     * `tools/zsh/share/terminfo` and `files/home/.terminfo` so Zsh ZLE knows `cub1` (\b)
     * and `el` (\E[K) capabilities to properly move the cursor left and erase characters on Backspace.
     */
    private fun ensureTerminfoInstalled(filesDir: File) {
        try {
            val terminfoBytes = Base64.decode(XTERM_256COLOR_TERMINFO_BASE64, Base64.DEFAULT)
            val zshTerminfoRoot = File(getZshRootDir(filesDir), "share/terminfo")
            val homeTerminfoRoot = File(getUserHomeDir(filesDir), ".terminfo")

            val targetFiles = listOf(
                File(zshTerminfoRoot, "x/xterm-256color"),
                File(zshTerminfoRoot, "78/xterm-256color"),
                File(zshTerminfoRoot, "x/xterm"),
                File(zshTerminfoRoot, "78/xterm"),
                File(homeTerminfoRoot, "x/xterm-256color"),
                File(homeTerminfoRoot, "78/xterm-256color"),
                File(homeTerminfoRoot, "x/xterm"),
                File(homeTerminfoRoot, "78/xterm")
            )

            for (target in targetFiles) {
                if (!target.exists() || target.length() < 500L) {
                    target.parentFile?.mkdirs()
                    if (target.exists()) target.delete()
                    target.writeBytes(terminfoBytes)
                    target.setReadable(true, false)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed installing terminfo binaries: ${e.message}")
        }
    }

    /**
     * Builds the unified toolchain environment map from the centralized ToolchainProcessBuilder
     * (including <files_dir>/.temp, <files_dir>/home/.programs, ZSH_BUNDLE_ROOT, ZSH_DATA_DIR, and central PATH).
     */
    fun buildToolchainEnvironmentMap(filesDir: File): Map<String, String> {
        return ToolchainProcessBuilder.buildCentralEnvironment(filesDir)
    }

    fun buildToolchainEnvironmentMap(context: Context): Map<String, String> {
        return buildToolchainEnvironmentMap(context.filesDir)
    }

    /**
     * Creates native executable wrapper scripts in `tools/zsh/bin/` for `java`, `javac`, `jar`,
     * `javap`, `jshell`, `keytool`, `gradle`, `sdkmanager`, and `aapt2`.
     */
    private fun installToolchainBinWrappers(filesDir: File, envMap: Map<String, String>) {
        val zshBinDir = File(getZshRootDir(filesDir), "bin")
        if (!zshBinDir.exists()) zshBinDir.mkdirs()

        val javaHome = envMap["JAVA_HOME"] ?: return
        val gradleHome = envMap["GRADLE_HOME"] ?: return
        val gradleUserHome = envMap["GRADLE_USER_HOME"] ?: ""
        val androidHome = envMap["ANDROID_HOME"] ?: ""
        val androidUserHome = envMap["ANDROID_USER_HOME"] ?: ""
        val tmpDir = envMap["TMPDIR"] ?: RuntimeTempManager.ensureRuntimeTempDir(filesDir).absolutePath
        val userHome = envMap["HOME"] ?: getUserHomeDir(filesDir).absolutePath
        val aapt2Bin = AndroidSdkAndAapt2Manager.getInstance().getAapt2Dir(filesDir).absolutePath + "/aapt2"

        val jdkTools = listOf("java", "javac", "jar", "javap", "jshell", "keytool", "javadoc", "jdeps", "jlink", "jmod")
        for (tool in jdkTools) {
            val wrapperFile = File(zshBinDir, tool)
            val script = """#!/system/bin/sh
export JAVA_HOME="$javaHome"
export JDK_HOME="$javaHome"
export TMPDIR="$tmpDir"
export LD_LIBRARY_PATH="$javaHome/lib:$javaHome/lib/server:/system/lib64:/system/lib${'$'}{LD_LIBRARY_PATH:+:${'$'}LD_LIBRARY_PATH}"
if [ ! -x "$javaHome/bin/$tool" ]; then
    echo "$tool: OpenJDK 25 is not installed yet in $javaHome" >&2
    exit 127
fi
exec "$javaHome/bin/$tool" "$@"
"""
            writeExecutableScript(wrapperFile, script)
        }

        // Gradle wrapper using direct OpenJDK 25 JVM launch (same as GradleToolchainManager Strategy 2)
        val gradleWrapper = File(zshBinDir, "gradle")
        val gradleVersion = GradleToolchainManager.GRADLE_VERSION
        val tcSettings = com.example.core.toolchain.ToolchainSettingsManager.getInstance().load(filesDir)
        val daemonFlag = if (tcSettings.gradleDaemonEnabled) "--daemon" else "--no-daemon"
        val extraGradleFlags = buildList {
            add(daemonFlag)
            if (tcSettings.gradleBuildCacheEnabled) add("--build-cache")
            if (tcSettings.gradleConfigCacheEnabled) add("--configuration-cache")
            if (tcSettings.gradleParallelEnabled) add("--parallel")
            if (tcSettings.gradleOfflineMode) add("--offline")
            if (tcSettings.gradleStacktraceEnabled) add("--stacktrace")
        }.joinToString(" ")
        val jvmGradProps = "-Xmx${tcSettings.javaMaxHeapMb}m -Xms${tcSettings.javaInitialHeapMb}m -XX:MaxMetaspaceSize=${tcSettings.javaMetaspaceMb}m -Dorg.gradle.appname=gradle -Dorg.gradle.daemon=${tcSettings.gradleDaemonEnabled} -Dorg.gradle.parallel=${tcSettings.gradleParallelEnabled} -Dorg.gradle.caching=${tcSettings.gradleBuildCacheEnabled} -Dorg.gradle.configuration-cache=${tcSettings.gradleConfigCacheEnabled}"
        val gradleScript = """#!/system/bin/sh
export JAVA_HOME="$javaHome"
export JDK_HOME="$javaHome"
export GRADLE_HOME="$gradleHome"
export GRADLE_USER_HOME="$gradleUserHome"
export ANDROID_HOME="$androidHome"
export ANDROID_SDK_ROOT="$androidHome"
export ANDROID_USER_HOME="$androidUserHome"
export TMPDIR="$tmpDir"
export LD_LIBRARY_PATH="$javaHome/lib:$javaHome/lib/server:/system/lib64:/system/lib${'$'}{LD_LIBRARY_PATH:+:${'$'}LD_LIBRARY_PATH}"

if [ ! -x "$javaHome/bin/java" ]; then
    echo "gradle: OpenJDK 25 is not installed yet in $javaHome" >&2
    exit 127
fi
if [ ! -d "$gradleHome" ]; then
    echo "gradle: Gradle $gradleVersion is not installed yet in $gradleHome" >&2
    exit 127
fi

AGENT_JAR="$gradleHome/lib/agents/gradle-instrumentation-agent-$gradleVersion.jar"
CLI_MAIN_JAR="$gradleHome/lib/gradle-cli-main-$gradleVersion.jar"
LAUNCHER_JAR="$gradleHome/lib/gradle-launcher-$gradleVersion.jar"

AGENT_ARG=""
if [ -f "${'$'}AGENT_JAR" ]; then
    AGENT_ARG="-javaagent:${'$'}AGENT_JAR"
fi

if [ -f "${'$'}CLI_MAIN_JAR" ]; then
    exec "$javaHome/bin/java" $jvmGradProps -Dfile.encoding=UTF-8 -Djava.io.tmpdir="$tmpDir" -Duser.home="$userHome" ${'$'}AGENT_ARG -jar "${'$'}CLI_MAIN_JAR" $extraGradleFlags "$@"
else
    exec "$javaHome/bin/java" $jvmGradProps -Dfile.encoding=UTF-8 -Djava.io.tmpdir="$tmpDir" -Duser.home="$userHome" ${'$'}AGENT_ARG -classpath "${'$'}LAUNCHER_JAR" org.gradle.launcher.GradleMain $extraGradleFlags "$@"
fi
"""
        writeExecutableScript(gradleWrapper, gradleScript)

        // sdkmanager wrapper
        val sdkmanagerWrapper = File(zshBinDir, "sdkmanager")
        val sdkmanagerScript = """#!/system/bin/sh
export JAVA_HOME="$javaHome"
export JDK_HOME="$javaHome"
export ANDROID_HOME="$androidHome"
export ANDROID_SDK_ROOT="$androidHome"
export ANDROID_USER_HOME="$androidUserHome"
export TMPDIR="$tmpDir"
export PATH="$javaHome/bin:${'$'}PATH"
export LD_LIBRARY_PATH="$javaHome/lib:$javaHome/lib/server:/system/lib64:/system/lib${'$'}{LD_LIBRARY_PATH:+:${'$'}LD_LIBRARY_PATH}"
SDKMGR_BIN="$androidHome/cmdline-tools/latest/bin/sdkmanager"
if [ ! -f "${'$'}SDKMGR_BIN" ]; then
    echo "sdkmanager: Android SDK command-line tools not installed yet in $androidHome" >&2
    exit 127
fi
exec /system/bin/sh "${'$'}SDKMGR_BIN" --sdk_root="$androidHome" "$@"
"""
        writeExecutableScript(sdkmanagerWrapper, sdkmanagerScript)

        // aapt2 wrapper
        val aapt2Wrapper = File(zshBinDir, "aapt2")
        val aapt2Script = """#!/system/bin/sh
if [ ! -x "$aapt2Bin" ]; then
    echo "aapt2: binary not installed yet at $aapt2Bin" >&2
    exit 127
fi
exec "$aapt2Bin" "$@"
"""
        writeExecutableScript(aapt2Wrapper, aapt2Script)

        // ide command wrapper: opens a text file in the main IDE editor tab from Zsh
        val userHomePath = envMap["HOME"] ?: getUserHomeDir(filesDir).absolutePath
        val ideQueuePath = getIdeOpenQueueFile(filesDir).absolutePath
        val ideWrapper = File(zshBinDir, "ide")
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

    /**
     * Removes all managed blocks between [MANAGED_BLOCK_START] and [MANAGED_BLOCK_END]
     * from [content] while preserving any user-authored lines outside the markers.
     */
    internal fun stripManagedBlocks(content: String): String {
        val result = mutableListOf<String>()
        var insideManaged = false
        for (line in content.lines()) {
            val trimmed = line.trim()
            if (trimmed == MANAGED_BLOCK_START) {
                insideManaged = true
                continue
            }
            if (trimmed == MANAGED_BLOCK_END) {
                insideManaged = false
                continue
            }
            if (!insideManaged) {
                result.add(line)
            }
        }
        return result.joinToString("\n").trim()
    }

    private fun cleanLegacyDuplicateRcFile(file: File) {
        if (!file.exists() || !file.isFile) return
        try {
            val existing = file.readText()
            if (!existing.contains(MANAGED_BLOCK_START)) return
            val userRemaining = stripManagedBlocks(existing)
            if (userRemaining.isEmpty()) {
                file.delete()
            } else {
                file.writeText(userRemaining + "\n")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed cleaning legacy RC file ${file.absolutePath}: ${e.message}")
        }
    }

    /**
     * Ensures that `files/home` exists as a standalone directory inside `filesDir` (not inside `zsh`),
     * installs compiled terminfo files so Backspace works visually in Zsh,
     * installs executable wrappers in `tools/zsh/bin`, configures `$ZDOTDIR/.zshenv` and `$ZDOTDIR/.zshrc`
     * to load the bundle's `config/.zshenv` and `fpath` without duplicate `PATH`/`LD_LIBRARY_PATH` entries,
     * and minimally adapts `launch-zsh` to respect DevBin's environment.
     */
    fun ensureUserHomeConfigured(context: Context) {
        ensureUserHomeConfigured(context.filesDir)
    }

    fun ensureUserHomeConfigured(filesDir: File) {
        lastKnownFilesDir = filesDir
        val userHomeDir = getUserHomeDir(filesDir)
        val zshRoot = getZshRootDir(filesDir)

        // If archive extracted a nested zsh/home folder, migrate dotfiles once to files/home and remove zsh/home
        val nestedZshHome = File(zshRoot, "home")
        if (nestedZshHome.exists() && nestedZshHome.isDirectory) {
            try {
                nestedZshHome.listFiles()?.forEach { item ->
                    val target = File(userHomeDir, item.name)
                    if (!target.exists()) {
                        item.copyRecursively(target, overwrite = false)
                    }
                }
                nestedZshHome.deleteRecursively()
            } catch (e: Exception) {
                Log.w(TAG, "Failed migrating nested zsh/home: ${e.message}")
            }
        }

        ensureTerminfoInstalled(filesDir)

        val envMap = buildToolchainEnvironmentMap(filesDir)
        val homePath = userHomeDir.absolutePath
        val zshRootPath = zshRoot.absolutePath

        // Install executable wrappers directly into tools/zsh/bin/ so ide, java, javac, gradle, sdkmanager, aapt2 always work
        installToolchainBinWrappers(filesDir, envMap)

        val zshProgramHome = RuntimeTempManager.ensureZshProgramHome(filesDir)

        // 1. Managed block for $ZDOTDIR/.zshenv:
        //    - Exports ZSH_BUNDLE_ROOT and derives ZSH_DATA_DIR="$ZSH_BUNDLE_ROOT/share/zsh"
        //    - Exports TERMINFO & TERMINFO_DIRS BEFORE TERM="xterm-256color" so Zsh reloads terminfo capabilities
        //    - Deduplicates PATH (via typeset -U path) and LD_LIBRARY_PATH without repeating entries
        //    - Sources $ZSH_BUNDLE_ROOT/config/.zshenv if present & valid to populate bundle fpath
        //      (compinit, add-zsh-hook, zrecompile, colors, etc.) before Oh My Zsh or .zshrc runs
        //    - Removes stale Termux paths (/data/data/com.termux*) while preserving valid custom fpath entries
        val zshenvManagedBlock = buildString {
            appendLine(MANAGED_BLOCK_START)
            appendLine("export HOME=\"${envMap["HOME"]}\"")
            appendLine("export ZDOTDIR=\"${envMap["ZDOTDIR"]}\"")
            appendLine("export ZSH_BUNDLE_ROOT=\"$zshRootPath\"")
            appendLine("export ZSH_DATA_DIR=\"\$ZSH_BUNDLE_ROOT/share/zsh\"")
            appendLine("export CURL_HOME=\"${envMap["CURL_HOME"]}\"")
            appendLine("export JAVA_USER_HOME=\"${envMap["JAVA_USER_HOME"]}\"")
            appendLine("export PROGRAMS_HOME_ROOT=\"${envMap["PROGRAMS_HOME_ROOT"]}\"")
            appendLine("export TERMINFO=\"${envMap["TERMINFO"]}\"")
            appendLine("export TERMINFO_DIRS=\"${envMap["TERMINFO_DIRS"]}\"")
            appendLine("export TERM=\"\${TERM:-xterm-256color}\"")
            appendLine("export JAVA_HOME=\"${envMap["JAVA_HOME"]}\"")
            appendLine("export JDK_HOME=\"${envMap["JDK_HOME"]}\"")
            appendLine("export GRADLE_HOME=\"${envMap["GRADLE_HOME"]}\"")
            appendLine("export GRADLE_USER_HOME=\"${envMap["GRADLE_USER_HOME"]}\"")
            appendLine("export GRADLE_OPTS=\"${envMap["GRADLE_OPTS"]}\"")
            appendLine("export ANDROID_HOME=\"${envMap["ANDROID_HOME"]}\"")
            appendLine("export ANDROID_SDK_ROOT=\"${envMap["ANDROID_SDK_ROOT"]}\"")
            appendLine("export ANDROID_USER_HOME=\"${envMap["ANDROID_USER_HOME"]}\"")
            appendLine("export TMPDIR=\"${envMap["TMPDIR"]}\"")
            appendLine("export TMP=\"${envMap["TMP"]}\"")
            appendLine("export TEMP=\"${envMap["TEMP"]}\"")
            appendLine("typeset -U path fpath")
            appendLine("path=(\${(s.:.):-\"${envMap["PATH"]}\"} \$path)")
            appendLine("path=(\${path:#})")
            appendLine("export PATH")
            appendLine("typeset -U _devbin_ld_parts")
            appendLine("_devbin_ld_parts=(\${(s.:.):-\"${envMap["LD_LIBRARY_PATH"]}\"} \${(s.:.)LD_LIBRARY_PATH})")
            appendLine("_devbin_ld_parts=(\${_devbin_ld_parts:#})")
            appendLine("export LD_LIBRARY_PATH=\"\${(j.:.)_devbin_ld_parts}\"")
            appendLine("unset _devbin_ld_parts")
            appendLine("typeset -a _devbin_preserved_fpath")
            appendLine("_devbin_preserved_fpath=(\${fpath:#/data/data/com.termux*})")
            appendLine("if [[ -r \"\$ZSH_BUNDLE_ROOT/config/.zshenv\" ]]; then")
            appendLine("    source \"\$ZSH_BUNDLE_ROOT/config/.zshenv\"")
            appendLine("fi")
            appendLine("fpath=(")
            appendLine("    \$fpath")
            appendLine("    \$_devbin_preserved_fpath")
            appendLine(")")
            appendLine("fpath=(\${fpath:#/data/data/com.termux*})")
            appendLine("unset _devbin_preserved_fpath")
            appendLine("if [[ \"\$ZDOTDIR\" != \"\$HOME\" && -r \"\$HOME/.zshenv\" ]]; then")
            appendLine("    source \"\$HOME/.zshenv\"")
            appendLine("fi")
            append(MANAGED_BLOCK_END)
        }

        // 2. Managed block for $ZDOTDIR/.zshrc:
        //    - Configures interactive terminal erase/backspace bindings
        //    - Sources user's $HOME/.zshrc if present
        //    - Sources bundle's config/.zshrc ONLY if Oh My Zsh / compinit has not already initialized completion
        val zshrcManagedBlock = buildString {
            appendLine(MANAGED_BLOCK_START)
            appendLine("stty erase '^?' echoe echok echoctl 2>/dev/null || true")
            appendLine("bindkey '^?' backward-delete-char 2>/dev/null || true")
            appendLine("bindkey '^H' backward-delete-char 2>/dev/null || true")
            appendLine("if [[ \"\$ZDOTDIR\" != \"\$HOME\" && -r \"\$HOME/.zshrc\" ]]; then")
            appendLine("    source \"\$HOME/.zshrc\"")
            appendLine("fi")
            appendLine("if [[ -z \"\${ZSH:-}\" ]] && (( ! \$+functions[compdef] )) && [[ -r \"\$ZSH_BUNDLE_ROOT/config/.zshrc\" ]]; then")
            appendLine("    source \"\$ZSH_BUNDLE_ROOT/config/.zshrc\"")
            appendLine("fi")
            append(MANAGED_BLOCK_END)
        }

        // Update $ZDOTDIR/.zshenv (managed block placed first so bundle fpath is ready before any user lines)
        val zdotZshenv = File(zshProgramHome, ".zshenv")
        try {
            val userContent = if (zdotZshenv.exists()) stripManagedBlocks(zdotZshenv.readText()) else ""
            val updated = if (userContent.isNotEmpty()) {
                zshenvManagedBlock + "\n\n" + userContent + "\n"
            } else {
                zshenvManagedBlock + "\n"
            }
            if (!zdotZshenv.exists() || zdotZshenv.readText() != updated) {
                zdotZshenv.writeText(updated)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed updating ${zdotZshenv.absolutePath}: ${e.message}")
        }

        // Update $ZDOTDIR/.zshrc (user lines / Oh My Zsh placed first, managed block placed at end)
        val zdotZshrc = File(zshProgramHome, ".zshrc")
        try {
            val userContent = if (zdotZshrc.exists()) stripManagedBlocks(zdotZshrc.readText()) else ""
            val updated = if (userContent.isNotEmpty()) {
                userContent + "\n\n" + zshrcManagedBlock + "\n"
            } else {
                zshrcManagedBlock + "\n"
            }
            if (!zdotZshrc.exists() || zdotZshrc.readText() != updated) {
                zdotZshrc.writeText(updated)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed updating ${zdotZshrc.absolutePath}: ${e.message}")
        }

        // Clean up legacy duplicate managed blocks in $HOME/.zshenv, $HOME/.zshrc, and zshRoot/etc/*
        // while preserving any personal user configuration outside the managed markers.
        cleanLegacyDuplicateRcFile(File(userHomeDir, ".zshenv"))
        cleanLegacyDuplicateRcFile(File(userHomeDir, ".zshrc"))
        cleanLegacyDuplicateRcFile(File(zshRoot, "etc/zshenv"))
        cleanLegacyDuplicateRcFile(File(zshRoot, "etc/zshrc"))

        // Minimally adapt launch-zsh so it respects DevBin's passed ZDOTDIR, PATH, LD_LIBRARY_PATH, and HOME
        // while preserving the bundle launcher's own ZSH_BUNDLE_ROOT, ZSH_DATA_DIR, and `exec "$ROOT/bin/zsh" "$@"`.
        val launchZsh = getLaunchZshFile(filesDir)
        if (launchZsh.exists() && launchZsh.isFile) {
            try {
                val original = launchZsh.readText()
                val legacyZshPath = File(filesDir, "zsh").absolutePath
                val cleanedLines = mutableListOf<String>()
                var skipOldBlock = false

                for (line in original.lines()) {
                    val trimmed = line.trim()
                    if (trimmed == MANAGED_BLOCK_START) {
                        skipOldBlock = true
                        continue
                    }
                    if (trimmed == MANAGED_BLOCK_END) {
                        skipOldBlock = false
                        continue
                    }
                    if (skipOldBlock) continue

                    // Remove legacy injected `cd "$homePath" 2>/dev/null || true` line
                    if (trimmed == "cd \"$homePath\" 2>/dev/null || true") {
                        continue
                    }

                    val lineWithUpdatedRoot = if (legacyZshPath != zshRootPath && line.contains(legacyZshPath)) {
                        line.replace(legacyZshPath, zshRootPath)
                    } else {
                        line
                    }

                    val adaptedLine = when {
                        trimmed.startsWith("export ZDOTDIR=") || trimmed.startsWith("ZDOTDIR=") ->
                            "export ZDOTDIR=\"\${ZDOTDIR:-\$ROOT/config}\""
                        trimmed.startsWith("export LD_LIBRARY_PATH=") || trimmed.startsWith("LD_LIBRARY_PATH=") ->
                            "case \":\${LD_LIBRARY_PATH:-}:\" in *\":\$ROOT/lib:\"*) ;; *) export LD_LIBRARY_PATH=\"\$ROOT/lib\${LD_LIBRARY_PATH:+:\$LD_LIBRARY_PATH}\" ;; esac"
                        trimmed.startsWith("export PATH=") || trimmed.startsWith("PATH=") ->
                            "export PATH=\"\${PATH:-/system/bin:/system/xbin}\""
                        trimmed.startsWith("export HOME=") || trimmed.startsWith("HOME=") ->
                            "export HOME=\"\${HOME:-\$ROOT}\""
                        else -> lineWithUpdatedRoot
                    }
                    cleanedLines.add(adaptedLine)
                }

                val patched = cleanedLines.joinToString("\n")
                if (patched != original) {
                    launchZsh.writeText(patched)
                }
                launchZsh.setExecutable(true, false)
            } catch (e: Exception) {
                Log.w(TAG, "Failed patching launch-zsh: ${e.message}")
            }
        }
    }

    @Throws(Exception::class)
    fun installZshIfNeeded(context: Context, onProgress: (String) -> Unit): Boolean {
        getUserHomeDir(context)
        if (isZshInstalled(context)) {
            if (!isCurlInstalled(context)) {
                installCurlIfNeeded(context, onProgress)
            }
            if (!isGitInstalled(context)) {
                installGitIfNeeded(context, onProgress)
            }
            ensureUserHomeConfigured(context)
            onProgress("Zsh is already installed.")
            return true
        }

        val packageManager = ToolchainPackageManager.getInstance()
        packageManager.installPackage(
            context.filesDir,
            ToolchainPackageManager.TOOL_ZSH
        ) { statusMsg ->
            onProgress(statusMsg)
        }

        val rootDir = getZshRootDir(context)
        ensureUserHomeConfigured(context)

        val binZsh = getBinZshFile(context)
        val launchZsh = getLaunchZshFile(context)
        binZsh.setExecutable(true, false)
        launchZsh.setExecutable(true, false)

        val marker = File(rootDir, "installed_marker_$MARKER_VERSION")
        marker.writeText("installed")

        if (!isZshInstalled(context)) {
            throw IllegalStateException("Zsh installation verification failed in ${rootDir.absolutePath}")
        }

        if (!isCurlInstalled(context)) {
            installCurlIfNeeded(context, onProgress)
        }

        if (!isGitInstalled(context)) {
            installGitIfNeeded(context, onProgress)
        }

        onProgress("Zsh installed successfully!")
        return true
    }

    @Throws(Exception::class)
    fun installCurlIfNeeded(context: Context, onProgress: (String) -> Unit): Boolean {
        synchronized(curlInstallLock) {
            if (isCurlInstalled(context)) {
                val rootDir = getCurlRootDir(context)
                ToolchainPackageManager.getInstance().extractor.ensureExecutablePermissionsRecursively(rootDir)
                onProgress("curl is already installed.")
                return true
            }

            val packageManager = ToolchainPackageManager.getInstance()
            packageManager.installPackage(
                context.filesDir,
                ToolchainPackageManager.TOOL_CURL
            ) { statusMsg ->
                onProgress(statusMsg)
            }

            val rootDir = getCurlRootDir(context)
            val configDir = File(rootDir, "config")
            if (!configDir.exists()) {
                configDir.mkdirs()
            }

            val launcher = getCurlLauncherFile(context)
            val binCurl = getCurlBinFile(context)
            launcher.setExecutable(true, false)
            binCurl.setExecutable(true, false)

            val marker = File(rootDir, "installed_marker_$CURL_MARKER_VERSION")
            marker.writeText("installed")

            if (!isCurlInstalled(context)) {
                throw IllegalStateException("curl installation verification failed in ${rootDir.absolutePath}")
            }

            if (isZshInstalled(context)) {
                ensureUserHomeConfigured(context)
            }

            onProgress("curl installed successfully!")
            return true
        }
    }

    @Throws(Exception::class)
    fun installGitIfNeeded(context: Context, onProgress: (String) -> Unit): Boolean {
        synchronized(gitInstallLock) {
            if (isGitInstalled(context)) {
                val rootDir = getGitRootDir(context)
                ToolchainPackageManager.getInstance().extractor.ensureExecutablePermissionsRecursively(rootDir)
                onProgress("git is already installed.")
                return true
            }

            val packageManager = ToolchainPackageManager.getInstance()
            packageManager.installPackage(
                context.filesDir,
                ToolchainPackageManager.TOOL_GIT
            ) { statusMsg ->
                onProgress(statusMsg)
            }

            val rootDir = getGitRootDir(context)
            val launcher = getGitLauncherFile(context)
            val binGit = getGitBinFile(context)
            launcher.setExecutable(true, false)
            if (binGit.exists()) {
                binGit.setExecutable(true, false)
            }

            val marker = File(rootDir, "installed_marker_$GIT_MARKER_VERSION")
            marker.writeText("installed")

            if (!isGitInstalled(context)) {
                throw IllegalStateException("git installation verification failed in ${rootDir.absolutePath}")
            }

            if (isZshInstalled(context)) {
                ensureUserHomeConfigured(context)
            }

            onProgress("git installed successfully!")
            return true
        }
    }

    @Throws(Exception::class)
    fun installZshPackageOnly(context: Context, onProgress: (String) -> Unit): Boolean {
        getUserHomeDir(context)
        if (isZshInstalled(context)) {
            ensureUserHomeConfigured(context)
            onProgress("Zsh is already installed.")
            return true
        }

        val packageManager = ToolchainPackageManager.getInstance()
        packageManager.installPackage(
            context.filesDir,
            ToolchainPackageManager.TOOL_ZSH
        ) { statusMsg ->
            onProgress(statusMsg)
        }

        val rootDir = getZshRootDir(context)
        ensureUserHomeConfigured(context)

        val binZsh = getBinZshFile(context)
        val launchZsh = getLaunchZshFile(context)
        binZsh.setExecutable(true, false)
        launchZsh.setExecutable(true, false)

        val marker = File(rootDir, "installed_marker_$MARKER_VERSION")
        marker.writeText("installed")

        if (!isZshInstalled(context)) {
            throw IllegalStateException("Zsh installation verification failed in ${rootDir.absolutePath}")
        }

        onProgress("Zsh installed successfully!")
        return true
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

    /**
     * Returns the existing running Zsh TerminalSession if available, or creates a new one
     * rooted in `files/home` (`getUserHomeDir(context)`) with full TERMINFO, JAVA_HOME, GRADLE_HOME,
     * ANDROID_HOME, ANDROID_SDK_ROOT, PATH, LD_LIBRARY_PATH, and native bin wrappers.
     */
    @Synchronized
    fun getOrCreateZshSession(context: Context, clientDelegate: TerminalSessionClient): TerminalSession {
        delegatingClient.activeDelegate = clientDelegate

        ensureUserHomeConfigured(context)

        val existing = activeZshSession
        if (existing != null && existing.isRunning && activeSessionEnvVersion == ENV_CONFIG_VERSION) {
            return existing
        }

        val launchScript = getLaunchZshFile(context)
        val userHomeDir = getUserHomeDir(context)
        val cwd = userHomeDir.absolutePath

        val executable: String
        val args: Array<String>
        if (launchScript.exists()) {
            launchScript.setExecutable(true, false)
            executable = "/system/bin/sh"
            args = arrayOf("/system/bin/sh", launchScript.absolutePath)
        } else {
            executable = "/system/bin/sh"
            args = arrayOf("/system/bin/sh", "-i")
        }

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
