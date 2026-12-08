package com.example.ui.modules.editor

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.util.LruCache
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.analyzer.AnalysisSnapshot
import com.example.core.analyzer.CodeSymbol
import com.example.core.completion.CompletionCandidate
import com.example.core.completion.JavaSignatureHelpEngine
import com.example.core.formatter.JavaSourceFormatter
import com.example.core.lexer.JavaFastLexer
import com.example.core.lexer.TokenSpan
import com.example.core.lexer.TokenType
import com.example.core.zoom.ZoomScaleController
import com.example.ui.modules.completion.CompletionPopupOverlay
import com.example.ui.modules.completion.DEFAULT_MAX_COMPLETION_POPUP_HEIGHT
import com.example.ui.modules.gesture.twoFingerPinchZoom
import com.example.ui.modules.syntax.JavaSyntaxVisualTransformation
import com.example.ui.modules.terminal.ControlKeysBar
import com.example.ui.theme.DarkGrayBackground
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGrayDeepCanvas
import com.example.ui.theme.DarkGrayGutter
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatBlueBright
import com.example.ui.theme.FlatBlueSurface
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatGreenBright
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatPurpleBright
import com.example.ui.theme.FlatPurpleSurface
import com.example.ui.theme.FlatRedError
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextLowContrast
import com.example.ui.theme.TextMediumContrast
import kotlin.math.roundToInt

private val QUICK_JAVA_SYMBOLS = listOf(
    "{", "}", "(", ")", "[", "]", ";", ".", "=", "\"", "    "
)

private const val BASE_CODE_FONT_SP = 13.5f
private const val BASE_LINE_HEIGHT_UNIT = 21f
private const val BASE_GUTTER_FONT_SP = 12f
private const val BASE_GUTTER_TAG_SP = 9f
private const val BASE_GUTTER_WIDTH_DP = 56f

/**
 * Maximum number of lines above and below the active edit window center kept inside the live
 * BasicTextField window (at most 2 * 45 + 1 = 91 lines initially), with dynamic line-delta
 * adjustment so inserting or deleting newlines never pulls in off-window lines mid-edit.
 */
private const val ACTIVE_EDIT_WINDOW_LINE_RADIUS = 45

/**
 * Synchronous mutable state holder for the active BasicTextField window slice.
 * Prevents stale windowStartChar / windowEndChar / windowText closures when the Android IME
 * dispatches multiple EditCommands (e.g., selection delete + finishComposingText, or rapid
 * Backspace key-repeats) within the same UI frame before Compose recomposes.
 */
private class ActiveWindowEditState(
    var fullText: String,
    var windowStartChar: Int,
    var windowEndChar: Int,
    var windowText: String,
    var fullSelStart: Int,
    var fullSelEnd: Int,
    var lastSentText: String,
    var lastSentCursor: Int
)

/**
 * Fast O(1) line-table index with O(log N) binary search for line/column resolution
 * and zero-allocation per-line String & TokenSpan array caching for 120 FPS scroll rendering.
 */
