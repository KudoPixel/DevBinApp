package com.example.ui.modules.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.core.buildchain.TerminalLogEntry
import com.example.core.zsh.ZshManager
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGrayDeepCanvas
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.FlatAmberWarning
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatGreenSurface
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatRedError
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextMediumContrast
import com.termux.terminal.TerminalSession
import kotlinx.coroutines.launch

/**
 * Isolated Compile Terminal Log Page module with Zsh Termux Integration,
 * robust auto-scroll, control keys navigation bar, and clean tooling status indicators.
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

    var terminalViewMode by remember { mutableStateOf(ZshManager.currentTerminalViewMode) } // 0 = Build Logs, 1 = Zsh Shell

    val showBuildLogsScrollToBottomButton =
        terminalViewMode == 0 &&
            terminalLogs.isNotEmpty() &&
            listState.canScrollForward &&
            distanceFromBottomPx > scrollButtonShowThresholdPx

    LaunchedEffect(terminalLogs.size, terminalLogs.lastOrNull()?.text) {
        if (ZshManager.currentTerminalViewMode == 0 && terminalViewMode != 0) {
            terminalViewMode = 0
        }
        if (terminalLogs.isNotEmpty() && shouldAutoScroll && !listState.isScrollInProgress) {
            isProgrammaticScroll = true
            try {
                listState.scrollToItem(terminalLogs.size)
            } finally {
                isProgrammaticScroll = false
            }
        }
    }
    var ctrlActive by remember { mutableStateOf(false) }
    var altActive by remember { mutableStateOf(false) }
    var activeZshSession by remember { mutableStateOf<TerminalSession?>(null) }

    val handleControlKey: (String) -> Unit = { key ->
        if (terminalViewMode == 1) {
            sendKeyToZshSession(activeZshSession, key, ctrlActive, altActive)
        } else {
            val actionText = when (key) {
                "Tab" -> "    "
                "Esc" -> ""
                else -> key
            }
            if (actionText.isNotEmpty()) {
                val combined = if (ctrlActive) "Ctrl+$actionText" else if (altActive) "Alt+$actionText" else actionText
                onRunCommand(combined)
            }
        }
        ctrlActive = false
        altActive = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGrayDeepCanvas)
            .testTag("compile_terminal_log_page")
    ) {
        // Terminal Header with Status Icon and Copy Icon Button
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
                    imageVector = Icons.Outlined.Terminal,
                    contentDescription = null,
                    tint = FlatPurple,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Terminal",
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

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Backgroundless White Copy Icon Button
                IconButton(
                    onClick = {
                        if (terminalTranscript.isNotEmpty()) {
                            clipboardManager.setText(AnnotatedString(terminalTranscript))
                            copiedFeedback = true
                        }
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("copy_terminal_log_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy Terminal Log",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp).testTag("close_terminal_sheet_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close",
                        tint = TextMediumContrast,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

        // Mode Switcher Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkGraySurface)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (terminalViewMode == 0) FlatPurple.copy(alpha = 0.25f) else DarkGrayDeepCanvas)
                    .border(1.dp, if (terminalViewMode == 0) FlatPurple else DarkGrayBorder, RoundedCornerShape(6.dp))
                    .clickable {
                        terminalViewMode = 0
                        ZshManager.currentTerminalViewMode = 0
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "Build Logs",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (terminalViewMode == 0) TextHighContrast else TextMediumContrast,
                        fontWeight = FontWeight.Bold
                    )
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (terminalViewMode == 1) FlatGreen.copy(alpha = 0.25f) else DarkGrayDeepCanvas)
                    .border(1.dp, if (terminalViewMode == 1) FlatGreen else DarkGrayBorder, RoundedCornerShape(6.dp))
                    .clickable {
                        terminalViewMode = 1
                        ZshManager.currentTerminalViewMode = 1
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "Zsh Shell",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (terminalViewMode == 1) TextHighContrast else TextMediumContrast,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

        val terminalScrollConnection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (terminalViewMode == 0 && source == NestedScrollSource.UserInput && available.y > 0.5f) {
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

        // Terminal Content Body
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .nestedScroll(terminalScrollConnection)
        ) {
            if (terminalViewMode == 1) {
                ZshTerminalPageView(
                    ctrlActive = ctrlActive,
                    altActive = altActive,
                    onResetModifiers = {
                        ctrlActive = false
                        altActive = false
                    },
                    onSessionReady = { session ->
                        activeZshSession = session
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                if (terminalLogs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "OpenJDK 25 Native Terminal & Log",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    color = FlatPurple,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Execute shell commands, run OpenJDK 25 runtime ('java -version'),\nor tap 'Validate OpenJDK 25' below for automated test suite.",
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
                        items(terminalLogs) { entry ->
                            val textColor = when (entry.kind) {
                                TerminalLogEntry.LineKind.COMMAND -> FlatPurple
                                TerminalLogEntry.LineKind.STDOUT -> TextHighContrast
                                TerminalLogEntry.LineKind.STDERR -> FlatRedError
                                TerminalLogEntry.LineKind.SUCCESS -> FlatGreen
                            }
                            Text(
                                text = entry.text,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    color = textColor,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = if (entry.kind == TerminalLogEntry.LineKind.COMMAND ||
                                        entry.kind == TerminalLogEntry.LineKind.SUCCESS
                                    ) {
                                        FontWeight.SemiBold
                                    } else {
                                        FontWeight.Normal
                                    }
                                )
                            )
                        }
                        item(key = "terminal_logs_bottom_anchor") {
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

        // Quick Action Chips & Control Keys Bar (without separate text input field)
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkGraySurface)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            // Quick suggestion chips including OpenJDK 25 actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Dedicated OpenJDK 25 Suite Validation Chip
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(FlatPurple.copy(alpha = 0.2f))
                        .border(1.dp, FlatPurple, RoundedCornerShape(6.dp))
                        .clickable {
                            terminalViewMode = 0
                            ZshManager.currentTerminalViewMode = 0
                            onValidateOpenJdk25()
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Science,
                        contentDescription = null,
                        tint = FlatPurple,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Validate OpenJDK 25",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = TextHighContrast,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    )
                }

                // Dedicated Gradle 9.8.2 Suite Validation Chip
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(FlatBlue.copy(alpha = 0.2f))
                        .border(1.dp, FlatBlue, RoundedCornerShape(6.dp))
                        .clickable {
                            terminalViewMode = 0
                            ZshManager.currentTerminalViewMode = 0
                            onValidateGradle()
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Science,
                        contentDescription = null,
                        tint = FlatBlue,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Validate Gradle 9.8.2",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = TextHighContrast,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    )
                }

                if (!isOpenJdk25Installed) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(FlatGreenSurface)
                            .border(1.dp, FlatGreen, RoundedCornerShape(6.dp))
                            .clickable { onInstallOpenJdk25() }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = FlatGreen,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Install OpenJDK 25",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                color = FlatGreen,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        )
                    }
                }

                if (!isGradleInstalled) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(FlatBlue.copy(alpha = 0.15f))
                            .border(1.dp, FlatBlue, RoundedCornerShape(6.dp))
                            .clickable { onInstallGradle() }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = FlatBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Install Gradle 9.8.2",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                color = FlatBlue,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        )
                    }
                }

                if (!isAndroidSdkInstalled || !isAapt2Installed) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(FlatGreenSurface)
                            .border(1.dp, FlatGreen, RoundedCornerShape(6.dp))
                            .clickable { onInstallAndroidSdk() }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = FlatGreen,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Install Android SDK & AAPT2",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                color = FlatGreen,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(FlatPurple.copy(alpha = 0.2f))
                        .border(1.dp, FlatPurple, RoundedCornerShape(6.dp))
                        .clickable { onRunSmokeTest() }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Science,
                        contentDescription = null,
                        tint = FlatPurple,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Run APK Smoke Test",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = TextHighContrast,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    )
                }

                val chips = listOf(
                    "gradle --version",
                    "gradle help",
                    "gradle tasks",
                    "java -version",
                    "javac -version",
                    "pwd",
                    "ls -la"
                )
                for (chip in chips) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(DarkGrayDeepCanvas)
                            .border(1.dp, DarkGrayBorder, RoundedCornerShape(6.dp))
                            .clickable {
                                if (terminalViewMode == 1 && activeZshSession != null) {
                                    activeZshSession?.write("$chip\n")
                                } else {
                                    onRunCommand(chip)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = chip,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                color = if (chip.startsWith("gradle")) FlatBlue else FlatGreen,
                                fontSize = 11.sp
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            ControlKeysBar(
                ctrlActive = ctrlActive,
                altActive = altActive,
                onToggleCtrl = { ctrlActive = !ctrlActive },
                onToggleAlt = { altActive = !altActive },
                onKeyClick = handleControlKey
            )
        }

        if (builtApkRelativePath.isNotEmpty()) {
            HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkGraySurface)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "APK Ready",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = FlatGreen,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = builtApkRelativePath,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = TextMediumContrast,
                            fontSize = 10.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(FlatGreenSurface)
                        .border(1.dp, FlatGreen.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenApkFolder)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("open_apk_folder_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = "Open APK Folder",
                        tint = FlatGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Open APK Folder",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = TextHighContrast,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            }
        }
    }
}

private fun sendKeyToZshSession(session: TerminalSession?, key: String, ctrl: Boolean, alt: Boolean) {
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
