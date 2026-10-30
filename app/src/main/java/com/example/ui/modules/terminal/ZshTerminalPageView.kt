package com.example.ui.modules.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.example.core.zsh.ZshManager
import com.example.ui.theme.DarkGrayDeepCanvas
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatRedError
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextMediumContrast
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ZSH_AUTOSCROLL_DISENGAGE_ROWS = 1
private const val ZSH_SCROLL_BUTTON_THRESHOLD_ROWS = 3

@Composable
fun ZshTerminalPageView(
    ctrlActive: Boolean,
    altActive: Boolean,
    onResetModifiers: () -> Unit = {},
    onSessionReady: (TerminalSession?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isInstalling by remember { mutableStateOf(!ZshManager.isZshInstalled(context) || !ZshManager.isCurlInstalled(context)) }
    var installStatus by remember { mutableStateOf("Checking Zsh environment...") }
    var installError by remember { mutableStateOf<String?>(null) }
    var retryTrigger by remember { mutableIntStateOf(0) }
    var activeUiSessionClient by remember { mutableStateOf<TerminalSessionClient?>(null) }
    var terminalViewRef by remember { mutableStateOf<TerminalView?>(null) }
    var activeDrawListener by remember { mutableStateOf<ViewTreeObserver.OnDrawListener?>(null) }
    var isAutoScrollEnabled by remember { mutableStateOf(true) }
    var showScrollToBottomButton by remember { mutableStateOf(false) }
    var isUserTouching by remember { mutableStateOf(false) }

    val currentCtrlActive by rememberUpdatedState(ctrlActive)
    val currentAltActive by rememberUpdatedState(altActive)
    val currentOnResetModifiers by rememberUpdatedState(onResetModifiers)
    val currentOnSessionReady by rememberUpdatedState(onSessionReady)

    LaunchedEffect(retryTrigger) {
        if (!ZshManager.isZshInstalled(context) || !ZshManager.isCurlInstalled(context)) {
            isInstalling = true
            installError = null
            withContext(Dispatchers.IO) {
                try {
                    ZshManager.installZshIfNeeded(context) { msg ->
                        installStatus = msg
                    }
                    isInstalling = false
                } catch (e: Exception) {
                    installError = e.message ?: "Failed to install Zsh package"
                    installStatus = "Error installing Zsh: ${e.message}"
                    isInstalling = false
                }
            }
        } else {
            ZshManager.ensureUserHomeConfigured(context)
            isInstalling = false
            installError = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGrayDeepCanvas)
            .testTag("zsh_terminal_page")
    ) {
        if (isInstalling) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Setting up Zsh Environment",
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = TextHighContrast,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    color = FlatPurple,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = installStatus,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = TextMediumContrast,
                        textAlign = TextAlign.Center
                    )
                )
            }
        } else if (installError != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Zsh Setup Failed",
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = FlatRedError,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = installError ?: "",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = TextMediumContrast,
                        textAlign = TextAlign.Center
                    )
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { retryTrigger++ },
                    colors = ButtonDefaults.buttonColors(containerColor = FlatPurple)
                ) {
                    Text(text = "Retry Download", color = TextHighContrast)
                }
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    val scaledDensity = ctx.resources.displayMetrics.scaledDensity
                    var currentTextSizePx = (13f * scaledDensity).toInt().coerceAtLeast(24)
                    var lastObservedTopRow = 0

                    val terminalView = TerminalView(ctx, null).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        isFocusable = true
                        isFocusableInTouchMode = true
                        keepScreenOn = true
                        // Initialize TerminalRenderer before layout/attachSession to prevent NullPointerException in updateSize()
                        setTextSize(currentTextSizePx)
                        setTypeface(Typeface.MONOSPACE)
                    }

                    val syncScrollState: () -> Unit = {
                        val currentTopRow = terminalView.topRow
                        if (currentTopRow != lastObservedTopRow) {
                            lastObservedTopRow = currentTopRow
                            val rowsScrolledUp = (-currentTopRow).coerceAtLeast(0)
                            if (rowsScrolledUp == 0) {
                                isAutoScrollEnabled = true
                                showScrollToBottomButton = false
                            } else {
                                if (rowsScrolledUp >= ZSH_AUTOSCROLL_DISENGAGE_ROWS) {
                                    isAutoScrollEnabled = false
                                }
                                showScrollToBottomButton = rowsScrolledUp >= ZSH_SCROLL_BUTTON_THRESHOLD_ROWS
                            }
                        }
                    }

                    terminalView.setOnTouchListener { v, event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN,
                            MotionEvent.ACTION_MOVE -> {
                                isUserTouching = true
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                            MotionEvent.ACTION_UP,
                            MotionEvent.ACTION_CANCEL -> {
                                isUserTouching = false
                                v.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                        }
                        v.post { syncScrollState() }
                        false
                    }

                    val drawListener = ViewTreeObserver.OnDrawListener {
                        syncScrollState()
                    }
                    terminalView.viewTreeObserver.addOnDrawListener(drawListener)
                    activeDrawListener = drawListener
                    terminalViewRef = terminalView

                    val viewClient = object : TerminalViewClient {
                        override fun onScale(scale: Float): Float {
                            if (scale < 0.9f || scale > 1.1f) {
                                val delta = if (scale > 1f) 2 else -2
                                currentTextSizePx = (currentTextSizePx + delta).coerceIn(18, 72)
                                terminalView.setTextSize(currentTextSizePx)
                                return 1.0f
                            }
                            return scale
                        }

                        override fun onSingleTapUp(e: MotionEvent) {
                            terminalView.requestFocus()
                            val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                            imm?.showSoftInput(terminalView, InputMethodManager.SHOW_IMPLICIT)
                        }

                        override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean {
                            if (currentCtrlActive || currentAltActive) {
                                currentOnResetModifiers()
                            }
                            return false
                        }

                        override fun onLongPress(e: MotionEvent): Boolean = false
                        override fun shouldBackButtonBeMappedToEscape(): Boolean = false
                        override fun shouldEnforceCharBasedInput(): Boolean = false
                        override fun shouldUseCtrlSpaceWorkaround(): Boolean = false
                        override fun isTerminalViewSelected(): Boolean = true
                        override fun copyModeChanged(copyMode: Boolean) {}

                        override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession): Boolean {
                            if (currentCtrlActive || currentAltActive) {
                                currentOnResetModifiers()
                            }
                            return false
                        }

                        override fun onKeyUp(keyCode: Int, e: KeyEvent): Boolean = false
                        override fun readControlKey(): Boolean = currentCtrlActive
                        override fun readAltKey(): Boolean = currentAltActive
                        override fun readShiftKey(): Boolean = false
                        override fun readFnKey(): Boolean = false
                        override fun onEmulatorSet() {}
                        override fun logError(tag: String, message: String) {}
                        override fun logWarn(tag: String, message: String) {}
                        override fun logInfo(tag: String, message: String) {}
                        override fun logDebug(tag: String, message: String) {}
                        override fun logVerbose(tag: String, message: String) {}
                        override fun logStackTrace(tag: String, e: Exception) {}
                        override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) {}
                    }

                    val sessionClient = object : TerminalSessionClient {
                        override fun onSessionFinished(session: TerminalSession) {}
                        override fun onTextChanged(session: TerminalSession) {
                            terminalView.post {
                                terminalView.onScreenUpdated()
                                if (isAutoScrollEnabled && !isUserTouching && terminalView.topRow != 0) {
                                    terminalView.topRow = 0
                                    terminalView.invalidate()
                                }
                                syncScrollState()
                            }
                        }
                        override fun onTitleChanged(session: TerminalSession) {}
                        override fun onCopyTextToClipboard(session: TerminalSession, text: String) {
                            val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Terminal", text))
                        }
                        override fun onPasteTextFromClipboard(session: TerminalSession) {
                            val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
                            if (!text.isNullOrEmpty()) {
                                session.emulator?.paste(text)
                            }
                        }
                        override fun onBell(session: TerminalSession) {}
                        override fun onColorsChanged(session: TerminalSession) {}
                        override fun onTerminalCursorStateChange(state: Boolean) {}
                        override fun getTerminalCursorStyle(): Int = 0
                        override fun logError(tag: String, message: String) {}
                        override fun logWarn(tag: String, message: String) {}
                        override fun logInfo(tag: String, message: String) {}
                        override fun logDebug(tag: String, message: String) {}
                        override fun logVerbose(tag: String, message: String) {}
                        override fun logStackTrace(tag: String, e: Exception) {}
                        override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) {}
                    }

                    terminalView.setTerminalViewClient(viewClient)
                    activeUiSessionClient = sessionClient

                    val session = ZshManager.getOrCreateZshSession(ctx, sessionClient)
                    currentOnSessionReady(session)
                    terminalView.attachSession(session)
                    terminalView.onScreenUpdated()
                    terminalView.requestFocus()
                    terminalView
                },
                modifier = Modifier.fillMaxSize()
            )

            TerminalScrollToBottomButton(
                visible = showScrollToBottomButton,
                onClick = {
                    isAutoScrollEnabled = true
                    showScrollToBottomButton = false
                    terminalViewRef?.let { tv ->
                        tv.topRow = 0
                        tv.onScreenUpdated()
                        tv.invalidate()
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 10.dp)
                    .zIndex(10f)
            )

            DisposableEffect(Unit) {
                onDispose {
                    val tv = terminalViewRef
                    val dl = activeDrawListener
                    if (tv != null && dl != null && tv.viewTreeObserver.isAlive) {
                        tv.viewTreeObserver.removeOnDrawListener(dl)
                    }
                    activeDrawListener = null
                    terminalViewRef = null
                    activeUiSessionClient?.let { ZshManager.detachUiClient(it) }
                    currentOnSessionReady(null)
                }
            }
        }
    }
}