private class EditorLineIndex(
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

private fun buildEditorLineIndex(text: String): EditorLineIndex {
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

/**
 * Isolated Java Code Editor Canvas & Bottom Workspace Bar module.
 * Responsibility: Render syntax-highlighted editable code buffer with two-finger pinch-to-zoom,
 * viewport-virtualized line numbers and code canvas, completion popup, quick symbol strip,
 * and unified bottom control bar.
 */
@Composable
fun JavaEditorCanvas(
    activeTabId: String,
    activeFilePath: String,
    codeContent: String,
    cursorIndex: Int,
    zoomScale: Float,
    zoomPercent: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    analysisSnapshot: AnalysisSnapshot,
    scopeBreadcrumb: String,
    completionPrefix: String,
    completionCandidates: List<CompletionCandidate>,
    signatureHelp: JavaSignatureHelpEngine.Help? = null,
    statusBannerMessage: String?,
    onCodeAndCursorChange: (String, Int) -> Unit,
    onPinchZoom: (Float) -> Unit,
    onResetZoom: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onFormatCode: () -> Unit,
    onInsertSnippetOrSymbol: (String) -> Unit,
    onAcceptCompletion: (CompletionCandidate) -> Unit,
    onDismissCompletion: () -> Unit,
    onTriggerCompletion: () -> Unit,
    onOpenFileManager: () -> Unit,
    onSaveActiveFile: () -> Unit = {},
    onSaveAllFiles: () -> Unit = {},
    onHeaderBarVisibilityChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val syntaxTransformation = remember { JavaSyntaxVisualTransformation() }
    val liveFormatter = remember { JavaSourceFormatter() }
    val zoomMetrics = remember { ZoomScaleController() }
    val verticalScrollState = rememberScrollState()
    val horizontalScrollState = rememberScrollState()
    val editorFocusRequester = remember { FocusRequester() }

    val density = LocalDensity.current
    LaunchedEffect(activeTabId, verticalScrollState) {
        if (activeTabId.isEmpty()) {
            onHeaderBarVisibilityChange(true)
            return@LaunchedEffect
        }
        val hideThresholdPx = with(density) { 64.dp.toPx().toInt().coerceAtLeast(48) }
        val showThresholdPx = with(density) { 84.dp.toPx().toInt().coerceAtLeast(64) }
        var lastScroll = verticalScrollState.value
        var downAccumulated = 0
        var upAccumulated = 0
        var currentlyVisible = true
        snapshotFlow { verticalScrollState.value }
            .collect { currentScroll ->
                val delta = currentScroll - lastScroll
                lastScroll = currentScroll
                if (currentScroll <= 16) {
                    downAccumulated = 0
                    upAccumulated = 0
                    if (!currentlyVisible) {
                        currentlyVisible = true
                        onHeaderBarVisibilityChange(true)
                    }
                } else if (delta > 0) {
                    downAccumulated += delta
                    upAccumulated = 0
                    if (downAccumulated >= hideThresholdPx && currentlyVisible) {
                        currentlyVisible = false
                        onHeaderBarVisibilityChange(false)
                    }
                } else if (delta < 0) {
                    upAccumulated += (-delta)
                    downAccumulated = 0
                    if (upAccumulated >= showThresholdPx && !currentlyVisible) {
                        currentlyVisible = true
                        onHeaderBarVisibilityChange(true)
                    }
                }
            }
    }
    val scaledCodeFontDp = zoomMetrics.scaleMetric(BASE_CODE_FONT_SP, zoomScale).dp
    val scaledLineRowHeightDp = zoomMetrics.scaleMetric(BASE_LINE_HEIGHT_UNIT, zoomScale).dp
    val scaledGutterFontDp = zoomMetrics.scaleMetric(BASE_GUTTER_FONT_SP, zoomScale).dp
    val scaledGutterTagDp = zoomMetrics.scaleMetric(BASE_GUTTER_TAG_SP, zoomScale).dp
    val scaledGutterWidthDp = zoomMetrics.scaleMetric(BASE_GUTTER_WIDTH_DP, zoomScale).dp

    // Lock TextUnits to exact pixel density of Dp so system fontScale never causes vertical drift between Gutter and Code lines
    val scaledCodeFontSp = with(density) { scaledCodeFontDp.toSp() }
    val scaledLineHeightSp = with(density) { scaledLineRowHeightDp.toSp() }
    val scaledGutterFontSp = with(density) { scaledGutterFontDp.toSp() }
    val scaledGutterTagSp = with(density) { scaledGutterTagDp.toSp() }

    var fullCodeText by remember(activeTabId) { mutableStateOf(codeContent) }
    var fullSelectionStart by remember(activeTabId) {
        mutableIntStateOf(cursorIndex.coerceIn(0, codeContent.length))
    }
    var fullSelectionEnd by remember(activeTabId) {
        mutableIntStateOf(cursorIndex.coerceIn(0, codeContent.length))
    }
    var activeWindowComposition by remember(activeTabId) { mutableStateOf<TextRange?>(null) }

    val editState = remember(activeTabId) {
        val initCursor = cursorIndex.coerceIn(0, codeContent.length)
        ActiveWindowEditState(
            fullText = codeContent,
            windowStartChar = 0,
            windowEndChar = codeContent.length,
            windowText = codeContent,
            fullSelStart = initCursor,
            fullSelEnd = initCursor,
            lastSentText = codeContent,
            lastSentCursor = initCursor
        )
    }

    var editorCtrlActive by remember(activeTabId) { mutableStateOf(false) }
    var editorAltActive by remember(activeTabId) { mutableStateOf(false) }
    var isControlBarExpanded by remember { mutableStateOf(false) }
    val toggleChevronRotation by animateFloatAsState(
        targetValue = if (isControlBarExpanded) 180f else 0f,
        label = "control_bar_chevron_rotation"
    )

    LaunchedEffect(codeContent, cursorIndex) {
        val safeCursor = cursorIndex.coerceIn(0, codeContent.length)
        // Ignore echoes of our own edits/cursor updates sent via onCodeAndCursorChange
        // so rapid Backspace holds or active text selections are never overwritten or collapsed
        if ((codeContent === editState.lastSentText || codeContent == editState.lastSentText) &&
            safeCursor == editState.lastSentCursor
        ) {
            return@LaunchedEffect
        }
        if (fullCodeText != codeContent || fullSelectionStart != safeCursor) {
            editState.lastSentText = codeContent
            editState.lastSentCursor = safeCursor
            editState.fullText = codeContent
            editState.fullSelStart = safeCursor
            editState.fullSelEnd = safeCursor
            fullCodeText = codeContent
            fullSelectionStart = safeCursor
            fullSelectionEnd = safeCursor
            activeWindowComposition = null
        }
    }

    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var codeViewportWidthPx by remember { mutableIntStateOf(0) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val rootView = LocalView.current
    var offWindowTapTicket by remember { mutableIntStateOf(0) }

    LaunchedEffect(offWindowTapTicket) {
        if (offWindowTapTicket <= 0) return@LaunchedEffect
        withFrameNanos { }
        try {
            editorFocusRequester.requestFocus()
        } catch (_: Throwable) {
        }
        keyboardController?.show()
        try {
            val imm = rootView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(rootView, InputMethodManager.SHOW_IMPLICIT)
        } catch (_: Throwable) {
        }
    }

    val lineIndex = remember(fullCodeText) {
        buildEditorLineIndex(fullCodeText)
    }
    val totalLines = lineIndex.lineCount

    val (currentLine, currentColumn) = remember(lineIndex, fullSelectionStart) {
        lineIndex.lineAndColumnAt(fullSelectionStart)
    }

    // Dynamic line-delta window tracking: adjusts trackedWinEndLine by lineDelta whenever
    // newlines are inserted or deleted inside the window so windowText stays 100% identical
    // to the IME's edited text without forcing InputMethodManager.restartInput mid-edit.
    var trackedWinStartLine by remember(activeTabId) { mutableIntStateOf(1) }
    var trackedWinEndLine by remember(activeTabId) { mutableIntStateOf(1) }
    var trackedTotalLines by remember(activeTabId) { mutableIntStateOf(0) }

    var nextStartLine = trackedWinStartLine
    var nextEndLine = trackedWinEndLine
    if (trackedTotalLines <= 0) {
        nextStartLine = (currentLine - ACTIVE_EDIT_WINDOW_LINE_RADIUS).coerceAtLeast(1)
        nextEndLine = (currentLine + ACTIVE_EDIT_WINDOW_LINE_RADIUS).coerceAtMost(totalLines)
    } else {
        val lineDelta = totalLines - trackedTotalLines
        if (lineDelta != 0) {
            nextEndLine = (nextEndLine + lineDelta).coerceIn(nextStartLine, totalLines)
        }
        nextStartLine = nextStartLine.coerceIn(1, totalLines)
        nextEndLine = nextEndLine.coerceIn(nextStartLine, totalLines)
        val nearTopEdge = nextStartLine > 1 && (currentLine - nextStartLine) < 8
        val nearBottomEdge = nextEndLine < totalLines && (nextEndLine - currentLine) < 8
        val outOfWindow = currentLine < nextStartLine || currentLine > nextEndLine
        val windowTooLarge = (nextEndLine - nextStartLine) > ACTIVE_EDIT_WINDOW_LINE_RADIUS * 3
        if (outOfWindow || nearTopEdge || nearBottomEdge || windowTooLarge) {
            nextStartLine = (currentLine - ACTIVE_EDIT_WINDOW_LINE_RADIUS).coerceAtLeast(1)
            nextEndLine = (currentLine + ACTIVE_EDIT_WINDOW_LINE_RADIUS).coerceAtMost(totalLines)
        }
    }
    if (trackedWinStartLine != nextStartLine) trackedWinStartLine = nextStartLine
    if (trackedWinEndLine != nextEndLine) trackedWinEndLine = nextEndLine
    if (trackedTotalLines != totalLines) trackedTotalLines = totalLines

    val windowStartLine = nextStartLine
    val windowEndLine = nextEndLine
    val windowStartChar = lineIndex.lineStart(windowStartLine).coerceIn(0, fullCodeText.length)
    val windowEndChar = lineIndex.lineEnd(windowEndLine).coerceIn(windowStartChar, fullCodeText.length)

    val windowText = remember(fullCodeText, windowStartChar, windowEndChar) {
        fullCodeText.substring(windowStartChar, windowEndChar)
    }
    val localSelStart = (fullSelectionStart - windowStartChar).coerceIn(0, windowText.length)
    val localSelEnd = (fullSelectionEnd - windowStartChar).coerceIn(0, windowText.length)
    val safeComposition = activeWindowComposition?.let { comp ->
        if (comp.start >= 0 && comp.end <= windowText.length && comp.start <= comp.end) comp else null
    }
    val windowTextFieldValue = remember(windowText, localSelStart, localSelEnd, safeComposition) {
        TextFieldValue(
            text = windowText,
            selection = TextRange(localSelStart, localSelEnd),
            composition = safeComposition
        )
    }

    // Synchronize active window edit state with current composition slice
    editState.fullText = fullCodeText
    editState.windowStartChar = windowStartChar
    editState.windowEndChar = windowEndChar
    editState.windowText = windowText
    editState.fullSelStart = fullSelectionStart
    editState.fullSelEnd = fullSelectionEnd

    // Auto-scroll viewport only when cursor line or selection offset moves outside visible area
    LaunchedEffect(currentLine, fullSelectionStart) {
        if (viewportHeightPx <= 0) return@LaunchedEffect
        val topPadPx = with(density) { 12.dp.toPx() }
        val rowHeightPx = with(density) { scaledLineRowHeightDp.toPx() }
        val lineTopPx = topPadPx + (currentLine - 1) * rowHeightPx
        val lineBottomPx = lineTopPx + rowHeightPx
        val currentScroll = verticalScrollState.value
        val bottomMarginPx = with(density) { 24.dp.toPx() }
        val topMarginPx = with(density) { 8.dp.toPx() }
        if (lineBottomPx + bottomMarginPx > currentScroll + viewportHeightPx) {
            val target = (lineBottomPx + bottomMarginPx - viewportHeightPx).toInt().coerceAtLeast(0)
            verticalScrollState.scrollTo(target)
        } else if (lineTopPx - topMarginPx < currentScroll) {
            val target = (lineTopPx - topMarginPx).toInt().coerceAtLeast(0)
            verticalScrollState.scrollTo(target)
        }
    }

    val lineSymbolMap = remember(analysisSnapshot) {
        val map = HashMap<Int, CodeSymbol.Kind>()
        for (sym in analysisSnapshot.symbols) {
            if (sym.kind == CodeSymbol.Kind.CLASS ||
                sym.kind == CodeSymbol.Kind.INTERFACE ||
                sym.kind == CodeSymbol.Kind.METHOD ||
                sym.kind == CodeSymbol.Kind.FIELD
            ) {
                map[sym.lineNumber] = sym.kind
            }
        }
        map
    }

    val editorTextStyle = remember(scaledCodeFontSp, scaledLineHeightSp) {
        TextStyle(
            fontFamily = JetBrainsMonoFamily,
            fontSize = scaledCodeFontSp,
            lineHeight = scaledLineHeightSp,
            color = TextHighContrast,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.None
            )
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGrayDeepCanvas)
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
    ) {
        if (activeTabId.isEmpty()) {
            EmptyEditorState(
                onOpenFileManager = onOpenFileManager,
                modifier = Modifier.weight(1f)
            )
        } else {
            // 1. Java Scope Breadcrumb Bar
            AstBreadcrumbStrip(
                breadcrumb = scopeBreadcrumb.ifEmpty { activeFilePath },
                isValid = analysisSnapshot.isStructurallyValid,
                diagnosticCount = analysisSnapshot.diagnostics.size,
                statusBannerMessage = statusBannerMessage
            )

            // 2. Main Synchronized Gutter + Viewport-Virtualized Syntax Highlighted Editor Surface with Two-Finger Pinch Zoom
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged {
                        if (viewportHeightPx != it.height) {
                            viewportHeightPx = it.height
                        }
                    }
                    .twoFingerPinchZoom(
                        key = activeTabId,
                        onZoomFactor = onPinchZoom
                    )
                    .testTag("java_editor_zoom_container")
            ) {
                Row(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Viewport-Virtualized Single-Canvas Gutter (O(visible lines) rendering, viewport-bounded height)
                    VirtualizedEditorGutter(
                        totalLines = totalLines,
                        currentLine = currentLine,
                        lineSymbolMap = lineSymbolMap,
                        verticalScrollState = verticalScrollState,
                        viewportHeightPxProvider = { viewportHeightPx },
                        gutterWidthDp = scaledGutterWidthDp,
                        lineRowHeightDp = scaledLineRowHeightDp,
                        gutterFontSp = scaledGutterFontSp,
                        gutterTagSp = scaledGutterTagSp
                    )

                    VerticalDivider(thickness = 1.dp, color = DarkGrayBorder)

                    // Windowed Viewport-Virtualized Code Area
                    val topSpacerLines = (windowStartLine - 1).coerceAtLeast(0)
                    val bottomSpacerLines = (totalLines - windowEndLine).coerceAtLeast(0)
                    val codeViewportWidthDp = with(density) { codeViewportWidthPx.toDp() }
                    val estimatedContentWidthDp = remember(lineIndex.maxLineCharLength, scaledCodeFontDp, codeViewportWidthDp) {
                        val charWidthDp = scaledCodeFontDp * 0.62f
                        maxOf(
                            (charWidthDp * (lineIndex.maxLineCharLength + 8)).coerceIn(360.dp, 2000.dp),
                            codeViewportWidthDp.coerceAtMost(2000.dp)
                        )
                    }
                    val innerTextWidthDp = (estimatedContentWidthDp - 24.dp).coerceIn(320.dp, 1976.dp)
                    val handleOffWindowCursorMove: (Int) -> Unit = { newCursor ->
                        activeWindowComposition = null
                        editState.fullSelStart = newCursor
                        editState.fullSelEnd = newCursor
                        editState.lastSentText = fullCodeText
                        editState.lastSentCursor = newCursor
                        fullSelectionStart = newCursor
                        fullSelectionEnd = newCursor
                        onCodeAndCursorChange(fullCodeText, newCursor)
                        offWindowTapTicket++
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onSizeChanged {
                                if (codeViewportWidthPx != it.width) {
                                    codeViewportWidthPx = it.width
                                }
                            }
                            .horizontalScroll(horizontalScrollState)
                    ) {
                        // Layer 1: Single-node viewport-culled Canvas that draws the active-line highlight
                        // and renders syntax-highlighted text for all visible lines outside the active edit window
                        VirtualizedOffWindowCodeCanvas(
                            lineIndex = lineIndex,
                            currentLine = currentLine,
                            windowStartLine = windowStartLine,
                            windowEndLine = windowEndLine,
                            verticalScrollState = verticalScrollState,
                            viewportHeightPxProvider = { viewportHeightPx },
                            lineRowHeightDp = scaledLineRowHeightDp,
                            codeFontSp = scaledCodeFontSp,
                            minCanvasWidthDp = estimatedContentWidthDp
                        )

                        // Layer 2: Chunked Virtual Top Spacers + Bounded Active BasicTextField + Chunked Virtual Bottom Spacers
                        Column(
                            modifier = Modifier
                                .width(estimatedContentWidthDp)
                                .fillMaxHeight()
                                .verticalScroll(verticalScrollState)
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            if (topSpacerLines > 0) {
                                ChunkedVirtualLineSpacer(
                                    startLineNumber = 1,
                                    spacerLineCount = topSpacerLines,
                                    maxValidLine = (windowStartLine - 1).coerceAtLeast(1),
                                    innerTextWidthDp = innerTextWidthDp,
                                    lineRowHeightDp = scaledLineRowHeightDp,
                                    codeFontSp = scaledCodeFontSp,
                                    lineIndex = lineIndex,
                                    onTapMoveCursor = handleOffWindowCursorMove
                                )
                            }

                            BasicTextField(
                                value = windowTextFieldValue,
                                onValueChange = { updated ->
                                    activeWindowComposition = updated.composition
                                    val newWinText = updated.text
                                    val newLocalStart = updated.selection.start.coerceIn(0, newWinText.length)
                                    val newLocalEnd = updated.selection.end.coerceIn(0, newWinText.length)

                                    val curFullText = editState.fullText
                                    val curWinStart = editState.windowStartChar.coerceIn(0, curFullText.length)
                                    val curWinEnd = editState.windowEndChar.coerceIn(curWinStart, curFullText.length)
                                    val curWinText = editState.windowText
                                    val prevSelStart = editState.fullSelStart
                                    val prevSelEnd = editState.fullSelEnd

                                    if (newWinText == curWinText) {
                                        val nextFullStart = (curWinStart + newLocalStart).coerceIn(0, curFullText.length)
                                        val nextFullEnd = (curWinStart + newLocalEnd).coerceIn(0, curFullText.length)
                                        if (prevSelStart != nextFullStart || prevSelEnd != nextFullEnd ||
                                            fullSelectionStart != nextFullStart || fullSelectionEnd != nextFullEnd
                                        ) {
                                            editState.fullSelStart = nextFullStart
                                            editState.fullSelEnd = nextFullEnd
                                            editState.lastSentText = curFullText
                                            editState.lastSentCursor = nextFullStart
                                            fullSelectionStart = nextFullStart
                                            fullSelectionEnd = nextFullEnd
                                            onCodeAndCursorChange(curFullText, nextFullStart)
                                        }
                                        return@BasicTextField
                                    }

                                    if (newWinText.length > curWinText.length && newLocalStart > 0) {
                                        val typedChar = newWinText[newLocalStart - 1]
                                        if (editorCtrlActive) {
                                            editorCtrlActive = false
                                            onInsertSnippetOrSymbol("Ctrl+$typedChar")
                                            return@BasicTextField
                                        } else if (editorAltActive) {
                                            editorAltActive = false
                                            onInsertSnippetOrSymbol("Alt+$typedChar")
                                            return@BasicTextField
                                        }
                                    }

                                    val prefix = curFullText.substring(0, curWinStart)
                                    val suffix = curFullText.substring(curWinEnd)
                                    val splicedFullText = StringBuilder(prefix.length + newWinText.length + suffix.length)
                                        .append(prefix)
                                        .append(newWinText)
                                        .append(suffix)
                                        .toString()
                                    val splicedFullCursor = (curWinStart + newLocalStart).coerceIn(0, splicedFullText.length)
                                    val splicedFullEnd = (curWinStart + newLocalEnd).coerceIn(0, splicedFullText.length)

                                    if (activeFilePath.endsWith(".java", ignoreCase = true) &&
                                        newWinText.length > curWinText.length && newLocalStart > 0) {
                                        val typedChar = newWinText[newLocalStart - 1]
                                        if (typedChar == '\n' || typedChar == '}') {
                                            val adjusted = liveFormatter.applySmartTypingAdjustments(
                                                curFullText,
                                                prevSelStart,
                                                prevSelEnd,
                                                splicedFullText,
                                                splicedFullCursor,
                                                activeFilePath
                                            )
                                            if (adjusted.transformed) {
                                                val adjText = adjusted.text
                                                val adjCursor = adjusted.cursorIndex.coerceIn(0, adjText.length)
                                                val lengthDelta = adjText.length - splicedFullText.length
                                                val adjWinStart = curWinStart.coerceIn(0, adjText.length)
                                                val adjWinEnd = (curWinStart + newWinText.length + lengthDelta)
                                                    .coerceIn(adjWinStart, adjText.length)
                                                activeWindowComposition = null
                                                editState.fullText = adjText
                                                editState.windowStartChar = adjWinStart
                                                editState.windowEndChar = adjWinEnd
                                                editState.windowText = adjText.substring(adjWinStart, adjWinEnd)
                                                editState.fullSelStart = adjCursor
                                                editState.fullSelEnd = adjCursor
                                                editState.lastSentText = adjText
                                                editState.lastSentCursor = adjCursor
                                                fullCodeText = adjText
                                                fullSelectionStart = adjCursor
                                                fullSelectionEnd = adjCursor
                                                onCodeAndCursorChange(adjText, adjCursor)
                                                return@BasicTextField
                                            }
                                        }
                                    }

                                    val newWinEnd = (curWinStart + newWinText.length).coerceIn(curWinStart, splicedFullText.length)
                                    editState.fullText = splicedFullText
                                    editState.windowStartChar = curWinStart
                                    editState.windowEndChar = newWinEnd
                                    editState.windowText = newWinText
                                    editState.fullSelStart = splicedFullCursor
                                    editState.fullSelEnd = splicedFullEnd
                                    editState.lastSentText = splicedFullText
                                    editState.lastSentCursor = splicedFullCursor

                                    fullCodeText = splicedFullText
                                    fullSelectionStart = splicedFullCursor
                                    fullSelectionEnd = splicedFullEnd
                                    onCodeAndCursorChange(splicedFullText, splicedFullCursor)
                                },
                                textStyle = editorTextStyle,
                                onTextLayout = { layoutResult ->
                                    textLayoutResult = layoutResult
                                },
                                cursorBrush = SolidColor(FlatPurple),
                                visualTransformation = syntaxTransformation,
                                modifier = Modifier
                                    .width(innerTextWidthDp)
                                    .focusRequester(editorFocusRequester)
                                    .testTag("java_code_editor_input")
                            )

                            if (bottomSpacerLines > 0) {
                                ChunkedVirtualLineSpacer(
                                    startLineNumber = (windowEndLine + 1).coerceAtMost(totalLines),
                                    spacerLineCount = bottomSpacerLines,
                                    maxValidLine = totalLines,
                                    innerTextWidthDp = innerTextWidthDp,
                                    lineRowHeightDp = scaledLineRowHeightDp,
                                    codeFontSp = scaledCodeFontSp,
                                    lineIndex = lineIndex,
                                    onTapMoveCursor = handleOffWindowCursorMove
                                )
                            }
                        }
                    }
                }

                // 3. Floating Smart Code Completion Suggestions Overlay (Positioned Above or Below Active Line)
                if (completionCandidates.isNotEmpty() || signatureHelp != null) {
                    val topPaddingDp = 12.dp
                    val lineClearanceDp = 4.dp
                    val edgeMarginDp = 4.dp
                    val minUsablePopupHeightDp = 58.dp
                    val maxDefinedHeightDp = DEFAULT_MAX_COMPLETION_POPUP_HEIGHT

                    val viewportHeightDp = if (viewportHeightPx > 0) {
                        with(density) { viewportHeightPx.toDp() }
                    } else {
                        320.dp
                    }
                    val scrollOffsetDp = with(density) { verticalScrollState.value.toDp() }

                    val windowTopOffsetDp = scaledLineRowHeightDp * (windowStartLine - 1)
                    val safeLocalCursor = windowTextFieldValue.selection.start.coerceIn(0, windowTextFieldValue.text.length)
                    val cursorRect = try {
                        textLayoutResult?.getCursorRect(safeLocalCursor)
                    } catch (_: Throwable) {
                        null
                    }

                    val lineTopInContentDp = if (cursorRect != null && cursorRect.height > 0f) {
                        topPaddingDp + windowTopOffsetDp + with(density) { cursorRect.top.toDp() }
                    } else {
                        topPaddingDp + scaledLineRowHeightDp * (currentLine - 1)
                    }
                    val lineBottomInContentDp = if (cursorRect != null && cursorRect.height > 0f) {
                        topPaddingDp + windowTopOffsetDp + with(density) { cursorRect.bottom.toDp() }
                    } else {
                        lineTopInContentDp + scaledLineRowHeightDp
                    }

                    val rawLineTopDp = lineTopInContentDp - scrollOffsetDp
                    val rawLineBottomDp = lineBottomInContentDp - scrollOffsetDp
                    val activeLineHeightDp = (rawLineBottomDp - rawLineTopDp).coerceAtLeast(scaledLineRowHeightDp)

                    val clampedLineTopDp = if (viewportHeightDp > activeLineHeightDp) {
                        rawLineTopDp.coerceIn(0.dp, viewportHeightDp - activeLineHeightDp)
                    } else {
                        0.dp
                    }
                    val clampedLineBottomDp = (clampedLineTopDp + activeLineHeightDp).coerceAtMost(viewportHeightDp)

                    val availableAboveDp = (clampedLineTopDp - lineClearanceDp - edgeMarginDp).coerceAtLeast(0.dp)
                    val availableBelowDp = (viewportHeightDp - clampedLineBottomDp - lineClearanceDp - edgeMarginDp).coerceAtLeast(0.dp)

                    val showAbove = availableAboveDp >= minUsablePopupHeightDp ||
                        (availableAboveDp > availableBelowDp && availableBelowDp < minUsablePopupHeightDp)

                    if (showAbove) {
                        val effectiveMaxHeightDp = minOf(maxDefinedHeightDp, availableAboveDp).coerceAtLeast(44.dp)
                        val aboveContainerHeightDp = (clampedLineTopDp - lineClearanceDp).coerceAtLeast(effectiveMaxHeightDp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(aboveContainerHeightDp)
                                .padding(top = edgeMarginDp)
                                .align(Alignment.TopCenter),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            CompletionPopupOverlay(
                                prefixLabel = completionPrefix,
                                candidates = completionCandidates,
                                signatureHelp = signatureHelp,
                                onSelectCandidate = onAcceptCompletion,
                                onDismiss = onDismissCompletion,
                                maxPopupHeight = effectiveMaxHeightDp
                            )
                        }
                    } else {
                        val effectiveMaxHeightDp = minOf(maxDefinedHeightDp, availableBelowDp).coerceAtLeast(44.dp)
                        val belowTopOffsetDp = (clampedLineBottomDp + lineClearanceDp).coerceAtLeast(0.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = belowTopOffsetDp, bottom = edgeMarginDp)
                                .align(Alignment.TopCenter),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            CompletionPopupOverlay(
                                prefixLabel = completionPrefix,
                                candidates = completionCandidates,
                                signatureHelp = signatureHelp,
                                onSelectCandidate = onAcceptCompletion,
                                onDismiss = onDismissCompletion,
                                maxPopupHeight = effectiveMaxHeightDp
                            )
                        }
                    }
                }

                // 3.4 Attached Top-Right Chevron Toggle Button for ControlKeysBar (shaftless arrow)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 0.dp, bottomEnd = 0.dp))
                        .background(DarkGraySurface)
                        .border(
                            width = 1.dp,
                            color = DarkGrayBorder,
                            shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 0.dp, bottomEnd = 0.dp)
                        )
                        .clickable { isControlBarExpanded = !isControlBarExpanded }
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                        .testTag("toggle_control_keys_bar_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowUp,
                        contentDescription = if (isControlBarExpanded) "Collapse Control Keys Bar" else "Expand Control Keys Bar",
                        tint = TextHighContrast,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(toggleChevronRotation)
                    )
                }
            }

            // 3.5 Collapsible Control & Navigation Bar (Closed by default, animates up & down)
            AnimatedVisibility(
                visible = isControlBarExpanded,
                enter = expandVertically(expandFrom = Alignment.Bottom) + slideInVertically(initialOffsetY = { it }),
                exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + slideOutVertically(targetOffsetY = { it })
            ) {
                ControlKeysBar(
                    ctrlActive = editorCtrlActive,
                    altActive = editorAltActive,
                    onToggleCtrl = { editorCtrlActive = !editorCtrlActive },
                    onToggleAlt = { editorAltActive = !editorAltActive },
                    onKeyClick = { key ->
                        if (key == "↑" || key == "↓" || key == "←" || key == "→") {
                            val newCursor = moveCursorByDirection(
                                text = fullCodeText,
                                currentOffset = fullSelectionStart,
                                direction = key,
                                ctrl = editorCtrlActive
                            )
                            editorCtrlActive = false
                            editorAltActive = false
                            activeWindowComposition = null
                            editState.fullSelStart = newCursor
                            editState.fullSelEnd = newCursor
                            editState.lastSentText = fullCodeText
                            editState.lastSentCursor = newCursor
                            fullSelectionStart = newCursor
                            fullSelectionEnd = newCursor
                            onCodeAndCursorChange(fullCodeText, newCursor)
                        } else {
                            val actionText = when (key) {
                                "Tab" -> "    "
                                "Esc" -> ""
                                else -> key
                            }
                            if (actionText.isNotEmpty()) {
                                val combined = if (editorCtrlActive) "Ctrl+$actionText" else if (editorAltActive) "Alt+$actionText" else actionText
                                editorCtrlActive = false
                                editorAltActive = false
                                onInsertSnippetOrSymbol(combined)
                            } else {
                                editorCtrlActive = false
                                editorAltActive = false
                                onDismissCompletion()
                            }
                        }
                    }
                )
            }

            // 4. Quick Java Symbol Insertion Bar
            QuickSymbolBar(
                onInsertSymbol = onInsertSnippetOrSymbol
            )
        }

        // 5. Unified Single-Row Bottom Navigation & Action Bar
        BottomWorkspaceBar(
            hasActiveFile = activeTabId.isNotEmpty(),
            currentLine = currentLine,
            currentColumn = currentColumn,
            zoomPercent = zoomPercent,
            canUndo = canUndo,
            canRedo = canRedo,
            onOpenFileManager = onOpenFileManager,
            onSaveActiveFile = onSaveActiveFile,
            onSaveAllFiles = onSaveAllFiles,
            onUndo = onUndo,
            onRedo = onRedo,
            onTriggerCompletion = onTriggerCompletion,
            onFormatCode = onFormatCode,
            onResetZoom = onResetZoom
        )
    }
}

