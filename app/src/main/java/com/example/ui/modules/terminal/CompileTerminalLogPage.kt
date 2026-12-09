package com.example.ui.modules.terminal

import com.example.ui.theme.DevBinDimensions
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.core.buildchain.TerminalLogEntry
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGrayDeepCanvas
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.FlatAmberWarning
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatRedError
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextMediumContrast
import com.termux.terminal.TerminalSession
import kotlinx.coroutines.launch

private val MacBookCloseRed = Color(0xFFFF5F56)
private val MacBookCloseBorder = Color(0xFFE0443E)
private val MacBookCloseGlyph = Color(0xFF3B0503)

/**
 * Isolated Build Logs / Reports Page module inside the bottom sheet.
 */
@Composable
fun CompileTerminalLogPage(
    projectName: String,
    terminalLogs: List<TerminalLogEntry>,
    terminalTranscript: String,
    builtApkRelativePath: String,
    isOpenJdk25Installed: Boolean = false,
    isOpenJdk25Installing: Boolean = false,
    isGradleInstalled: Boolean = false,
    isGradleInstalling: Boolean = false,
    isAndroidSdkInstalled: Boolean = false,
    isAndroidSdkInstalling: Boolean = false,
    isAapt2Installed: Boolean = false,
    isAapt2Installing: Boolean = false,
    isSmokeTestRunning: Boolean = false,
    onOpenApkFolder: () -> Unit,
    onRunCommand: (String) -> Unit,
    onInstallOpenJdk25: () -> Unit = { onRunCommand("devbin-openjdk25 --install") },
    onValidateOpenJdk25: () -> Unit = { onRunCommand("devbin-openjdk25 --validate-all") },
    onInstallGradle: () -> Unit = { onRunCommand("devbin-gradle --install") },
    onValidateGradle: () -> Unit = { onRunCommand("devbin-gradle --validate-all") },
    onInstallAndroidSdk: () -> Unit = { onRunCommand("devbin-android-sdk --install") },
    onRunSmokeTest: () -> Unit = { onRunCommand("devbin-smoke-test") },
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    var copiedFeedback by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val currentTerminalLogs by rememberUpdatedState(terminalLogs)
    val allToolsReady = isOpenJdk25Installed && isGradleInstalled && isAndroidSdkInstalled && isAapt2Installed

    val autoScrollDisengageThresholdPx = remember(density) { with(density) { 24.dp.toPx() } }
    val scrollButtonShowThresholdPx = remember(density) { with(density) { 56.dp.toPx() } }
    val bottomSnapTolerancePx = remember(density) { with(density) { 12.dp.toPx() } }

    var shouldAutoScroll by remember { mutableStateOf(true) }
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    val distanceFromBottomPx by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val visibleItems = layoutInfo.visibleItemsInfo
            if (totalItems == 0 || visibleItems.isEmpty() || !listState.canScrollForward) {
                0f
            } else {
                val lastVisible = visibleItems.last()
                val viewportEnd = layoutInfo.viewportEndOffset
                val hiddenBottomPx = (lastVisible.offset + lastVisible.size - viewportEnd).coerceAtLeast(0)
                val remainingItemsBelow = (totalItems - 1 - lastVisible.index).coerceAtLeast(0)
                val nonAnchorVisible = visibleItems.filter { it.index < totalItems - 1 }
                val avgItemSize = if (nonAnchorVisible.isNotEmpty()) {
                    nonAnchorVisible.map { it.size }.average().toFloat().coerceAtLeast(24f)
                } else {
                    28f
                }
                val logItemsBelow = if (lastVisible.index < totalItems - 1) {
                    (remainingItemsBelow - 1).coerceAtLeast(0)
                } else {
                    0
                }
                hiddenBottomPx + (logItemsBelow * (avgItemSize + 8f))
            }
        }
    }

    // Track user scrolling vs bottom anchor position with threshold tolerance
    LaunchedEffect(listState) {
        snapshotFlow {
            Triple(listState.isScrollInProgress, listState.canScrollForward, distanceFromBottomPx)
        }.collect { (inProgress, canScrollForward, distPx) ->
            if (!canScrollForward || distPx <= bottomSnapTolerancePx) {
                shouldAutoScroll = true
            } else if (distPx > autoScrollDisengageThresholdPx && !isProgrammaticScroll) {
                shouldAutoScroll = false
            } else if (!inProgress && distPx <= autoScrollDisengageThresholdPx) {
                shouldAutoScroll = true
            }
        }
    }

    val hasLogs = terminalLogs.isNotEmpty()
    val showBuildLogsScrollToBottomButton by remember(listState, hasLogs, scrollButtonShowThresholdPx) {
        derivedStateOf {
            hasLogs &&
                listState.canScrollForward &&
                distanceFromBottomPx > scrollButtonShowThresholdPx
        }
    }

    val baseLogTextStyle = MaterialTheme.typography.labelSmall
    val commandLogStyle = remember(baseLogTextStyle) {
        baseLogTextStyle.copy(
            fontFamily = JetBrainsMonoFamily,
            color = FlatPurple,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
    val stdoutLogStyle = remember(baseLogTextStyle) {
        baseLogTextStyle.copy(
            fontFamily = JetBrainsMonoFamily,
            color = TextHighContrast,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Normal
        )
    }
    val stderrLogStyle = remember(baseLogTextStyle) {
        baseLogTextStyle.copy(
            fontFamily = JetBrainsMonoFamily,
            color = FlatRedError,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Normal
        )
    }
    val successLogStyle = remember(baseLogTextStyle) {
        baseLogTextStyle.copy(
            fontFamily = JetBrainsMonoFamily,
            color = FlatGreen,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
    }

    LaunchedEffect(terminalLogs.size, terminalLogs.lastOrNull()?.text) {
        if (terminalLogs.isNotEmpty() && shouldAutoScroll && !listState.isScrollInProgress) {
            isProgrammaticScroll = true
            try {
                listState.scrollToItem(terminalLogs.size)
            } finally {
                isProgrammaticScroll = false
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGrayDeepCanvas)
            .testTag("compile_terminal_log_page")
    ) {
        // Build Logs Header with Status Icon, Copy Icon Button, and MacBook Close Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkGraySurface)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    tint = FlatPurple,
                    modifier = Modifier.size(DevBinDimensions.Icon)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Build Logs",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextHighContrast,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = if (allToolsReady) Icons.Outlined.Check else Icons.Outlined.Warning,
                        contentDescription = if (allToolsReady) "All tools ready" else "Tooling warning",
                        tint = if (allToolsReady) FlatGreen else FlatAmberWarning,
                        modifier = Modifier
                            .size(16.dp)
                            .testTag("terminal_tooling_status_icon")
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // Backgroundless White Copy Icon Button
                IconButton(
                    onClick = {
                        if (terminalTranscript.isNotEmpty()) {
                            clipboardManager.setText(AnnotatedString(terminalTranscript))
                            copiedFeedback = true
                        }
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("copy_terminal_log_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy Build Log",
                        tint = Color.White,
                        modifier = Modifier.size(DevBinDimensions.IconSmall)
                    )
                }

                // Compact circular MacBook red close button
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("close_terminal_sheet_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(DevBinDimensions.Icon)
                            .clip(CircleShape)
                            .background(MacBookCloseRed)
                            .border(1.dp, MacBookCloseBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close",
                            tint = MacBookCloseGlyph,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

        val terminalScrollConnection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source == NestedScrollSource.UserInput && available.y > 0.5f) {
                        shouldAutoScroll = false
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    // Consume leftover vertical scroll so ModalBottomSheet does not intercept finger scrolling
                    return Offset(0f, available.y)
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    return Velocity(0f, available.y)
                }
            }
        }

        // Build Logs Content Body
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .nestedScroll(terminalScrollConnection)
        ) {
            if (terminalLogs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Build Logs",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                color = FlatPurple,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "No build logs yet.\nTap the Play button in the top bar to build the project.",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                                color = TextMediumContrast,
                                textAlign = TextAlign.Center
                            )
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    itemsIndexed(
                        items = terminalLogs,
                        key = { index, _ -> index },
                        contentType = { _, entry -> entry.kind }
                    ) { _, entry ->
                        val itemStyle = when (entry.kind) {
                            TerminalLogEntry.LineKind.COMMAND -> commandLogStyle
                            TerminalLogEntry.LineKind.STDOUT -> stdoutLogStyle
                            TerminalLogEntry.LineKind.STDERR -> stderrLogStyle
                            TerminalLogEntry.LineKind.SUCCESS -> successLogStyle
                        }
                        Text(
                            text = entry.text,
                            style = itemStyle
                        )
                    }
                    item(key = "terminal_logs_bottom_anchor", contentType = "anchor") {
                        Spacer(modifier = Modifier.height(1.dp))
                    }
                }
            }

            TerminalScrollToBottomButton(
                visible = showBuildLogsScrollToBottomButton,
                onClick = {
                    shouldAutoScroll = true
                    coroutineScope.launch {
                        isProgrammaticScroll = true
                        try {
                            val targetIndex = currentTerminalLogs.size
                            if (targetIndex > 0) {
                                listState.animateScrollToItem(targetIndex)
                                listState.scrollToItem(currentTerminalLogs.size)
                            }
                        } finally {
                            isProgrammaticScroll = false
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 10.dp)
                    .zIndex(10f)
            )
        }
    }
}

internal fun sendKeyToZshSession(session: TerminalSession?, key: String, ctrl: Boolean, alt: Boolean) {
    if (session == null) return
    val sequence = when (key) {
        "↑" -> "\u001b[A"
        "↓" -> "\u001b[B"
        "→" -> "\u001b[C"
        "←" -> "\u001b[D"
        "Tab" -> "\t"
        "Esc" -> "\u001b"
        else -> key
    }

    val finalSeq = if (ctrl && sequence.length == 1) {
        val ch = sequence[0].uppercaseChar()
        if (ch in 'A'..'Z') {
            (ch - 'A' + 1).toString()
        } else {
            sequence
        }
    } else if (alt) {
        "\u001b$sequence"
    } else {
        sequence
    }

    session.write(finalSeq)
}
