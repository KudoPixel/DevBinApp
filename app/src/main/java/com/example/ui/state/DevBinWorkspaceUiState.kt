package com.example.ui.state

import com.example.core.analyzer.AnalysisSnapshot
import com.example.core.lsp.LanguageServer
import com.example.core.lsp.LanguagePanel
import com.example.core.buildchain.TerminalLogEntry
import com.example.core.completion.CompletionCandidate
import com.example.core.completion.CompletionEngineMode
import com.example.core.completion.JavaSignatureHelpEngine
import com.example.core.dependencies.DependencyArtifactItem
import com.example.core.dependencies.MavenRepositorySource
import com.example.core.installer.InstalledApkInfo
import com.example.core.storage.PrivateProjectStorageModule
import com.example.core.tabbuffer.TabBufferItem
import com.example.core.vfs.VfsNode
import com.example.core.zoom.ZoomScaleController
import com.example.core.buildchain.engine.EngineKind
import com.example.core.toolchain.ToolchainSettingsManager

/**
 * Immutable UI state for the DevBin IDE workspace.
 */
data class DevBinWorkspaceUiState(
    val hasActiveProject: Boolean = false,
    val currentProjectName: String = "",
    val currentPackageName: String = "",
    val currentDirectoryPath: String = "",
    val openTabs: List<TabBufferItem> = emptyList(),
    val activeTabId: String = "",
    val activeFileName: String = "",
    val activeCodeContent: String = "",
    val activeCursorIndex: Int = 0,
    val editorZoomScale: Float = ZoomScaleController.DEFAULT_SCALE,
    val editorZoomPercent: Int = 100,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val analysisSnapshot: AnalysisSnapshot = AnalysisSnapshot("", "", emptyList(), emptyList(), 1, 0, 0),
    val scopeBreadcrumb: String = "",
    val completionEngineMode: CompletionEngineMode = CompletionEngineMode.LSP,
    val languageStatus: String? = null,
    val completionPrefix: String = "",
    val completionCandidates: List<CompletionCandidate> = emptyList(),
    val signatureHelp: JavaSignatureHelpEngine.Help? = null,
    val languagePackagesInstalled: Set<LanguageServer> = emptySet(),
    val languagePackagesBusy: Set<LanguageServer> = emptySet(),
    val languagePanel: LanguagePanel? = null,
    val directoryNodes: List<VfsNode> = emptyList(),
    val fileSearchQuery: String = "",
    val isFileManagerOpen: Boolean = false,
    val activeSheetPage: Int = 0,
    val isBuilding: Boolean = false,
    val terminalLogs: List<TerminalLogEntry> = emptyList(),
    val terminalTranscript: String = "",
    val builtApkRelativePath: String = "",
    val selectedApkForInstall: InstalledApkInfo? = null,
    val selectedRepository: MavenRepositorySource = MavenRepositorySource.GOOGLE_MAVEN,
    val availableDependencies: List<DependencyArtifactItem> = emptyList(),
    val enabledDependencyKeys: Set<String> = emptySet(),
    val dependencySearchQuery: String = "",
    val isQueryingRemoteDependencies: Boolean = false,
    val activeEngineKind: EngineKind = EngineKind.OPENJDK_25_NATIVE,
    val statusBannerMessage: String? = null,
    val isOpenJdk25Installed: Boolean = false,
    val isOpenJdk25Installing: Boolean = false,
    val isGradleInstalled: Boolean = false,
    val isGradleInstalling: Boolean = false,
    val gradleStatusText: String = "",
    val isAndroidSdkInstalled: Boolean = false,
    val isAndroidSdkInstalling: Boolean = false,
    val isAapt2Installed: Boolean = false,
    val isAapt2Installing: Boolean = false,
    val isZshInstalled: Boolean = false,
    val isZshInstalling: Boolean = false,
    val isCurlInstalled: Boolean = false,
    val isCurlInstalling: Boolean = false,
    val isGitInstalled: Boolean = false,
    val isGitInstalling: Boolean = false,
    val isSmokeTestRunning: Boolean = false,
    val activeScreen: DevBinActiveScreen = DevBinActiveScreen.WORKSPACE,
    val toolchainSettings: ToolchainSettingsManager.ToolchainSettings = ToolchainSettingsManager.ToolchainSettings.defaults(),
    val isOpenProjectBrowserActive: Boolean = false,
    val workspaceItems: List<PrivateProjectStorageModule.WorkspaceItem> = emptyList(),
    val selectedWorkspaceId: String = "",
    val selectedWorkspaceName: String = "",
    val workspaceRelativePath: String = "",
    val workspaceDirectoryNodes: List<VfsNode> = emptyList()
)