private const val MAX_LINES_PER_SPACER_CHUNK = 150

/**
 * Splits large virtual line spacers into safe chunks of at most [MAX_LINES_PER_SPACER_CHUNK] lines
 * so that no single `Modifier.height(...)` (`SizeNode`) ever exceeds Jetpack Compose's 18-bit/15-bit
 * `Constraints` bit-packing limit (`262,142` / `32,766` px), even on files with 10,000+ lines.
 */
@Composable
private fun ChunkedVirtualLineSpacer(
    startLineNumber: Int,
    spacerLineCount: Int,
    maxValidLine: Int,
    innerTextWidthDp: Dp,
    lineRowHeightDp: Dp,
    codeFontSp: TextUnit,
    lineIndex: EditorLineIndex,
    onTapMoveCursor: (Int) -> Unit
) {
    if (spacerLineCount <= 0) return
    val fullChunks = spacerLineCount / MAX_LINES_PER_SPACER_CHUNK
    val remainderLines = spacerLineCount % MAX_LINES_PER_SPACER_CHUNK
    val totalChunks = fullChunks + if (remainderLines > 0) 1 else 0

    for (chunkIdx in 0 until totalChunks) {
        val chunkLineOffset = chunkIdx * MAX_LINES_PER_SPACER_CHUNK
        val chunkLines = if (chunkIdx < fullChunks) MAX_LINES_PER_SPACER_CHUNK else remainderLines
        val chunkStartLine = startLineNumber + chunkLineOffset
        Box(
            modifier = Modifier
                .width(innerTextWidthDp)
                .height(lineRowHeightDp * chunkLines)
                .pointerInput(lineIndex, chunkStartLine, chunkLines, maxValidLine, lineRowHeightDp, codeFontSp) {
                    val moveToOffset: (Offset) -> Unit = { tapOffset ->
                        val rowHeightPx = lineRowHeightDp.toPx().coerceAtLeast(1f)
                        val charAdvancePx = (codeFontSp.toPx() * 0.6f).coerceAtLeast(1f)
                        val clickedLine = (chunkStartLine + (tapOffset.y / rowHeightPx).toInt())
                            .coerceIn(chunkStartLine, (chunkStartLine + chunkLines - 1).coerceAtMost(maxValidLine))
                        val clickedCol = (tapOffset.x / charAdvancePx).roundToInt().coerceAtLeast(0)
                        val targetStart = lineIndex.lineStart(clickedLine)
                        val targetEnd = lineIndex.lineEnd(clickedLine)
                        val newCursor = (targetStart + clickedCol).coerceAtMost(targetEnd)
                        onTapMoveCursor(newCursor)
                    }
                    detectTapGestures(
                        onTap = moveToOffset,
                        onLongPress = moveToOffset
                    )
                }
        )
    }
}

