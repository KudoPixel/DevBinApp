package com.example.ui.modules.filemanager

import com.example.ui.theme.DevBinDimensions
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SubdirectoryArrowLeft
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.R
import com.example.core.buildchain.TerminalLogEntry
import com.example.core.dependencies.DependencyArtifactItem
import com.example.core.dependencies.MavenRepositorySource
import com.example.core.installer.InstalledApkInfo
import com.example.core.storage.PrivateProjectStorageModule
import com.example.core.vfs.VfsNode
import com.example.core.vfs.VfsNodeType
import com.example.ui.modules.dependencies.DependencyManagerPage
import com.example.ui.modules.terminal.CompileTerminalLogPage
import com.example.ui.theme.DarkGrayBackground
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGrayDeepCanvas
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatBlueSurface
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatGreenSurface
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatPurpleSurface
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextLowContrast
import com.example.ui.theme.TextMediumContrast
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Isolated Bottom-Up Sheet with Swipe Left/Right between:
 * - Page 0: Folder-by-Folder File & Project Manager (non-tree drill-down navigation + APK Install action)
 * - Page 1: Compile Terminal Log with backgroundless white Copy icon button and Open APK Folder action
 * - Page 2: Gradle Dependency Manager (repository selector + check/uncheck libraries into app/build.gradle)
 *
 * Height & Magnetic Ceiling Behavior:
 * - Opens by default at 50% of available workspace height.
 * - Dragging the top section upward expands the sheet up to 100% of the app layer height.
 * - Near 100% height (>= 90%), a fast magnetic snap (~110ms) pulls the sheet to the ceiling while
 *   simultaneously animating the top corner radius from 16.dp down to 0.dp (sharp corners at ceiling).
 * - Dragging downward when attached at the ceiling breaks the magnetic hold after a pull threshold,
 *   animating the top corners back to 16.dp and keeping the sheet at whatever height the user sets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomFileManagerSheet(
    initialPage: Int,
    hasActiveProject: Boolean,
    projectName: String,
    packageName: String,
    currentDirectoryPath: String,
    directoryNodes: List<VfsNode>,
    activeFilePath: String,
    searchQuery: String,
    terminalLogs: List<TerminalLogEntry>,
    terminalTranscript: String,
    builtApkRelativePath: String,
    selectedApkForInstall: InstalledApkInfo?,
    selectedRepository: MavenRepositorySource,
    availableDependencies: List<DependencyArtifactItem>,
    enabledDependencyKeys: Set<String>,
    dependencySearchQuery: String,
    isQueryingRemoteDependencies: Boolean,
    onPageChanged: (Int) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onEnterDirectory: (String) -> Unit,
    onNavigateUpDirectory: () -> Unit,
    onSelectFile: (String) -> Unit,
    onInstallApk: (String) -> Unit,
    onLaunchSystemInstaller: (String) -> Unit,
    onDismissApkDialog: () -> Unit,
    onOpenApkFolder: () -> Unit,
    onSelectRepository: (MavenRepositorySource) -> Unit,
    onDependencySearchQueryChange: (String) -> Unit,
    onToggleDependency: (DependencyArtifactItem, Boolean) -> Unit,
    onOpenBuildGradleFile: () -> Unit,
    onCreateProject: (String, String, String) -> Unit,
    onCloseProject: () -> Unit = {},
    onCreateJavaFile: (String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onRunCommand: (String) -> Unit,
    isOpenJdk25Installed: Boolean = false,
    isOpenJdk25Installing: Boolean = false,
    onInstallOpenJdk25: () -> Unit = {},
    onValidateOpenJdk25: () -> Unit = {},
    isGradleInstalled: Boolean = false,
    isGradleInstalling: Boolean = false,
    onInstallGradle: () -> Unit = {},
    onValidateGradle: () -> Unit = {},
    isAndroidSdkInstalled: Boolean = false,
    isAndroidSdkInstalling: Boolean = false,
    isAapt2Installed: Boolean = false,
    isAapt2Installing: Boolean = false,
    isSmokeTestRunning: Boolean = false,
    onInstallAndroidSdk: () -> Unit = {},
    onRunSmokeTest: () -> Unit = {},
    isOpenProjectBrowserActive: Boolean = false,
    workspaceItems: List<PrivateProjectStorageModule.WorkspaceItem> = emptyList(),
    selectedWorkspaceId: String = "",
    selectedWorkspaceName: String = "",
    workspaceRelativePath: String = "",
    workspaceDirectoryNodes: List<VfsNode> = emptyList(),
    onOpenProjectBrowser: () -> Unit = {},
    onCloseProjectBrowser: () -> Unit = {},
    onSelectWorkspace: (String) -> Unit = {},
    onEnterWorkspaceDirectory: (String) -> Unit = {},
    onNavigateUpWorkspaceDirectory: () -> Unit = {},
    onAddSafWorkspace: (Uri) -> Unit = {},
    onConfirmOpenWorkspaceDirectory: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    docked: Boolean = false
) {
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, 2),
        pageCount = { 3 }
    )
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnPageChanged by rememberUpdatedState(onPageChanged)

    LaunchedEffect(initialPage) {
        val target = initialPage.coerceIn(0, 2)
        if (pagerState.settledPage != target && pagerState.targetPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settledPage ->
                currentOnPageChanged(settledPage)
            }
    }

    BackHandler {
        if (pagerState.currentPage == 0 && isOpenProjectBrowserActive) {
            if (selectedWorkspaceId.isNotEmpty()) {
                onNavigateUpWorkspaceDirectory()
            } else {
                onCloseProjectBrowser()
            }
        } else if (pagerState.currentPage == 0 && currentDirectoryPath.isNotEmpty() && searchQuery.isEmpty()) {
            onNavigateUpDirectory()
        } else {
            onDismiss()
        }
    }

    // Available height of the app workspace layer in pixels
    var availableHeightPx by remember { mutableFloatStateOf(0f) }
    // User-selected height fraction (defaults to 80% of available height)
    var userHeightFraction by remember { mutableFloatStateOf(when (initialPage) { 1 -> 0.42f; 2 -> 0.72f; else -> 0.62f }) }
    // Whether the sheet is currently magnetically snapped to the 100% ceiling
    var isSnappedToTop by remember { mutableStateOf(false) }
    // Downward pull accumulator while magnetically attached to ceiling
    var magneticPullDownPx by remember { mutableFloatStateOf(0f) }

    // Magnetic progress animation: 0f = normal free height (16.dp rounded corners),
    // 1f = magnetically snapped to ceiling (100% height, 0.dp sharp corners)
    val magneticProgress = remember { Animatable(0f) }

    val snapAttachThreshold = 0.90f
    val magneticDetachDistancePx = with(density) { 28.dp.toPx() }
    val dismissThresholdFraction = 0.16f
    val minStayFraction = 0.22f

    LaunchedEffect(isSnappedToTop) {
        if (isSnappedToTop) {
            magneticProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing)
            )
        } else {
            magneticProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
            )
        }
    }

    val effectiveHeightFraction = (userHeightFraction + (1f - userHeightFraction) * magneticProgress.value)
        .coerceIn(0.10f, 1.0f)
    val topCornerRadius = (16f * (1f - magneticProgress.value)).coerceIn(0f, 16f).dp
    val sheetShape = if (docked) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = topCornerRadius, topEnd = topCornerRadius)

    var showCreateFileDialog by remember { mutableStateOf(false) }
    var showCreateProjectDialog by remember { mutableStateOf(false) }

    var newFileName by remember { mutableStateOf("") }
    var newProjectNameInput by remember {
        mutableStateOf(projectName.ifEmpty { "HelloWorldApp" })
    }
    var newPackageNameInput by remember {
        mutableStateOf(packageName.ifEmpty { "com.devbin.helloworld" })
    }
    var selectedCreateWorkspaceId by remember {
        mutableStateOf(PrivateProjectStorageModule.DEFAULT_WORKSPACE_ID)
    }

    LaunchedEffect(workspaceItems, showCreateProjectDialog) {
        if (workspaceItems.isNotEmpty() && workspaceItems.none { it.id == selectedCreateWorkspaceId }) {
            selectedCreateWorkspaceId = workspaceItems.first().id
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
            .onSizeChanged { size ->
                if (size.height > 0) {
                    availableHeightPx = size.height.toFloat()
                }
            }
    ) {
        // A docked panel does not obscure or intercept the editor.
        if (!docked) Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkGrayBackground.copy(alpha = 0.40f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        // Bottom Sheet Surface
        Surface(
            color = DarkGraySurface,
            contentColor = TextHighContrast,
            shape = sheetShape,
            shadowElevation = if (docked) 0.dp else 8.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(if (docked) 1f else effectiveHeightFraction)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("bottom_file_manager_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 8.dp)
            ) {
                // Top Draggable Header Region (Drag Handle + Page Indicator Strip)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(availableHeightPx, docked) {
                            if (docked) return@pointerInput
                            detectVerticalDragGestures(
                                onDragStart = {
                                    magneticPullDownPx = 0f
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    val totalH = availableHeightPx.coerceAtLeast(1f)
                                    if (isSnappedToTop) {
                                        if (dragAmount > 0f) {
                                            magneticPullDownPx += dragAmount
                                            if (magneticPullDownPx >= magneticDetachDistancePx) {
                                                // End magnetic hold: detach from ceiling & restore rounded corners
                                                val detachedFraction = ((totalH - magneticPullDownPx) / totalH)
                                                    .coerceIn(minStayFraction, snapAttachThreshold - 0.02f)
                                                userHeightFraction = detachedFraction
                                                isSnappedToTop = false
                                                magneticPullDownPx = 0f
                                            }
                                        } else {
                                            magneticPullDownPx = (magneticPullDownPx + dragAmount).coerceAtLeast(0f)
                                        }
                                    } else {
                                        val deltaFraction = -dragAmount / totalH
                                        val nextFraction = (userHeightFraction + deltaFraction).coerceIn(0.08f, 1.0f)
                                        if (deltaFraction > 0f && nextFraction >= snapAttachThreshold) {
                                            // Enter magnetic zone near 100% ceiling: snap fast to top & sharpen corners
                                            userHeightFraction = snapAttachThreshold
                                            isSnappedToTop = true
                                            magneticPullDownPx = 0f
                                        } else {
                                            userHeightFraction = nextFraction
                                        }
                                    }
                                },
                                onDragEnd = {
                                    magneticPullDownPx = 0f
                                    if (!isSnappedToTop) {
                                        if (userHeightFraction < dismissThresholdFraction) {
                                            onDismiss()
                                        } else if (userHeightFraction < minStayFraction) {
                                            userHeightFraction = minStayFraction
                                        }
                                    }
                                },
                                onDragCancel = {
                                    magneticPullDownPx = 0f
                                }
                            )
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Drag handle for overlays, explicit close for docked panels.
                    if (docked) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton(onClick = onDismiss, modifier = Modifier.size(DevBinDimensions.Touch)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close panel")
                        }
                    } else Box(
                        modifier = Modifier
                            .padding(top = 10.dp, bottom = 6.dp)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(TextLowContrast.copy(alpha = 0.65f))
                    )

                    // Swipe Page Indicator Strip (Page 0: Files | Page 1: Logs | Page 2: Dependencies)
                    SheetPageIndicatorStrip(
                        pagerState = pagerState,
                        enabledDependencyCount = enabledDependencyKeys.size,
                        onSelectPage = { targetPage ->
                            if (pagerState.targetPage != targetPage) {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(targetPage)
                                }
                            }
                        }
                    )
                }

                val onOpenCreateProjectModalCallback = remember { { showCreateProjectDialog = true } }
                val onOpenCreateFileModalCallback = remember { { showCreateFileDialog = true } }
                val onOpenApkFolderAndScrollCallback = remember(onOpenApkFolder, coroutineScope, pagerState) {
                    {
                        onOpenApkFolder()
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(0)
                        }
                        Unit
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 0,
                    key = { pageIndex -> pageIndex },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("file_manager_horizontal_pager")
                ) { pageIndex ->
                    when (pageIndex) {
                        0 -> {
                            FolderNavigatorPage(
                                hasActiveProject = hasActiveProject,
                                projectName = projectName,
                                packageName = packageName,
                                currentDirectoryPath = currentDirectoryPath,
                                directoryNodes = directoryNodes,
                                activeFilePath = activeFilePath,
                                searchQuery = searchQuery,
                                isOpenProjectBrowserActive = isOpenProjectBrowserActive,
                                workspaceItems = workspaceItems,
                                selectedWorkspaceId = selectedWorkspaceId,
                                selectedWorkspaceName = selectedWorkspaceName,
                                workspaceRelativePath = workspaceRelativePath,
                                workspaceDirectoryNodes = workspaceDirectoryNodes,
                                onSearchQueryChange = onSearchQueryChange,
                                onEnterDirectory = onEnterDirectory,
                                onNavigateUpDirectory = onNavigateUpDirectory,
                                onSelectFile = onSelectFile,
                                onInstallApk = onInstallApk,
                                onOpenCreateProjectModal = onOpenCreateProjectModalCallback,
                                onOpenProjectBrowser = onOpenProjectBrowser,
                                onCloseProjectBrowser = onCloseProjectBrowser,
                                onSelectWorkspace = onSelectWorkspace,
                                onEnterWorkspaceDirectory = onEnterWorkspaceDirectory,
                                onNavigateUpWorkspaceDirectory = onNavigateUpWorkspaceDirectory,
                                onAddSafWorkspace = onAddSafWorkspace,
                                onConfirmOpenWorkspaceDirectory = onConfirmOpenWorkspaceDirectory,
                                onCloseProject = onCloseProject,
                                onOpenCreateFileModal = onOpenCreateFileModalCallback,
                                onDeleteFile = onDeleteFile,
                                onDismiss = onDismiss
                            )
                        }

                        1 -> {
                            CompileTerminalLogPage(
                                projectName = projectName,
                                terminalLogs = terminalLogs,
                                terminalTranscript = terminalTranscript,
                                builtApkRelativePath = builtApkRelativePath,
                                isOpenJdk25Installed = isOpenJdk25Installed,
                                isOpenJdk25Installing = isOpenJdk25Installing,
                                isGradleInstalled = isGradleInstalled,
                                isGradleInstalling = isGradleInstalling,
                                isAndroidSdkInstalled = isAndroidSdkInstalled,
                                isAndroidSdkInstalling = isAndroidSdkInstalling,
                                isAapt2Installed = isAapt2Installed,
                                isAapt2Installing = isAapt2Installing,
                                isSmokeTestRunning = isSmokeTestRunning,
                                onOpenApkFolder = onOpenApkFolderAndScrollCallback,
                                onRunCommand = onRunCommand,
                                onInstallOpenJdk25 = onInstallOpenJdk25,
                                onValidateOpenJdk25 = onValidateOpenJdk25,
                                onInstallGradle = onInstallGradle,
                                onValidateGradle = onValidateGradle,
                                onInstallAndroidSdk = onInstallAndroidSdk,
                                onRunSmokeTest = onRunSmokeTest,
                                onDismiss = onDismiss
                            )
                        }

                        else -> {
                            DependencyManagerPage(
                                hasActiveProject = hasActiveProject,
                                projectName = projectName,
                                selectedRepository = selectedRepository,
                                availableDependencies = availableDependencies,
                                enabledModuleKeys = enabledDependencyKeys,
                                searchQuery = dependencySearchQuery,
                                isQueryingRemote = isQueryingRemoteDependencies,
                                onSelectRepository = onSelectRepository,
                                onSearchQueryChange = onDependencySearchQueryChange,
                                onToggleDependency = onToggleDependency,
                                onOpenBuildGradleFile = onOpenBuildGradleFile,
                                onDismiss = onDismiss
                            )
                        }
                    }
                }
            }
        }
    }

    if (selectedApkForInstall != null) {
        ApkInstallDialog(
            apkInfo = selectedApkForInstall,
            onLaunchSystemInstaller = { onLaunchSystemInstaller(selectedApkForInstall.relativePath) },
            onDismiss = onDismissApkDialog
        )
    }

    if (showCreateProjectDialog) {
        val selectableWorkspaces = remember(workspaceItems) {
            workspaceItems.ifEmpty {
                listOf(
                    PrivateProjectStorageModule.WorkspaceItem(
                        PrivateProjectStorageModule.DEFAULT_WORKSPACE_ID,
                        "Default Workspace",
                        "Private Storage",
                        false,
                        "",
                        null
                    )
                )
            }
        }

        AlertDialog(
            onDismissRequest = { showCreateProjectDialog = false },
            containerColor = DarkGraySurfaceElevated,
            titleContentColor = TextHighContrast,
            textContentColor = TextMediumContrast,
            title = {
                Text(
                    text = "Create Android Java Project",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Generates project structure in the selected workspace (Gradle, ProGuard, Manifest, XML resources, default launcher icons, and MainActivity.java).",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = TextMediumContrast,
                            fontSize = 12.sp
                        )
                    )
                    OutlinedTextField(
                        value = newProjectNameInput,
                        onValueChange = { updatedName ->
                            newProjectNameInput = updatedName
                            val slug = updatedName.trim().lowercase().replace(Regex("[^a-z0-9]"), "")
                            if (slug.isNotEmpty() && newPackageNameInput.startsWith("com.devbin.")) {
                                newPackageNameInput = "com.devbin.$slug"
                            }
                        },
                        label = { Text("Project Name") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FlatPurple,
                            unfocusedBorderColor = DarkGrayBorder,
                            focusedTextColor = TextHighContrast,
                            unfocusedTextColor = TextHighContrast
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("project_name_input")
                    )
                    OutlinedTextField(
                        value = newPackageNameInput,
                        onValueChange = { newPackageNameInput = it },
                        label = { Text("Package Name (e.g. com.devbin.app)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FlatBlue,
                            unfocusedBorderColor = DarkGrayBorder,
                            focusedTextColor = TextHighContrast,
                            unfocusedTextColor = TextHighContrast
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("package_name_input")
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Workspace",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = TextMediumContrast,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 156.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(DarkGraySurface)
                                .border(1.dp, DarkGrayBorder, RoundedCornerShape(8.dp))
                                .verticalScroll(rememberScrollState())
                                .testTag("create_project_workspace_list")
                        ) {
                            selectableWorkspaces.forEachIndexed { index, workspace ->
                                val isSelected = workspace.id == selectedCreateWorkspaceId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(FILE_MANAGER_ITEM_ROW_HEIGHT)
                                        .background(
                                            if (isSelected) FlatGreenSurface.copy(alpha = 0.55f) else DarkGraySurface
                                        )
                                        .clickable { selectedCreateWorkspaceId = workspace.id }
                                        .padding(horizontal = 12.dp)
                                        .testTag("create_project_workspace_option_${workspace.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Folder,
                                            contentDescription = null,
                                            tint = if (isSelected) FlatGreen else FlatBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = workspace.name,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    color = if (isSelected) FlatGreen else TextHighContrast,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                    fontSize = 13.sp
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (workspace.subtitle.isNotEmpty()) {
                                                Text(
                                                    text = workspace.subtitle,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        color = TextLowContrast,
                                                        fontSize = 10.sp
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = FlatGreen,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                if (index < selectableWorkspaces.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = DarkGrayBorder.copy(alpha = 0.6f)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateProject(
                            newProjectNameInput,
                            newPackageNameInput,
                            selectedCreateWorkspaceId
                        )
                        showCreateProjectDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FlatGreen),
                    modifier = Modifier.testTag("confirm_create_project_button")
                ) {
                    Text("Create Project", color = DarkGrayBackground, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCreateProjectDialog = false },
                    modifier = Modifier.testTag("cancel_create_project_button")
                ) {
                    Text(stringResource(R.string.dialog_cancel), color = TextMediumContrast)
                }
            }
        )
    }

    if (showCreateFileDialog) {
        Dialog(
            onDismissRequest = { showCreateFileDialog = false }
        ) {
            Surface(
                color = DarkGraySurfaceElevated,
                contentColor = TextHighContrast,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, DarkGrayBorder),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_file_dialog_surface")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.dialog_create_file_title),
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = TextHighContrast,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = if (currentDirectoryPath.isNotEmpty()) {
                                currentDirectoryPath
                            } else {
                                "/"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = FlatGreen,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedTextField(
                        value = newFileName,
                        onValueChange = { newFileName = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.dialog_file_name_label),
                                style = MaterialTheme.typography.bodySmall.copy(color = TextLowContrast)
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = TextHighContrast,
                            fontFamily = JetBrainsMonoFamily
                        ),
                        singleLine = true,
                        shape = RoundedCornerShape(6.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FlatPurple,
                            unfocusedBorderColor = DarkGrayBorder,
                            focusedContainerColor = DarkGrayBackground,
                            unfocusedContainerColor = DarkGrayBackground,
                            focusedTextColor = TextHighContrast,
                            unfocusedTextColor = TextHighContrast
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_file_name_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { showCreateFileDialog = false },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("cancel_create_file_button")
                        ) {
                            Text(
                                text = stringResource(R.string.dialog_cancel),
                                style = MaterialTheme.typography.labelMedium.copy(color = TextMediumContrast)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = {
                                val cleaned = newFileName.trim()
                                if (cleaned.isNotEmpty()) {
                                    onCreateJavaFile(cleaned)
                                    newFileName = ""
                                    showCreateFileDialog = false
                                }
                            },
                            shape = RoundedCornerShape(6.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = FlatPurple),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("confirm_create_file_button")
                        ) {
                            Text(
                                text = stringResource(R.string.dialog_confirm),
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
    }
}

private val TabPillShape = RoundedCornerShape(12.dp)

@Composable
private fun SheetPageIndicatorStrip(
    pagerState: PagerState,
    enabledDependencyCount: Int,
    onSelectPage: (Int) -> Unit
) {
    val activePage by remember(pagerState) {
        derivedStateOf { pagerState.targetPage }
    }
    val baseLabelSmall = MaterialTheme.typography.labelSmall
    val selectedTabTextStyle = remember(baseLabelSmall) {
        baseLabelSmall.copy(
            color = TextHighContrast,
            fontWeight = FontWeight.Bold
        )
    }
    val unselectedTabTextStyle = remember(baseLabelSmall) {
        baseLabelSmall.copy(
            color = TextMediumContrast,
            fontWeight = FontWeight.Normal
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(TabPillShape)
                    .clickable { onSelectPage(0) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("pager_tab_files"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (activePage == 0) FlatGreen else TextLowContrast)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Files",
                    style = if (activePage == 0) selectedTabTextStyle else unselectedTabTextStyle
                )
            }

            Row(
                modifier = Modifier
                    .clip(TabPillShape)
                    .clickable { onSelectPage(1) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("pager_tab_terminal"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (activePage == 1) FlatPurple else TextLowContrast)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Logs",
                    style = if (activePage == 1) selectedTabTextStyle else unselectedTabTextStyle
                )
            }

            Row(
                modifier = Modifier
                    .clip(TabPillShape)
                    .clickable { onSelectPage(2) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("pager_tab_dependencies"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (activePage == 2) FlatBlue else TextLowContrast)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (enabledDependencyCount > 0) {
                        "Dependencies ($enabledDependencyCount)"
                    } else {
                        "Dependencies"
                    },
                    style = if (activePage == 2) selectedTabTextStyle else unselectedTabTextStyle
                )
            }
        }
    }
}

@Composable
private fun ApkInstallDialog(
    apkInfo: InstalledApkInfo,
    onLaunchSystemInstaller: () -> Unit,
    onDismiss: () -> Unit
) {
    var isInstalledInRuntime by remember { mutableStateOf(false) }
    var isRunningPreview by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkGraySurfaceElevated,
        titleContentColor = TextHighContrast,
        textContentColor = TextMediumContrast,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Android,
                    contentDescription = null,
                    tint = FlatGreen,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isRunningPreview) {
                        "${apkInfo.projectName} (Running)"
                    } else {
                        "Install APK Package"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            if (isRunningPreview) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(DarkGrayDeepCanvas)
                        .border(1.dp, FlatGreen.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(16.dp)
                        .testTag("installed_app_runtime_preview"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = apkInfo.packageName,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = FlatPurple
                        )
                    )
                    HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = apkInfo.previewGreetingText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextHighContrast,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = FlatGreen,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Installed & Launched from ${apkInfo.fileName}",
                            style = MaterialTheme.typography.labelSmall.copy(color = FlatGreen)
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "File: ${apkInfo.fileName}",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = TextHighContrast,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Text(
                        text = "Package: ${apkInfo.packageName}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = FlatBlue
                        )
                    )
                    Text(
                        text = "Folder: ${apkInfo.folderRelativePath}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            color = TextMediumContrast
                        )
                    )
                    Text(
                        text = "Size: ${apkInfo.sizeBytes} bytes • Signed with Debug Key",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = FlatGreen
                        )
                    )

                    if (isInstalledInRuntime) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(FlatGreenSurface)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = FlatGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "App installed! Tap Open App to launch or use System Installer.",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextHighContrast)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isRunningPreview) {
                    Button(
                        onClick = {
                            onLaunchSystemInstaller()
                            isInstalledInRuntime = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = FlatGreen),
                        modifier = Modifier.testTag("confirm_install_apk_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.InstallMobile,
                            contentDescription = null,
                            tint = DarkGrayBackground,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Install APK",
                            color = DarkGrayBackground,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = {
                            isInstalledInRuntime = true
                            isRunningPreview = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = FlatPurple),
                        modifier = Modifier.testTag("open_installed_apk_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = TextHighContrast,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Open App",
                            color = TextHighContrast,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_apk_install_dialog_button")
            ) {
                Text(stringResource(R.string.dialog_cancel), color = TextMediumContrast)
            }
        }
    )
}

private val FILE_MANAGER_ITEM_ROW_HEIGHT = DevBinDimensions.Row
private val MacBookCloseRed = Color(0xFFFF5F56)
private val MacBookCloseBorder = Color(0xFFE0443E)
private val MacBookCloseGlyph = Color(0xFF3B0503)

@Composable
private fun FolderNavigatorPage(
    hasActiveProject: Boolean,
    projectName: String,
    packageName: String,
    currentDirectoryPath: String,
    directoryNodes: List<VfsNode>,
    activeFilePath: String,
    searchQuery: String,
    isOpenProjectBrowserActive: Boolean,
    workspaceItems: List<PrivateProjectStorageModule.WorkspaceItem>,
    selectedWorkspaceId: String,
    selectedWorkspaceName: String,
    workspaceRelativePath: String,
    workspaceDirectoryNodes: List<VfsNode>,
    onSearchQueryChange: (String) -> Unit,
    onEnterDirectory: (String) -> Unit,
    onNavigateUpDirectory: () -> Unit,
    onSelectFile: (String) -> Unit,
    onInstallApk: (String) -> Unit,
    onOpenCreateProjectModal: () -> Unit,
    onOpenProjectBrowser: () -> Unit,
    onCloseProjectBrowser: () -> Unit,
    onSelectWorkspace: (String) -> Unit,
    onEnterWorkspaceDirectory: (String) -> Unit,
    onNavigateUpWorkspaceDirectory: () -> Unit,
    onAddSafWorkspace: (Uri) -> Unit,
    onConfirmOpenWorkspaceDirectory: () -> Unit,
    onCloseProject: () -> Unit,
    onOpenCreateFileModal: () -> Unit,
    onDeleteFile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenDocumentTree() {
            override fun createIntent(context: Context, input: Uri?): Intent {
                return super.createIntent(context, input).apply {
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                    )
                }
            }
        }
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(treeUri, takeFlags)
            } catch (_: SecurityException) {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }
            } catch (_: Exception) {
            }
            onAddSafWorkspace(treeUri)
        }
    }

    var showMoreMenu by remember { mutableStateOf(false) }
    var isSearchBarVisible by remember { mutableStateOf(searchQuery.isNotEmpty()) }

    if (isOpenProjectBrowserActive) {
        OpenProjectWorkspaceBrowserPage(
            workspaceItems = workspaceItems,
            selectedWorkspaceId = selectedWorkspaceId,
            selectedWorkspaceName = selectedWorkspaceName,
            workspaceRelativePath = workspaceRelativePath,
            workspaceDirectoryNodes = workspaceDirectoryNodes,
            onSelectWorkspace = onSelectWorkspace,
            onEnterWorkspaceDirectory = onEnterWorkspaceDirectory,
            onNavigateUpWorkspaceDirectory = onNavigateUpWorkspaceDirectory,
            onLaunchSafPicker = { safTreeLauncher.launch(null) },
            onConfirmOpenWorkspaceDirectory = onConfirmOpenWorkspaceDirectory,
            onCloseBrowser = onCloseProjectBrowser,
            onDismiss = onDismiss
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(FlatGreenSurface)
                        .border(1.dp, FlatGreen.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = FlatGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (projectName.isNotEmpty()) projectName else stringResource(R.string.file_manager_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextHighContrast,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (packageName.isNotEmpty()) packageName else "No active project",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextMediumContrast
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // 1. Leftmost: Backgroundless Create File Icon Button
                IconButton(
                    onClick = onOpenCreateFileModal,
                    enabled = hasActiveProject,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("create_java_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NoteAdd,
                        contentDescription = stringResource(R.string.action_new_file),
                        tint = if (hasActiveProject) TextHighContrast else TextLowContrast,
                        modifier = Modifier.size(19.dp)
                    )
                }

                // 2. Middle (to the left of Close): Backgroundless Vertical 3-Dots (More) Button
                //    with floating menu opening directly on top of the button itself
                Box {
                    IconButton(
                        onClick = { showMoreMenu = !showMoreMenu },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("more_options_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "More options",
                            tint = TextHighContrast,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    if (showMoreMenu) {
                        Popup(
                            alignment = Alignment.TopEnd,
                            onDismissRequest = { showMoreMenu = false },
                            properties = PopupProperties(focusable = true)
                        ) {
                            Surface(
                                color = DarkGraySurfaceElevated,
                                contentColor = TextHighContrast,
                                shape = RoundedCornerShape(8.dp),
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .width(172.dp)
                                    .border(1.dp, DarkGrayBorder, RoundedCornerShape(8.dp))
                                    .testTag("file_manager_more_menu")
                            ) {
                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                showMoreMenu = false
                                                onOpenCreateProjectModal()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                            .testTag("create_project_button"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.CreateNewFolder,
                                            contentDescription = null,
                                            tint = FlatGreen,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "New Project",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = TextHighContrast,
                                                fontWeight = FontWeight.Medium
                                            )
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                showMoreMenu = false
                                                onOpenProjectBrowser()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                            .testTag("more_menu_open_project_button"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.FolderOpen,
                                            contentDescription = null,
                                            tint = FlatBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Open Project",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = TextHighContrast,
                                                fontWeight = FontWeight.Medium
                                            )
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = hasActiveProject) {
                                                showMoreMenu = false
                                                isSearchBarVisible = false
                                                onSearchQueryChange("")
                                                onCloseProject()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                            .testTag("close_project_button"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.FolderOff,
                                            contentDescription = null,
                                            tint = if (hasActiveProject) MacBookCloseRed else TextLowContrast,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Close Project",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = if (hasActiveProject) TextHighContrast else TextLowContrast,
                                                fontWeight = FontWeight.Medium
                                            )
                                        )
                                    }

                                    if (hasActiveProject) {
                                        HorizontalDivider(thickness = 0.5.dp, color = DarkGrayBorder)

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    showMoreMenu = false
                                                    val next = !isSearchBarVisible
                                                    isSearchBarVisible = next
                                                    if (!next && searchQuery.isNotEmpty()) {
                                                        onSearchQueryChange("")
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 9.dp)
                                                .testTag("more_menu_search_button"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Search,
                                                contentDescription = null,
                                                tint = FlatBlue,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = if (isSearchBarVisible) "Hide Search" else "Search",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = TextHighContrast,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Rightmost: MacBook Red Circular Close (×) Button, compact yet tappable
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("close_file_manager_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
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

        if (hasActiveProject) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkGrayBackground)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = projectName,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (currentDirectoryPath.isEmpty()) FlatGreen else FlatBlue,
                        fontWeight = FontWeight.SemiBold
                    ),
                    modifier = Modifier.clickable { onEnterDirectory("") }
                )
                if (currentDirectoryPath.isNotEmpty()) {
                    val segments = currentDirectoryPath.split("/")
                    var accumulated = ""
                    for (idx in segments.indices) {
                        val seg = segments[idx]
                        accumulated = if (accumulated.isEmpty()) seg else "$accumulated/$seg"
                        val targetPath = accumulated
                        Text(
                            text = " / ",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextLowContrast)
                        )
                        Text(
                            text = seg,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (idx == segments.lastIndex) FlatGreen else TextHighContrast,
                                fontWeight = if (idx == segments.lastIndex) FontWeight.Bold else FontWeight.Normal
                            ),
                            modifier = Modifier.clickable { onEnterDirectory(targetPath) }
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

            AnimatedVisibility(
                visible = isSearchBarVisible || searchQuery.isNotEmpty(),
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.search_files_hint),
                                style = MaterialTheme.typography.bodyMedium.copy(color = TextLowContrast)
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = FlatBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    onSearchQueryChange("")
                                    isSearchBarVisible = false
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Close search",
                                    tint = TextMediumContrast,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FlatBlue,
                            unfocusedBorderColor = DarkGrayBorder,
                            focusedContainerColor = DarkGrayBackground,
                            unfocusedContainerColor = DarkGrayBackground,
                            focusedTextColor = TextHighContrast,
                            unfocusedTextColor = TextHighContrast,
                            cursorColor = FlatPurple
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("file_search_input")
                    )

                    HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("file_tree_list")
            ) {
                if (currentDirectoryPath.isNotEmpty() && searchQuery.isBlank()) {
                    item(key = "__parent_up__", contentType = "parent_up") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(FILE_MANAGER_ITEM_ROW_HEIGHT)
                                .background(DarkGraySurface)
                                .clickable(onClick = onNavigateUpDirectory)
                                .padding(horizontal = 16.dp)
                                .testTag("navigate_up_directory_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SubdirectoryArrowLeft,
                                contentDescription = "Parent folder",
                                tint = FlatBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = ".. (Parent Folder)",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = FlatBlue,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        // Flat list rows use spacing and selection instead of per-row rules.
                    }
                }

                val showRelativePath = searchQuery.isNotBlank()
                items(
                    items = directoryNodes,
                    key = { it.path },
                    contentType = { if (it.isDirectory) "dir_row" else "file_row" }
                ) { node ->
                    val isActiveFile = !node.isDirectory && node.path == activeFilePath
                    val isApkFile = !node.isDirectory && node.extension.equals("apk", ignoreCase = true)
                    FolderItemRow(
                        node = node,
                        isActiveFile = isActiveFile,
                        isApkFile = isApkFile,
                        showRelativePath = showRelativePath,
                        onClick = {
                            if (node.isDirectory) {
                                onEnterDirectory(node.path)
                            } else if (isApkFile) {
                                onInstallApk(node.path)
                            } else {
                                onSelectFile(node.path)
                            }
                        },
                        onInstallApk = {
                            if (isApkFile) {
                                onInstallApk(node.path)
                            }
                        },
                        onDelete = {
                            if (!node.isDirectory) {
                                onDeleteFile(node.path)
                            }
                        }
                    )
                }
            }
        } else {
            HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CreateNewFolder,
                    contentDescription = null,
                    tint = FlatGreen,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "No Active Project",
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = TextHighContrast,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Create a new Android Java project or open an existing project folder from your workspaces.",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextMediumContrast,
                        textAlign = TextAlign.Center
                    )
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onOpenCreateProjectModal,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FlatPurple,
                            contentColor = TextHighContrast
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("empty_sheet_create_project_button")
                    ) {
                        Text(text = "Create New Project")
                    }

                    Button(
                        onClick = onOpenProjectBrowser,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FlatBlue,
                            contentColor = TextHighContrast
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("empty_sheet_open_project_button")
                    ) {
                        Text(text = "Open Project")
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenProjectWorkspaceBrowserPage(
    workspaceItems: List<PrivateProjectStorageModule.WorkspaceItem>,
    selectedWorkspaceId: String,
    selectedWorkspaceName: String,
    workspaceRelativePath: String,
    workspaceDirectoryNodes: List<VfsNode>,
    onSelectWorkspace: (String) -> Unit,
    onEnterWorkspaceDirectory: (String) -> Unit,
    onNavigateUpWorkspaceDirectory: () -> Unit,
    onLaunchSafPicker: () -> Unit,
    onConfirmOpenWorkspaceDirectory: () -> Unit,
    onCloseBrowser: () -> Unit,
    onDismiss: () -> Unit
) {
    val isInsideWorkspace = selectedWorkspaceId.isNotEmpty()
    val currentFolderTitle = if (!isInsideWorkspace) {
        "Open Project"
    } else if (workspaceRelativePath.isEmpty()) {
        selectedWorkspaceName.ifEmpty { "Workspace" }
    } else {
        workspaceRelativePath.substringAfterLast('/')
    }
    val currentFolderSubtitle = if (!isInsideWorkspace) {
        "Select a workspace"
    } else if (workspaceRelativePath.isEmpty()) {
        selectedWorkspaceName
    } else {
        "$selectedWorkspaceName / $workspaceRelativePath"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("open_project_browser_page")
    ) {
        // Header Row matching FolderNavigatorPage style
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(FlatGreenSurface)
                        .border(1.dp, FlatGreen.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = FlatGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = currentFolderTitle,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextHighContrast,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = currentFolderSubtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextMediumContrast
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isInsideWorkspace) {
                    IconButton(
                        onClick = onLaunchSafPicker,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("add_saf_workspace_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CreateNewFolder,
                            contentDescription = "Add Workspace Folder",
                            tint = FlatGreen,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                } else {
                    Button(
                        onClick = onConfirmOpenWorkspaceDirectory,
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FlatGreen,
                            contentColor = DarkGrayBackground
                        ),
                        modifier = Modifier
                            .height(30.dp)
                            .testTag("confirm_open_project_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = DarkGrayBackground,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Confirm",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = DarkGrayBackground,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("close_file_manager_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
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

        // Breadcrumb bar matching FolderNavigatorPage style
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkGrayBackground)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Workspaces",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (!isInsideWorkspace) FlatGreen else FlatBlue,
                    fontWeight = FontWeight.SemiBold
                ),
                modifier = Modifier.clickable {
                    if (isInsideWorkspace) {
                        onSelectWorkspace("")
                    }
                }
            )
            if (isInsideWorkspace) {
                Text(
                    text = " / ",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextLowContrast)
                )
                Text(
                    text = selectedWorkspaceName,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (workspaceRelativePath.isEmpty()) FlatGreen else TextHighContrast,
                        fontWeight = if (workspaceRelativePath.isEmpty()) FontWeight.Bold else FontWeight.Normal
                    ),
                    modifier = Modifier.clickable { onEnterWorkspaceDirectory("") }
                )
                if (workspaceRelativePath.isNotEmpty()) {
                    val segments = workspaceRelativePath.split("/")
                    var accumulated = ""
                    for (idx in segments.indices) {
                        val seg = segments[idx]
                        accumulated = if (accumulated.isEmpty()) seg else "$accumulated/$seg"
                        val targetPath = accumulated
                        Text(
                            text = " / ",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextLowContrast)
                        )
                        Text(
                            text = seg,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (idx == segments.lastIndex) FlatGreen else TextHighContrast,
                                fontWeight = if (idx == segments.lastIndex) FontWeight.Bold else FontWeight.Normal
                            ),
                            modifier = Modifier.clickable { onEnterWorkspaceDirectory(targetPath) }
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("workspace_browser_list")
        ) {
            item(key = "__browser_up__", contentType = "parent_up") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(FILE_MANAGER_ITEM_ROW_HEIGHT)
                        .background(DarkGraySurface)
                        .clickable {
                            if (isInsideWorkspace) {
                                onNavigateUpWorkspaceDirectory()
                            } else {
                                onCloseBrowser()
                            }
                        }
                        .padding(horizontal = 16.dp)
                        .testTag("navigate_up_workspace_directory_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SubdirectoryArrowLeft,
                        contentDescription = "Back",
                        tint = FlatBlue,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = if (!isInsideWorkspace) {
                            ".. (Back)"
                        } else if (workspaceRelativePath.isEmpty()) {
                            ".. (Workspaces)"
                        } else {
                            ".. (Parent Folder)"
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = FlatBlue,
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // Flat list rows use spacing and selection instead of per-row rules.
            }

            if (!isInsideWorkspace) {
                items(
                    items = workspaceItems,
                    key = { it.id },
                    contentType = { "dir_row" }
                ) { workspace ->
                    val workspaceNode = remember(workspace.id, workspace.name) {
                        VfsNode(
                            workspace.id,
                            "",
                            workspace.name,
                            VfsNodeType.DIRECTORY,
                            "",
                            0,
                            0
                        )
                    }
                    FolderItemRow(
                        node = workspaceNode,
                        isActiveFile = false,
                        isApkFile = false,
                        showRelativePath = false,
                        onClick = { onSelectWorkspace(workspace.id) },
                        onInstallApk = {},
                        onDelete = {}
                    )
                }

                item(key = "__add_saf_workspace__", contentType = "add_saf_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(FILE_MANAGER_ITEM_ROW_HEIGHT)
                            .background(DarkGraySurface)
                            .clickable(onClick = onLaunchSafPicker)
                            .padding(horizontal = 16.dp)
                            .testTag("add_saf_workspace_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CreateNewFolder,
                                contentDescription = null,
                                tint = FlatGreen,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Add Workspace Folder",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = FlatGreen,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add Workspace Folder",
                            tint = FlatGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    // Flat list rows use spacing and selection instead of per-row rules.
                }
            } else {
                items(
                    items = workspaceDirectoryNodes,
                    key = { it.path },
                    contentType = { "dir_row" }
                ) { dirNode ->
                    FolderItemRow(
                        node = dirNode,
                        isActiveFile = false,
                        isApkFile = false,
                        showRelativePath = false,
                        onClick = { onEnterWorkspaceDirectory(dirNode.path) },
                        onInstallApk = {},
                        onDelete = {}
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderItemRow(
    node: VfsNode,
    isActiveFile: Boolean,
    isApkFile: Boolean,
    showRelativePath: Boolean,
    onClick: () -> Unit,
    onInstallApk: () -> Unit,
    onDelete: () -> Unit
) {
    val rowBg = when {
        isApkFile -> FlatGreenSurface.copy(alpha = 0.35f)
        isActiveFile -> FlatBlueSurface.copy(alpha = 0.55f)
        else -> DarkGraySurface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(FILE_MANAGER_ITEM_ROW_HEIGHT)
            .background(rowBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .testTag("vfs_node_${node.name}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            if (node.isDirectory) {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = FlatPurple,
                    modifier = Modifier.size(20.dp)
                )
            } else if (isApkFile) {
                Icon(
                    imageVector = Icons.Outlined.Android,
                    contentDescription = "APK Package",
                    tint = FlatGreen,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                val fileAccent = when (node.extension) {
                    "java" -> FlatBlue
                    "xml" -> FlatPurple
                    "gradle", "pro", "properties", "dex" -> FlatGreen
                    else -> TextMediumContrast
                }
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    tint = fileAccent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = when {
                            isApkFile -> FlatGreen
                            isActiveFile -> FlatBlue
                            else -> TextHighContrast
                        },
                        fontWeight = if (node.isDirectory || isActiveFile || isApkFile) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        }
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showRelativePath && !node.isDirectory) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = node.path,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextLowContrast,
                            fontSize = 10.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (!node.isDirectory) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isApkFile) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(FlatGreenSurface)
                            .border(1.dp, FlatGreen.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                            .clickable(onClick = onInstallApk)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("install_apk_button_${node.name}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.InstallMobile,
                            contentDescription = "Install ${node.name}",
                            tint = FlatGreen,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Install",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextHighContrast,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }

                Text(
                    text = "${node.sizeBytes} B",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextLowContrast,
                        fontSize = 10.sp
                    )
                )
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onDelete)
                        .testTag("delete_file_${node.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete ${node.name}",
                        tint = TextLowContrast,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.DriveFileMove,
                contentDescription = "Open folder",
                tint = TextLowContrast,
                modifier = Modifier.size(16.dp)
            )
        }
    }
    // Flat list rows use spacing and selection instead of per-row rules.
}
