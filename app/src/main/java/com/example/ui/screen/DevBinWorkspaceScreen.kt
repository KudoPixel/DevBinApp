package com.example.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.modules.editor.JavaEditorCanvas
import com.example.ui.modules.filemanager.BottomFileManagerSheet
import com.example.ui.modules.layoutdesigner.XmlLayoutDesignerScreen
import com.example.ui.modules.layoutdesigner.XmlLayoutParserSerializer
import com.example.ui.modules.settings.DevBinSettingsScreen
import com.example.ui.modules.settings.GradleSettingsScreen
import com.example.ui.modules.settings.JavaSettingsScreen
import com.example.ui.modules.settings.PackageManagerSettingsScreen
import com.example.ui.modules.tabbar.OpenFilesTabStrip
import com.example.ui.modules.terminal.DedicatedTerminalScreen
import com.example.ui.modules.topbar.DevBinHeaderBar
import com.example.ui.state.DevBinActiveScreen
import com.example.ui.state.DevBinIdeViewModel
import com.example.ui.theme.DarkGrayBackground
import com.example.ui.theme.DarkGraySurface

/**
 * Primary DevBin IDE Screen.
 * Responsibility: Compose the isolated Header (with Play build button & Settings button), Open-Files Tab Bar,
 * Java Code Editor Canvas, Swipeable Bottom-Up Sheet, and dedicated Settings / Gradle Settings / Java Settings / Package Manager screens.
 */