/**
 * Single-node viewport-culled code canvas renderer for lines outside the active BasicTextField window.
 * Uses viewport-bounded height (`fillMaxHeight()`) and translates by `verticalScrollState.value` in `onDraw`
 * so `Constraints` never overflow on arbitrarily large files.
 */
@Composable
private fun VirtualizedOffWindowCodeCanvas(
    lineIndex: EditorLineIndex,
    currentLine: Int,
    windowStartLine: Int,
    windowEndLine: Int,
    verticalScrollState: ScrollState,
    viewportHeightPxProvider: () -> Int,
    lineRowHeightDp: Dp,
    codeFontSp: TextUnit,
    minCanvasWidthDp: Dp
) {
    val totalLines = lineIndex.lineCount
    val verticalPaddingDp = 12.dp
    val horizontalPaddingDp = 12.dp

    val activeRowTint = remember { FlatPurpleSurface.copy(alpha = 0.22f) }
    val lexer = remember { JavaFastLexer() }

    val defaultTextArgb = remember { TextHighContrast.toArgb() }
    val keywordArgb = remember { FlatPurpleBright.toArgb() }
    val annotationArgb = remember { FlatPurple.toArgb() }
    val typeIdArgb = remember { FlatBlueBright.toArgb() }
    val methodIdArgb = remember { FlatBlue.toArgb() }
    val stringArgb = remember { FlatGreenBright.toArgb() }
    val numberArgb = remember { FlatGreen.toArgb() }
    val commentArgb = remember { TextLowContrast.toArgb() }
    val operatorArgb = remember { TextMediumContrast.toArgb() }

    val codePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.LEFT
            typeface = Typeface.MONOSPACE
        }
    }

    Canvas(
        modifier = Modifier
            .width(minCanvasWidthDp)
            .fillMaxHeight()
            .clipToBounds()
    ) {
        val topPadPx = verticalPaddingDp.toPx()
        val leftPadPx = horizontalPaddingDp.toPx()
        val rowHeightPx = lineRowHeightDp.toPx().coerceAtLeast(1f)
        val scrollY = verticalScrollState.value.toFloat()
        val vpHeightPx = viewportHeightPxProvider()
        val effectiveViewportPx = if (size.height > 0f) size.height else if (vpHeightPx > 0) vpHeightPx.toFloat() else 2400f

        // 1. Highlight active cursor row in viewport coordinates
        val activeRowTopY = topPadPx + (currentLine - 1) * rowHeightPx - scrollY
        if (activeRowTopY + rowHeightPx >= 0f && activeRowTopY <= effectiveViewportPx) {
            drawRect(
                color = activeRowTint,
                topLeft = Offset(0f, activeRowTopY),
                size = Size(size.width, rowHeightPx)
            )
        }

        val firstVisibleLine = (((scrollY - topPadPx) / rowHeightPx).toInt() - 3).coerceIn(1, totalLines)
        val lastVisibleLine = (((scrollY + effectiveViewportPx - topPadPx) / rowHeightPx).toInt() + 4).coerceIn(firstVisibleLine, totalLines)

        // Fast exit if the entire visible viewport is already inside the live BasicTextField window
        if (firstVisibleLine >= windowStartLine && lastVisibleLine <= windowEndLine) {
            return@Canvas
        }

        codePaint.textSize = codeFontSp.toPx()
        val fm = codePaint.fontMetrics
        val baselineOffset = (rowHeightPx - (fm.descent - fm.ascent)) / 2f - fm.ascent
        val charAdvancePx = codePaint.measureText("M").coerceAtLeast(1f)
        val nativeCanvas = drawContext.canvas.nativeCanvas

        for (lineNum in firstVisibleLine..lastVisibleLine) {
            if (lineNum in windowStartLine..windowEndLine) continue
            val lineStr = lineIndex.getLineText(lineNum)
            if (lineStr.isEmpty()) continue

            val baselineY = topPadPx + (lineNum - 1) * rowHeightPx + baselineOffset - scrollY
            val spans = lineIndex.getLineTokens(lineNum, lexer)

            for (idx in 0 until spans.size) {
                val span = spans[idx]
                if (span.type == TokenType.WHITESPACE) continue
                val start = span.start.coerceIn(0, lineStr.length)
                val end = span.end.coerceIn(start, lineStr.length)
                if (start >= end) continue

                codePaint.color = when (span.type) {
                    TokenType.KEYWORD, TokenType.BRACKET_DELIMITER -> keywordArgb
                    TokenType.ANNOTATION -> annotationArgb
                    TokenType.TYPE_IDENTIFIER -> typeIdArgb
                    TokenType.METHOD_IDENTIFIER -> methodIdArgb
                    TokenType.STRING_LITERAL, TokenType.CHAR_LITERAL -> stringArgb
                    TokenType.NUMBER_LITERAL -> numberArgb
                    TokenType.COMMENT -> commentArgb
                    TokenType.OPERATOR, TokenType.PUNCTUATION -> operatorArgb
                    else -> defaultTextArgb
                }

                val tokenX = leftPadPx + start * charAdvancePx
                nativeCanvas.drawText(lineStr, start, end, tokenX, baselineY, codePaint)
            }
        }
    }
}

