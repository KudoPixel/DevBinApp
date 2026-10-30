package com.example.ui.modules.editor

import android.graphics.Paint
import android.graphics.Typeface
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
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
import com.example.core.formatter.JavaSourceFormatter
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
import com.example.ui.theme.FlatBlueSurface
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatPurpleSurface
import com.example.ui.theme.FlatRedError
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextLowContrast
import com.example.ui.theme.TextMediumContrast

private val QUICK_JAVA_SYMBOLS = listOf(
    "{", "}", "(", ")", "[", "]", ";", ".", "=", "\"", "    "
)

private const val BASE_CODE_FONT_SP = 13.5f
private const val BASE_LINE_HEIGHT_UNIT = 21f
private const val BASE_GUTTER_FONT_SP = 12f
private const val BASE_GUTTER_TAG_SP = 9f
private const val BASE_GUTTER_WIDTH_DP = 56f

/**
 * Isolated Java Code Editor Canvas & Bottom Workspace Bar module.
 * Responsibility: Render syntax-highlighted editable code buffer with two-finger pinch-to-zoom,
 * viewport-virtualized line numbers, completion popup, quick symbol strip, and unified bottom control bar.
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

    LaunchedEffect(activeTabId, verticalScrollState) {
        if (activeTabId.isEmpty()) {
            onHeaderBarVisibilityChange(true)
            return@LaunchedEffect
        }
        var lastScroll = verticalScrollState.value
        var downAccumulated = 0
        var upAccumulated = 0
        var currentlyVisible = true
        snapshotFlow { verticalScrollState.value }
            .collect { currentScroll ->
                val delta = currentScroll - lastScroll
                lastScroll = currentScroll
                if (currentScroll <= 12) {
                    downAccumulated = 0
                    upAccumulated = 0
                    if (!currentlyVisible) {
                        currentlyVisible = true
                        onHeaderBarVisibilityChange(true)
                    }
                } else if (delta > 0) {
                    downAccumulated += delta
                    upAccumulated = 0
                    if (downAccumulated >= 24 && currentlyVisible) {
                        currentlyVisible = false
                        onHeaderBarVisibilityChange(false)
                    }
                } else if (delta < 0) {
                    upAccumulated += (-delta)
                    downAccumulated = 0
                    if (upAccumulated >= 36 && !currentlyVisible) {
                        currentlyVisible = true
                        onHeaderBarVisibilityChange(true)
                    }
                }
            }
    }

    val scaledCodeFontSp = zoomMetrics.scaleMetric(BASE_CODE_FONT_SP, zoomScale).sp
    val scaledLineHeightSp = zoomMetrics.scaleMetric(BASE_LINE_HEIGHT_UNIT, zoomScale).sp
    val scaledLineRowHeightDp = zoomMetrics.scaleMetric(BASE_LINE_HEIGHT_UNIT, zoomScale).dp
    val scaledGutterFontSp = zoomMetrics.scaleMetric(BASE_GUTTER_FONT_SP, zoomScale).sp
    val scaledGutterTagSp = zoomMetrics.scaleMetric(BASE_GUTTER_TAG_SP, zoomScale).sp
    val scaledGutterWidthDp = zoomMetrics.scaleMetric(BASE_GUTTER_WIDTH_DP, zoomScale).dp

    var textFieldValue by remember(activeTabId) {
        val safeCursor = cursorIndex.coerceIn(0, codeContent.length)
        mutableStateOf(
            TextFieldValue(
                text = codeContent,
                selection = TextRange(safeCursor)
            )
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
        if (textFieldValue.text != codeContent || textFieldValue.selection.start != safeCursor) {
            textFieldValue = TextFieldValue(
                text = codeContent,
                selection = TextRange(safeCursor)
            )
        }
    }

    val density = LocalDensity.current
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val (currentLine, currentColumn) = remember(textFieldValue.text, textFieldValue.selection.start) {
        computeLineAndColumn(textFieldValue.text, textFieldValue.selection.start)
    }

    LaunchedEffect(currentLine, textFieldValue.selection.start, viewportHeightPx) {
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
            color = TextHighContrast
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

            // 2. Main Synchronized Gutter + Syntax Highlighted Editor Surface with Two-Finger Pinch Zoom
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { viewportHeightPx = it.height }
                    .twoFingerPinchZoom(
                        key = activeTabId,
                        onZoomFactor = onPinchZoom
                    )
                    .testTag("java_editor_zoom_container")
            ) {
                val totalLines = remember(textFieldValue.text) {
                    countLinesInText(textFieldValue.text)
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(verticalScrollState)
                ) {
                    // Viewport-Virtualized Single-Canvas Gutter (O(visible lines) rendering, 1 LayoutNode)
                    VirtualizedEditorGutter(
                        totalLines = totalLines,
                        currentLine = currentLine,
                        lineSymbolMap = lineSymbolMap,
                        verticalScrollState = verticalScrollState,
                        viewportHeightPx = viewportHeightPx,
                        gutterWidthDp = scaledGutterWidthDp,
                        lineRowHeightDp = scaledLineRowHeightDp,
                        gutterFontSp = scaledGutterFontSp,
                        gutterTagSp = scaledGutterTagSp
                    )

                    VerticalDivider(thickness = 1.dp, color = DarkGrayBorder)

                    // Editable Java Code Canvas with Live Syntax Highlighting & Dynamic Zoom Scale
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .horizontalScroll(horizontalScrollState)
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        BasicTextField(
                            value = textFieldValue,
                            onValueChange = { updated ->
                                val newText = updated.text
                                val oldText = textFieldValue.text
                                val oldSel = textFieldValue.selection
                                val newCursorPos = updated.selection.start.coerceIn(0, newText.length)

                                if (newText.length > oldText.length && newCursorPos > 0) {
                                    val typedChar = newText[newCursorPos - 1]
                                    if (editorCtrlActive) {
                                        editorCtrlActive = false
                                        onInsertSnippetOrSymbol("Ctrl+$typedChar")
                                        return@BasicTextField
                                    } else if (editorAltActive) {
                                        editorAltActive = false
                                        onInsertSnippetOrSymbol("Alt+$typedChar")
                                        return@BasicTextField
                                    }

                                    if (typedChar == '\n' || typedChar == '}') {
                                        val adjusted = liveFormatter.applySmartTypingAdjustments(
                                            oldText,
                                            oldSel.start,
                                            oldSel.end,
                                            newText,
                                            newCursorPos,
                                            activeFilePath
                                        )
                                        if (adjusted.transformed) {
                                            val transformedValue = TextFieldValue(
                                                text = adjusted.text,
                                                selection = TextRange(adjusted.cursorIndex.coerceIn(0, adjusted.text.length))
                                            )
                                            textFieldValue = transformedValue
                                            onCodeAndCursorChange(transformedValue.text, transformedValue.selection.start)
                                            return@BasicTextField
                                        }
                                    }
                                }

                                textFieldValue = updated
                                onCodeAndCursorChange(newText, newCursorPos)
                            },
                            textStyle = editorTextStyle,
                            onTextLayout = { layoutResult ->
                                textLayoutResult = layoutResult
                            },
                            cursorBrush = SolidColor(FlatPurple),
                            visualTransformation = syntaxTransformation,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("java_code_editor_input")
                        )
                    }
                }

                // 3. Floating Smart Code Completion Suggestions Overlay (Positioned Above or Below Active Line)
                if (completionCandidates.isNotEmpty()) {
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

                    val safeCursor = textFieldValue.selection.start.coerceIn(0, textFieldValue.text.length)
                    val cursorRect = try {
                        textLayoutResult?.getCursorRect(safeCursor)
                    } catch (_: Throwable) {
                        null
                    }

                    val lineTopInContentDp = if (cursorRect != null && cursorRect.height > 0f) {
                        topPaddingDp + with(density) { cursorRect.top.toDp() }
                    } else {
                        topPaddingDp + scaledLineRowHeightDp * (currentLine - 1)
                    }
                    val lineBottomInContentDp = if (cursorRect != null && cursorRect.height > 0f) {
                        topPaddingDp + with(density) { cursorRect.bottom.toDp() }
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
                                text = textFieldValue.text,
                                currentOffset = textFieldValue.selection.start,
                                direction = key,
                                ctrl = editorCtrlActive
                            )
                            editorCtrlActive = false
                            editorAltActive = false
                            textFieldValue = textFieldValue.copy(selection = TextRange(newCursor))
                            onCodeAndCursorChange(textFieldValue.text, newCursor)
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

/**
 * Single-node viewport-culled gutter renderer.
 * Draws only the lines currently visible in the scroll viewport using native Canvas Paint,
 * eliminating thousands of Compose Row/Text LayoutNodes when opening large files.
 */
@Composable
private fun VirtualizedEditorGutter(
    totalLines: Int,
    currentLine: Int,
    lineSymbolMap: Map<Int, CodeSymbol.Kind>,
    verticalScrollState: ScrollState,
    viewportHeightPx: Int,
    gutterWidthDp: Dp,
    lineRowHeightDp: Dp,
    gutterFontSp: TextUnit,
    gutterTagSp: TextUnit
) {
    val verticalPaddingDp = 12.dp
    val totalHeightDp = verticalPaddingDp * 2 + lineRowHeightDp * totalLines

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
            .height(totalHeightDp)
            .background(DarkGrayGutter)
    ) {
        val topPadPx = verticalPaddingDp.toPx()
        val rowHeightPx = lineRowHeightDp.toPx().coerceAtLeast(1f)
        val horizPadPx = 6.dp.toPx()

        val scrollY = verticalScrollState.value.toFloat()
        val effectiveViewportPx = if (viewportHeightPx > 0) viewportHeightPx.toFloat() else 2400f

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
            val rowTopY = topPadPx + (lineNum - 1) * rowHeightPx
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