@Composable
fun DevBinWorkspaceScreen(
    ideViewModel: DevBinIdeViewModel = viewModel()
) {
    val state by ideViewModel.uiState.collectAsStateWithLifecycle()
    var isHeaderBarVisible by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkGrayBackground)
    ) {
        // System Status Bar Spacer so collapsing the header bar never causes content to overlap status bar icons
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(DarkGraySurface)
        )

        // Main App Layer (100% available height of the application workspace)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when (state.activeScreen) {
                DevBinActiveScreen.TERMINAL -> {
                    DedicatedTerminalScreen(
                        onNavigateBack = ideViewModel::navigateBackFromTerminal
                    )
                }

                DevBinActiveScreen.SETTINGS -> {
                    val installedCount = listOf(
                        state.isOpenJdk25Installed,
                        state.isGradleInstalled,
                        state.isAndroidSdkInstalled,
                        state.isAapt2Installed,
                        state.isZshInstalled,
                        state.isCurlInstalled,
                        state.isGitInstalled
                    ).count { it }
                    DevBinSettingsScreen(
                        settings = state.toolchainSettings,
                        onNavigateBack = ideViewModel::navigateBackFromSettings,
                        onOpenGradleSettings = ideViewModel::openGradleSettingsScreen,
                        onOpenJavaSettings = ideViewModel::openJavaSettingsScreen,
                        installedPackageCount = installedCount,
                        totalPackageCount = 7,
                        onOpenPackageManagerSettings = ideViewModel::openPackageManagerSettingsScreen
                    )
                }

                DevBinActiveScreen.GRADLE_SETTINGS -> {
                    GradleSettingsScreen(
                        settings = state.toolchainSettings,
                        onNavigateBack = ideViewModel::navigateBackFromSettings,
                        onDaemonChanged = ideViewModel::updateGradleDaemonEnabled,
                        onBuildCacheChanged = ideViewModel::updateGradleBuildCacheEnabled,
                        onConfigCacheChanged = ideViewModel::updateGradleConfigCacheEnabled,
                        onParallelChanged = ideViewModel::updateGradleParallelEnabled,
                        onOfflineModeChanged = ideViewModel::updateGradleOfflineMode,
                        onStacktraceChanged = ideViewModel::updateGradleStacktraceEnabled
                    )
                }

                DevBinActiveScreen.JAVA_SETTINGS -> {
                    JavaSettingsScreen(
                        settings = state.toolchainSettings,
                        onNavigateBack = ideViewModel::navigateBackFromSettings,
                        onJavaMaxHeapChanged = ideViewModel::updateJavaMaxHeapMb,
                        onJavaInitialHeapChanged = ideViewModel::updateJavaInitialHeapMb,
                        onJavaMetaspaceChanged = ideViewModel::updateJavaMetaspaceMb,
                        onResetDefaults = ideViewModel::resetToolchainSettingsToDefaults
                    )
                }

                DevBinActiveScreen.PACKAGE_MANAGER_SETTINGS -> {
                    PackageManagerSettingsScreen(
                        isOpenJdk25Installed = state.isOpenJdk25Installed,
                        isOpenJdk25Installing = state.isOpenJdk25Installing,
                        onDownloadOpenJdk25 = { ideViewModel.installOpenJdk25Toolchain(openSheet = false) },
                        onDeleteOpenJdk25 = ideViewModel::uninstallOpenJdk25Toolchain,
                        isGradleInstalled = state.isGradleInstalled,
                        isGradleInstalling = state.isGradleInstalling,
                        onDownloadGradle = { ideViewModel.installGradleToolchain(openSheet = false) },
                        onDeleteGradle = ideViewModel::uninstallGradleToolchain,
                        isAndroidSdkInstalled = state.isAndroidSdkInstalled,
                        isAndroidSdkInstalling = state.isAndroidSdkInstalling,
                        onDownloadAndroidSdk = { ideViewModel.installAndroidSdkPackage(openSheet = false) },
                        onDeleteAndroidSdk = ideViewModel::uninstallAndroidSdkPackage,
                        isAapt2Installed = state.isAapt2Installed,
                        isAapt2Installing = state.isAapt2Installing,
                        onDownloadAapt2 = { ideViewModel.installAapt2Package(openSheet = false) },
                        onDeleteAapt2 = ideViewModel::uninstallAapt2Package,
                        isZshInstalled = state.isZshInstalled,
                        isZshInstalling = state.isZshInstalling,
                        onDownloadZsh = { ideViewModel.installZshToolchain(openSheet = false) },
                        onDeleteZsh = ideViewModel::uninstallZshToolchain,
                        isCurlInstalled = state.isCurlInstalled,
                        isCurlInstalling = state.isCurlInstalling,
                        onDownloadCurl = { ideViewModel.installCurlToolchain(openSheet = false) },
                        onDeleteCurl = ideViewModel::uninstallCurlToolchain,
                        isGitInstalled = state.isGitInstalled,
                        isGitInstalling = state.isGitInstalling,
                        onDownloadGit = { ideViewModel.installGitToolchain(openSheet = false) },
                        onDeleteGit = ideViewModel::uninstallGitToolchain,
                        statusBannerMessage = state.statusBannerMessage,
                        latestBuildLogLine = state.terminalLogs.lastOrNull()?.text,
                        onOpenBuildLogs = ideViewModel::openBuildLogsFromSettings,
                        onNavigateBack = ideViewModel::navigateBackFromSettings
                    )
                }

                DevBinActiveScreen.XML_LAYOUT_DESIGNER -> {
                    XmlLayoutDesignerScreen(
                        activeFileName = state.activeFileName,
                        activeFilePath = state.activeTabId,
                        xmlContent = state.activeCodeContent,
                        canUndo = state.canUndo,
                        canRedo = state.canRedo,
                        statusBannerMessage = state.statusBannerMessage,
                        onXmlContentChanged = ideViewModel::updateXmlFromLayoutDesigner,
                        onSaveXmlFile = ideViewModel::saveActiveFile,
                        onUndo = ideViewModel::undo,
                        onRedo = ideViewModel::redo,
                        onNavigateBack = ideViewModel::navigateBackFromXmlLayoutDesigner
                    )
                }

                DevBinActiveScreen.WORKSPACE -> {
                    val isXmlLayoutActive = remember(state.activeTabId, state.activeCodeContent) {
                        XmlLayoutParserSerializer.isXmlLayoutFile(state.activeTabId, state.activeCodeContent)
                    }
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // 1. Minimal Standard Top Header Bar with Play Button and Settings Icon
                        // Rendered without multi-frame height animation to prevent 30-frame layout thrashing on the weighted editor canvas during scroll
                        if (isHeaderBarVisible || state.activeTabId.isEmpty()) {
                            DevBinHeaderBar(
                                projectName = state.currentProjectName,
                                hasActiveProject = state.hasActiveProject,
                                isBuilding = state.isBuilding,
                                onRunBuild = ideViewModel::runProjectBuild,
                                showXmlLayoutDesignerButton = isXmlLayoutActive,
                                onOpenXmlLayoutDesigner = ideViewModel::openXmlLayoutDesignerScreen,
                                onOpenTerminal = ideViewModel::openTerminalScreen,
                                onOpenSettings = ideViewModel::openSettingsScreen
                            )
                        }

                        // 2. Open Files Horizontal Tab Strip at Top of Main Screen
                        OpenFilesTabStrip(
                            tabs = state.openTabs,
                            activeTabId = state.activeTabId,
                            onSelectTab = ideViewModel::selectTab,
                            onCloseTab = ideViewModel::closeTab
                        )

                        // 3. Main Java Code Editor with Syntax Highlighting, Pinch-to-Zoom, Completion & Unified Bottom Bar
                        JavaEditorCanvas(
                            activeTabId = state.activeTabId,
                            activeFilePath = state.activeTabId,
                            codeContent = state.activeCodeContent,
                            cursorIndex = state.activeCursorIndex,
                            zoomScale = state.editorZoomScale,
                            zoomPercent = state.editorZoomPercent,
                            canUndo = state.canUndo,
                            canRedo = state.canRedo,
                            analysisSnapshot = state.analysisSnapshot,
                            scopeBreadcrumb = state.scopeBreadcrumb,
                            completionPrefix = state.completionPrefix,
                            completionCandidates = state.completionCandidates,
                            signatureHelp = state.signatureHelp,
                            statusBannerMessage = state.statusBannerMessage,
                            onCodeAndCursorChange = ideViewModel::onCodeAndCursorEdited,
                            onPinchZoom = ideViewModel::onPinchZoom,
                            onResetZoom = ideViewModel::resetEditorZoom,
                            onUndo = ideViewModel::undo,
                            onRedo = ideViewModel::redo,
                            onFormatCode = ideViewModel::formatActiveJavaSource,
                            onInsertSnippetOrSymbol = ideViewModel::insertSymbolOrSnippet,
                            onAcceptCompletion = ideViewModel::acceptCompletionCandidate,
                            onDismissCompletion = ideViewModel::dismissCompletion,
                            onTriggerCompletion = ideViewModel::triggerCodeCompletion,
                            onOpenFileManager = { ideViewModel.setFileManagerOpen(open = true, page = 0) },
                            onSaveActiveFile = ideViewModel::saveActiveFile,
                            onSaveAllFiles = ideViewModel::saveAllOpenFiles,
                            onHeaderBarVisibilityChange = { visible -> isHeaderBarVisible = visible },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // 4. Bottom-Up Sheet with Swipe Left/Right (Page 0: Files, Page 1: Terminal, Page 2: Dependencies)
                    if (state.isFileManagerOpen) {
                        val onInstallOpenJdk25Callback = remember(ideViewModel) { { ideViewModel.installOpenJdk25Toolchain() } }
                        val onInstallGradleCallback = remember(ideViewModel) { { ideViewModel.installGradleToolchain() } }
                        val onInstallAndroidSdkCallback = remember(ideViewModel) { { ideViewModel.installAndroidSdkAndAapt2() } }
                        val onRunSmokeTestCallback = remember(ideViewModel) { { ideViewModel.runApkSmokeTest() } }
                        val onDismissSheetCallback = remember(ideViewModel) { { ideViewModel.setFileManagerOpen(false) } }

                        BottomFileManagerSheet(
                            initialPage = state.activeSheetPage,
                            hasActiveProject = state.hasActiveProject,
                            projectName = state.currentProjectName,
                            packageName = state.currentPackageName,
                            currentDirectoryPath = state.currentDirectoryPath,
                            directoryNodes = state.directoryNodes,
                            activeFilePath = state.activeTabId,
                            searchQuery = state.fileSearchQuery,
                            terminalLogs = state.terminalLogs,
                            terminalTranscript = state.terminalTranscript,
                            builtApkRelativePath = state.builtApkRelativePath,
                            selectedApkForInstall = state.selectedApkForInstall,
                            selectedRepository = state.selectedRepository,
                            availableDependencies = state.availableDependencies,
                            enabledDependencyKeys = state.enabledDependencyKeys,
                            dependencySearchQuery = state.dependencySearchQuery,
                            isQueryingRemoteDependencies = state.isQueryingRemoteDependencies,
                            onPageChanged = ideViewModel::onSheetPageChanged,
                            onSearchQueryChange = ideViewModel::updateFileSearchQuery,
                            onEnterDirectory = ideViewModel::enterDirectory,
                            onNavigateUpDirectory = ideViewModel::navigateUpDirectory,
                            onSelectFile = ideViewModel::openFileInTab,
                            onInstallApk = ideViewModel::promptInstallApk,
                            onLaunchSystemInstaller = ideViewModel::launchSystemInstaller,
                            onDismissApkDialog = ideViewModel::dismissApkInstallDialog,
                            onOpenApkFolder = ideViewModel::openApkOutputFolder,
                            onSelectRepository = ideViewModel::selectMavenRepository,
                            onDependencySearchQueryChange = ideViewModel::updateDependencySearchQuery,
                            onToggleDependency = ideViewModel::toggleDependency,
                            onOpenBuildGradleFile = ideViewModel::openBuildGradleInEditor,
                            onCreateProject = ideViewModel::createProjectFromTemplate,
                            onCloseProject = ideViewModel::closeActiveProject,
                            onCreateJavaFile = ideViewModel::createNewJavaFile,
                            onDeleteFile = ideViewModel::deleteFile,
                            onRunCommand = ideViewModel::runInteractiveShellCommand,
                            isOpenJdk25Installed = state.isOpenJdk25Installed,
                            isOpenJdk25Installing = state.isOpenJdk25Installing,
                            onInstallOpenJdk25 = onInstallOpenJdk25Callback,
                            onValidateOpenJdk25 = ideViewModel::runOpenJdk25ValidationSuite,
                            isGradleInstalled = state.isGradleInstalled,
                            isGradleInstalling = state.isGradleInstalling,
                            onInstallGradle = onInstallGradleCallback,
                            onValidateGradle = ideViewModel::runGradleValidationSuite,
                            isAndroidSdkInstalled = state.isAndroidSdkInstalled,
                            isAndroidSdkInstalling = state.isAndroidSdkInstalling,
                            isAapt2Installed = state.isAapt2Installed,
                            isAapt2Installing = state.isAapt2Installing,
                            isSmokeTestRunning = state.isSmokeTestRunning,
                            onInstallAndroidSdk = onInstallAndroidSdkCallback,
                            onRunSmokeTest = onRunSmokeTestCallback,
                            isOpenProjectBrowserActive = state.isOpenProjectBrowserActive,
                            workspaceItems = state.workspaceItems,
                            selectedWorkspaceId = state.selectedWorkspaceId,
                            selectedWorkspaceName = state.selectedWorkspaceName,
                            workspaceRelativePath = state.workspaceRelativePath,
                            workspaceDirectoryNodes = state.workspaceDirectoryNodes,
                            onOpenProjectBrowser = ideViewModel::openProjectBrowser,
                            onCloseProjectBrowser = ideViewModel::closeProjectBrowser,
                            onSelectWorkspace = ideViewModel::selectWorkspaceInBrowser,
                            onEnterWorkspaceDirectory = ideViewModel::enterWorkspaceDirectory,
                            onNavigateUpWorkspaceDirectory = ideViewModel::navigateUpWorkspaceDirectory,
                            onAddSafWorkspace = ideViewModel::addSafWorkspaceUri,
                            onConfirmOpenWorkspaceDirectory = ideViewModel::confirmOpenCurrentWorkspaceDirectory,
                            onDismiss = onDismissSheetCallback
                        )
                    }
                }
            }
        }
    }
}