/**
 * Single-node viewport-culled gutter renderer.
 * Uses viewport-bounded height (`fillMaxHeight()`) and translates by `verticalScrollState.value` in `onDraw`
 * so `Constraints` never overflow when opening large files.
 */
@Composable
private fun VirtualizedEditorGutter(
    totalLines: Int,
    currentLine: Int,
    lineSymbolMap: Map<Int, CodeSymbol.Kind>,
    verticalScrollState: ScrollState,
    viewportHeightPxProvider: () -> Int,
    gutterWidthDp: Dp,
    lineRowHeightDp: Dp,
    gutterFontSp: TextUnit,
    gutterTagSp: TextUnit
) {
    val verticalPaddingDp = 12.dp

    val activeHighlightColor = remember { FlatPurpleSurface.copy(alpha = 0.65f) }
    val activeLineNumberArgb = remember { FlatPurple.toArgb() }
    val inactiveLineNumberArgb = remember { TextLowContrast.toArgb() }
    val classSymbolArgb = remember { FlatPurple.toArgb() }
    val methodSymbolArgb = remember { FlatBlue.toArgb() }
    val fieldSymbolArgb = remember { FlatGreen.toArgb() }

    val lineNumberPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.MONOSPACE
        }
    }
    val activeLineNumberPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val symbolTagPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.LEFT
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }

    Canvas(
        modifier = Modifier
            .width(gutterWidthDp)
            .fillMaxHeight()
            .background(DarkGrayGutter)
            .clipToBounds()
    ) {
        val topPadPx = verticalPaddingDp.toPx()
        val rowHeightPx = lineRowHeightDp.toPx().coerceAtLeast(1f)
        val horizPadPx = 6.dp.toPx()

        val scrollY = verticalScrollState.value.toFloat()
        val vpHeightPx = viewportHeightPxProvider()
        val effectiveViewportPx = if (size.height > 0f) size.height else if (vpHeightPx > 0) vpHeightPx.toFloat() else 2400f

        val firstVisibleLine = (((scrollY - topPadPx) / rowHeightPx).toInt() - 3).coerceIn(1, totalLines)
        val lastVisibleLine = (((scrollY + effectiveViewportPx - topPadPx) / rowHeightPx).toInt() + 4).coerceIn(firstVisibleLine, totalLines)

        val numFontPx = gutterFontSp.toPx()
        val tagFontPx = gutterTagSp.toPx()

        lineNumberPaint.textSize = numFontPx
        lineNumberPaint.color = inactiveLineNumberArgb

        activeLineNumberPaint.textSize = numFontPx
        activeLineNumberPaint.color = activeLineNumberArgb

        symbolTagPaint.textSize = tagFontPx

        val numFontMetrics = lineNumberPaint.fontMetrics
        val numBaselineOffset = (rowHeightPx - (numFontMetrics.descent - numFontMetrics.ascent)) / 2f - numFontMetrics.ascent

        val tagFontMetrics = symbolTagPaint.fontMetrics
        val tagBaselineOffset = (rowHeightPx - (tagFontMetrics.descent - tagFontMetrics.ascent)) / 2f - tagFontMetrics.ascent

        val rightTextX = size.width - horizPadPx
        val leftTagX = horizPadPx
        val nativeCanvas = drawContext.canvas.nativeCanvas

        for (lineNum in firstVisibleLine..lastVisibleLine) {
            val rowTopY = topPadPx + (lineNum - 1) * rowHeightPx - scrollY
            val isCurrent = lineNum == currentLine

            if (isCurrent) {
                drawRect(
                    color = activeHighlightColor,
                    topLeft = Offset(0f, rowTopY),
                    size = Size(size.width, rowHeightPx)
                )
            }

            val symbolKind = lineSymbolMap[lineNum]
            if (symbolKind != null) {
                val symTag: String
                val symArgb: Int
                when (symbolKind) {
                    CodeSymbol.Kind.CLASS, CodeSymbol.Kind.INTERFACE -> {
                        symTag = "C"
                        symArgb = classSymbolArgb
                    }
                    CodeSymbol.Kind.METHOD -> {
                        symTag = "M"
                        symArgb = methodSymbolArgb
                    }
                    else -> {
                        symTag = "F"
                        symArgb = fieldSymbolArgb
                    }
                }
                symbolTagPaint.color = symArgb
                nativeCanvas.drawText(symTag, leftTagX, rowTopY + tagBaselineOffset, symbolTagPaint)
            }

            val numPaint = if (isCurrent) activeLineNumberPaint else lineNumberPaint
            nativeCanvas.drawText(lineNum.toString(), rightTextX, rowTopY + numBaselineOffset, numPaint)
        }
    }
}

@Composable
private fun AstBreadcrumbStrip(
    breadcrumb: String,
    isValid: Boolean,
    diagnosticCount: Int,
    statusBannerMessage: String?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkGrayBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Code,
                    contentDescription = null,
                    tint = FlatBlue,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusBannerMessage ?: breadcrumb,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (statusBannerMessage != null) FlatGreen else TextMediumContrast,
                        fontSize = 11.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!isValid && diagnosticCount > 0) {
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(FlatRedError.copy(alpha = 0.18f))
                        .border(
                            width = 1.dp,
                            color = FlatRedError.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("ast_status_badge"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = FlatRedError,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$diagnosticCount Issue(s)",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = FlatRedError,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp
                        )
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
    }
}

@Composable
private fun QuickSymbolBar(
    onInsertSymbol: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkGraySurface)
    ) {
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            QUICK_JAVA_SYMBOLS.forEach { symbol ->
                val label = if (symbol == "    ") "Tab" else symbol
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 30.dp, minHeight = 30.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(DarkGraySurfaceElevated)
                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(5.dp))
                        .clickable { onInsertSymbol(symbol) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("quick_symbol_$label"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (label == "{" || label == "}") FlatPurple else TextHighContrast,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomWorkspaceBar(
    hasActiveFile: Boolean,
    currentLine: Int,
    currentColumn: Int,
    zoomPercent: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    onOpenFileManager: () -> Unit,
    onSaveActiveFile: () -> Unit,
    onSaveAllFiles: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTriggerCompletion: () -> Unit,
    onFormatCode: () -> Unit,
    onResetZoom: () -> Unit
) {
    var lastSaveClickTimeMs by remember { mutableLongStateOf(0L) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkGraySurface)
    ) {
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Compact single-row backgroundless white icon buttons
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // 1. File Manager (Folder icon)
                IconButton(
                    onClick = onOpenFileManager,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("open_file_manager_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = stringResource(R.string.action_files),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // 1.5 Save Icon Button (Single tap = Save Active File, Double tap = Save All Open Files)
                IconButton(
                    onClick = {
                        val now = System.currentTimeMillis()
                        if (now - lastSaveClickTimeMs <= 380L) {
                            lastSaveClickTimeMs = 0L
                            onSaveAllFiles()
                        } else {
                            lastSaveClickTimeMs = now
                            onSaveActiveFile()
                        }
                    },
                    enabled = hasActiveFile,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("save_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Save,
                        contentDescription = "Save File (Double tap to Save All)",
                        tint = if (hasActiveFile) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // 2. Undo
                IconButton(
                    onClick = onUndo,
                    enabled = hasActiveFile && canUndo,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("undo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Undo,
                        contentDescription = stringResource(R.string.action_undo),
                        tint = if (hasActiveFile && canUndo) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // 3. Redo
                IconButton(
                    onClick = onRedo,
                    enabled = hasActiveFile && canRedo,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("redo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Redo,
                        contentDescription = stringResource(R.string.action_redo),
                        tint = if (hasActiveFile && canRedo) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // 4. Code Suggestions
                IconButton(
                    onClick = onTriggerCompletion,
                    enabled = hasActiveFile,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("trigger_completion_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = stringResource(R.string.action_complete),
                        tint = if (hasActiveFile) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // 5. Format Code
                IconButton(
                    onClick = onFormatCode,
                    enabled = hasActiveFile,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("format_code_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoFixHigh,
                        contentDescription = stringResource(R.string.action_format),
                        tint = if (hasActiveFile) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Right: Two-row Column for Line (Ln) and Column (Col) + Zoom Badge
            if (hasActiveFile) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    // Two-row vertical column: Row 1 = Ln, Row 2 = Col
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.testTag("cursor_line_col_column")
                    ) {
                        Text(
                            text = "Ln $currentLine",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextHighContrast,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        Text(
                            text = "Col $currentColumn",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextMediumContrast,
                                fontSize = 10.sp,
                                lineHeight = 12.sp
                            )
                        )
                    }

                    // Pinch-Zoom Percentage Badge (tap to reset to 100%)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (zoomPercent != 100) FlatBlueSurface else DarkGraySurfaceElevated)
                            .border(
                                width = 1.dp,
                                color = if (zoomPercent != 100) FlatBlue.copy(alpha = 0.6f) else DarkGrayBorder,
                                shape = RoundedCornerShape(4.dp)
                            )
                            .clickable(onClick = onResetZoom)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("zoom_reset_badge"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ZoomIn,
                            contentDescription = "Zoom percentage",
                            tint = if (zoomPercent != 100) FlatBlue else TextMediumContrast,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "$zoomPercent%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (zoomPercent != 100) TextHighContrast else TextMediumContrast,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyEditorState(
    onOpenFileManager: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.FolderOpen,
                contentDescription = null,
                tint = FlatPurple,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = stringResource(R.string.no_open_tabs_title),
                style = MaterialTheme.typography.titleMedium.copy(
                    color = TextHighContrast,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = stringResource(R.string.no_open_tabs_subtitle),
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextMediumContrast,
                    textAlign = TextAlign.Center
                )
            )
            Button(
                onClick = onOpenFileManager,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FlatPurple,
                    contentColor = TextHighContrast
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("empty_state_open_files_button")
            ) {
                Text(text = stringResource(R.string.open_file_manager_cta))
            }
        }
    }
}

private fun countLinesInText(text: String): Int {
    if (text.isEmpty()) return 1
    var lines = 1
    for (i in 0 until text.length) {
        if (text[i] == '\n') {
            lines++
        }
    }
    return lines
}

private fun computeLineAndColumn(text: String, cursorOffset: Int): Pair<Int, Int> {
    val safeOffset = cursorOffset.coerceIn(0, text.length)
    var line = 1
    var lastNewLineIdx = -1
    for (i in 0 until safeOffset) {
        if (text[i] == '\n') {
            line++
            lastNewLineIdx = i
        }
    }
    val col = safeOffset - lastNewLineIdx
    return line to col
}

private fun moveCursorByDirection(
    text: String,
    currentOffset: Int,
    direction: String,
    ctrl: Boolean
): Int {
    if (text.isEmpty()) return 0
    val safeOffset = currentOffset.coerceIn(0, text.length)
    return when (direction) {
        "←" -> {
            if (!ctrl) {
                (safeOffset - 1).coerceAtLeast(0)
            } else {
                var idx = (safeOffset - 1).coerceAtLeast(0)
                while (idx > 0 && text[idx - 1].isWhitespace()) idx--
                while (idx > 0 && (text[idx - 1].isLetterOrDigit() || text[idx - 1] == '_')) idx--
                idx
            }
        }
        "→" -> {
            if (!ctrl) {
                (safeOffset + 1).coerceAtMost(text.length)
            } else {
                var idx = safeOffset
                while (idx < text.length && text[idx].isWhitespace()) idx++
                while (idx < text.length && (text[idx].isLetterOrDigit() || text[idx] == '_')) idx++
                idx.coerceAtMost(text.length)
            }
        }
        "↑" -> {
            val lineStart = if (safeOffset > 0) text.lastIndexOf('\n', safeOffset - 1) + 1 else 0
            if (lineStart == 0) {
                0
            } else {
                val col = safeOffset - lineStart
                val prevLineEnd = lineStart - 1
                val prevLineStart = if (prevLineEnd > 0) text.lastIndexOf('\n', prevLineEnd - 1) + 1 else 0
                val prevLineLen = prevLineEnd - prevLineStart
                prevLineStart + col.coerceAtMost(prevLineLen)
            }
        }
        "↓" -> {
            val lineStart = if (safeOffset > 0) text.lastIndexOf('\n', safeOffset - 1) + 1 else 0
            val col = safeOffset - lineStart
            val lineEnd = text.indexOf('\n', safeOffset)
            if (lineEnd == -1) {
                text.length
            } else {
                val nextLineStart = lineEnd + 1
                val nextLineEnd = text.indexOf('\n', nextLineStart).let { if (it == -1) text.length else it }
                val nextLineLen = nextLineEnd - nextLineStart
                nextLineStart + col.coerceAtMost(nextLineLen)
            }
        }
        else -> safeOffset
    }
}


