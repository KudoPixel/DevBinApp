package com.example.ui.state

import kotlinx.coroutines.ensureActive
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.analyzer.AnalysisSnapshot
import com.example.core.analyzer.CodeDiagnostic
import com.example.core.lsp.LanguageServer
import com.example.core.lsp.LanguageAction
import com.example.core.lsp.LanguagePanel
import com.example.core.lsp.LanguageChoice
import com.example.core.lsp.LanguageLocation
import com.example.core.lsp.LspEdits
import com.example.core.lsp.LanguageService
import com.example.core.lsp.LspCompletionCandidate
import com.example.core.toolchain.packages.ToolchainPackageManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.example.core.analyzer.JavaCodeAnalyzer
import com.example.core.buildchain.ProjectBuildToolchainModule
import com.example.core.buildchain.TerminalLogEntry
import com.example.core.completion.AndroidResourceIndex
import com.example.core.completion.AndroidResourceCompletion
import com.example.core.completion.CompletionCandidate
import com.example.core.completion.CompletionEngineMode
import com.example.core.completion.JavaAutoImportModule
import com.example.core.completion.JavaCompletionEngine
import com.example.core.completion.JavaSignatureHelpEngine
import com.example.core.dependencies.DependencyArtifactItem
import com.example.core.dependencies.GradleDependencyFilePatcher
import com.example.core.dependencies.MavenRepositoryCatalogModule
import com.example.core.dependencies.MavenRepositorySource
import com.example.core.toolchain.RuntimeTempManager
import com.example.core.toolchain.ToolchainProcessBuilder
import com.example.core.formatter.FormatConfig
import com.example.core.formatter.JavaSourceFormatter
import com.example.core.installer.ApkInstallModule
import com.example.core.installer.InstalledApkInfo
import com.example.core.storage.PrivateProjectStorageModule
import com.example.core.tabbuffer.TabBufferItem
import com.example.core.tabbuffer.TabBufferManager
import com.example.core.templates.AndroidJavaProjectTemplateModule
import com.example.core.templates.ProjectTemplateBlueprint
import com.example.core.vfs.VfsNode
import com.example.core.zoom.ZoomScaleController
import com.example.core.buildchain.engine.BuildEngineManager
import com.example.core.buildchain.engine.EngineKind
import com.example.core.buildchain.engine.LiveBuildLogCallback
import com.example.core.toolchain.openjdk25.OpenJdk25ToolchainManager
import com.example.core.toolchain.gradle.GradleToolchainManager
import com.example.core.toolchain.ToolchainSettingsManager
import com.example.core.zsh.ZshManager
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DevBinActiveScreen {
    WORKSPACE,
    TERMINAL,
    SETTINGS,
    GRADLE_SETTINGS,
    JAVA_SETTINGS,
    PACKAGE_MANAGER_SETTINGS,
    XML_LAYOUT_DESIGNER
}

/**
 * Coordinator ViewModel that connects isolated Java modules (Private Storage, Template Generator,
 * Gradle Build Toolchain, APK Installer, Maven Dependency Manager, Lexer, Analyzer, Formatter,
 * Completion, Zoom) to Compose UI state.
 */
class DevBinIdeViewModel(application: Application) : AndroidViewModel(application) {

    private val storageModule = PrivateProjectStorageModule(application, application.filesDir)
    private val tabManager = TabBufferManager()
    private val codeAnalyzer = JavaCodeAnalyzer()
    private val sourceFormatter = JavaSourceFormatter()
    private val completionEngine = JavaCompletionEngine()
    private val resourceIndex = AndroidResourceIndex(File(application.filesDir, "tools/android-sdk"))
    private val resourceCompletion = AndroidResourceCompletion()
    private val autoImportModule = JavaAutoImportModule()
    private val zoomController = ZoomScaleController()
    private val templateModule = AndroidJavaProjectTemplateModule()
    private val buildToolchain = ProjectBuildToolchainModule()
    private val apkInstaller = ApkInstallModule()
    private val dependencyCatalog = MavenRepositoryCatalogModule()
    private val dependencyPatcher = GradleDependencyFilePatcher()

    private var currentDirectoryPath: String = ""
    private var currentSearchQuery: String = ""
    private var currentZoomScale: Float = ZoomScaleController.DEFAULT_SCALE
    private var isFileSheetVisible: Boolean = false
    private var currentSheetPage: Int = 0
    private var isOpenProjectBrowserActive: Boolean = false
    private var selectedWorkspaceId: String = ""
    private var workspaceRelativePath: String = ""
    private var isBuildRunning: Boolean = false
    private var buildLogs: List<TerminalLogEntry> = emptyList()
    private var buildTranscript: String = ""
    private var builtApkRelPath: String = ""
    private var pendingApkInstallInfo: InstalledApkInfo? = null

    private var selectedRepo: MavenRepositorySource = MavenRepositorySource.GOOGLE_MAVEN
    private var depSearchQuery: String = ""
    private var remoteCatalogItems: List<DependencyArtifactItem>? = null
    private var isQueryingRemoteDeps: Boolean = false
    private var remoteQueryJob: Job? = null
    private var completionAnalysisJob: Job? = null
    private val editorAnalysisCache = EditorAnalysisCache()
    private val editorPreferences = application.getSharedPreferences("devbin_editor", android.content.Context.MODE_PRIVATE)
    private var completionMode = CompletionEngineMode.fromPreference(editorPreferences.getString("completion_engine", null))
    private val languageMutex = Mutex()
    private var languageJob: Job? = null
    private var languageActionJob: Job? = null
    private var languagePanelRoot: File? = null
    private var languagePackageBusy: Set<LanguageServer> = emptySet()
    private data class LanguageDiagnostics(val root: File, val tab: String, val text: String, val issues: List<CodeDiagnostic>)
    private var languageDiagnostics: LanguageDiagnostics? = null
    private var localSnapshot = AnalysisSnapshot("", "", emptyList(), emptyList(), 1, 0, 0)
    private val languageService = LanguageService(application.filesDir,
        onDiagnostics = { root, tab, text, issues ->
            viewModelScope.launch(Dispatchers.Main) {
                val active = tabManager.activeTab
                if (completionMode == CompletionEngineMode.LSP && active != null && active.id == tab && active.content == text &&
                    storageModule.activeProjectRootDir?.canonicalFile == root) {
                    languageDiagnostics = LanguageDiagnostics(root, tab, text, issues)
                    _uiState.value = _uiState.value.copy(analysisSnapshot = withLanguageDiagnostics(localSnapshot, active, root))
                }
            }
        },
        onError = { message ->
            android.util.Log.w("DevBinLSP", message)
            viewModelScope.launch(Dispatchers.Main) {
                if (completionMode == CompletionEngineMode.LSP) appendToBuildLog(TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, "[LSP] $message"))
            }
        },
        onStatus = { root, server, message ->
            viewModelScope.launch(Dispatchers.Main) {
                val active = tabManager.activeTab
                if (completionMode == CompletionEngineMode.LSP &&
                    storageModule.activeProjectRootDir?.canonicalFile == root &&
                    active != null && LanguageServer.forExtension(active.extension) == server) {
                    _uiState.value = _uiState.value.copy(languageStatus = message)
                }
            }
        }
    )

    private var transientBanner: String? = null
    private var isOpenJdk25Installing: Boolean = false
    private var isGradleInstalling: Boolean = false
    private var isAndroidSdkInstalling: Boolean = false
    private var isAapt2Installing: Boolean = false
    private var isSmokeTestRunning: Boolean = false
    private var isZshInstalling: Boolean = false
    private var isCurlInstalling: Boolean = false
    private var isGitInstalling: Boolean = false
    private var currentScreen: DevBinActiveScreen = DevBinActiveScreen.WORKSPACE
    private var currentToolchainSettings: ToolchainSettingsManager.ToolchainSettings =
        ToolchainSettingsManager.getInstance().load(application.filesDir)
    private var interactiveShellCwd: File? = null

    private val _uiState = MutableStateFlow(DevBinWorkspaceUiState())
    val uiState: StateFlow<DevBinWorkspaceUiState> = _uiState.asStateFlow()

    init {
        if (storageModule.hasActiveProject()) {
            val savedFile = storageModule.lastOpenFileRelativePath
            if (savedFile.isNotEmpty()) {
                val node = storageModule.getNode(savedFile)
                if (node != null && !node.isDirectory) {
                    tabManager.openOrSelectTab(
                        node.path,
                        node.name,
                        node.extension,
                        storageModule.readFile(node.path)
                    )
                }
            }
            val candidateApk = ProjectBuildToolchainModule.OUTPUT_APK_RELATIVE_PATH
            if (storageModule.getNode(candidateApk) != null) {
                builtApkRelPath = candidateApk
            }
        }
        completionEngine.librarySymbolIndexer.setAppFilesDir(application.filesDir)
        syncState(computeCompletions = false, forceCompletions = false)
        warmUpCompletionIndexAsync()
        triggerRemoteDependencySearch(selectedRepo, depSearchQuery)

        val openJdkManager = OpenJdk25ToolchainManager.getInstance()
        val filesDir = application.filesDir
        RuntimeTempManager.initAppDirs(filesDir, application.cacheDir)
        File(filesDir, "home").mkdirs()
        ZshManager.ensureUserHomeConfigured(filesDir)
        ZshManager.onIdeOpenFileRequest = { requestedPath ->
            viewModelScope.launch(Dispatchers.Main) {
                openFileFromTerminalCommand(requestedPath)
            }
        }
        if (!openJdkManager.isJdkInstalled(filesDir) && openJdkManager.isSupportedArchitecture()) {
            installOpenJdk25Toolchain(openSheet = false)
        }
        if (!com.example.core.zsh.ZshManager.isCurlInstalled(filesDir)) {
            installCurlToolchain(openSheet = false)
        }
        if (!com.example.core.zsh.ZshManager.isGitInstalled(filesDir)) {
            installGitToolchain(openSheet = false)
        }
    }

    fun createProjectFromTemplate(
        rawProjectName: String,
        rawPackageName: String,
        workspaceId: String = PrivateProjectStorageModule.DEFAULT_WORKSPACE_ID
    ) {
        val blueprint = ProjectTemplateBlueprint(rawProjectName, rawPackageName)
        val entries = templateModule.generateProjectEntries(blueprint)
        val mainActivityPath = templateModule.getMainActivityPath(blueprint)

        val targetWorkspace = storageModule.findWorkspaceById(workspaceId)
        val workspaceTitle = targetWorkspace?.name ?: "Default Workspace"
        val isSafContentWorkspace = targetWorkspace != null &&
            targetWorkspace.isSaf &&
            !targetWorkspace.uriString.startsWith("file:")

        tabManager.clearAll()
        isOpenProjectBrowserActive = false
        selectedWorkspaceId = ""
        workspaceRelativePath = ""
        currentDirectoryPath = ""
        currentSearchQuery = ""
        builtApkRelPath = ""
        pendingApkInstallInfo = null

        if (isSafContentWorkspace) {
            transientBanner = "Creating project ${blueprint.projectName} in $workspaceTitle..."
            syncState(computeCompletions = false, forceCompletions = false)
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    storageModule.initializeAndActivateProject(
                        workspaceId,
                        blueprint,
                        entries,
                        mainActivityPath
                    )
                    val mainNode = storageModule.getNode(mainActivityPath)
                    val mainContent = if (mainNode != null) {
                        storageModule.readFile(mainNode.path)
                    } else {
                        entries.firstOrNull {
                            PrivateProjectStorageModule.normalizeRelativePath(it.relativePath) ==
                                PrivateProjectStorageModule.normalizeRelativePath(mainActivityPath)
                        }?.content.orEmpty()
                    }
                    withContext(Dispatchers.Main) {
                        val normMainPath = PrivateProjectStorageModule.normalizeRelativePath(mainActivityPath)
                        val mainFileName = normMainPath.substringAfterLast('/')
                        tabManager.openOrSelectTab(
                            mainNode?.path ?: normMainPath,
                            mainNode?.name ?: mainFileName,
                            mainNode?.extension ?: "java",
                            mainContent
                        )
                        isFileSheetVisible = false
                        transientBanner = "Project ${blueprint.projectName} created in $workspaceTitle"
                        syncState(computeCompletions = false, forceCompletions = false)
                        warmUpCompletionIndexAsync()
                    }
                } catch (t: Throwable) {
                    withContext(Dispatchers.Main) {
                        transientBanner = "Failed to create project: ${t.message ?: "Storage error"}"
                        syncState(computeCompletions = false, forceCompletions = false)
                    }
                }
            }
            return
        }

        storageModule.initializeAndActivateProject(workspaceId, blueprint, entries, mainActivityPath)

        val mainNode = storageModule.getNode(mainActivityPath)
        if (mainNode != null) {
            tabManager.openOrSelectTab(
                mainNode.path,
                mainNode.name,
                mainNode.extension,
                storageModule.readFile(mainNode.path)
            )
        }

        transientBanner = "Project ${blueprint.projectName} created in $workspaceTitle"
        syncState(computeCompletions = false, forceCompletions = false)
        warmUpCompletionIndexAsync()
    }

    fun closeActiveProject() {
        dismissLanguagePanel()
        if (storageModule.hasActiveProject()) {
            for (tab in tabManager.tabsSnapshot) {
                if (tab.isModified) {
                    storageModule.writeFile(tab.id, tab.content)
                }
            }
        }
        tabManager.clearAll()
        storageModule.closeActiveProject()
        isOpenProjectBrowserActive = false
        selectedWorkspaceId = ""
        workspaceRelativePath = ""
        currentDirectoryPath = ""
        currentSearchQuery = ""
        builtApkRelPath = ""
        pendingApkInstallInfo = null
        transientBanner = "Project closed"
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun openProjectBrowser() {
        isOpenProjectBrowserActive = true
        selectedWorkspaceId = ""
        workspaceRelativePath = ""
        isFileSheetVisible = true
        currentSheetPage = 0
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun closeProjectBrowser() {
        isOpenProjectBrowserActive = false
        selectedWorkspaceId = ""
        workspaceRelativePath = ""
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun selectWorkspaceInBrowser(workspaceId: String) {
        selectedWorkspaceId = workspaceId
        workspaceRelativePath = ""
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun enterWorkspaceDirectory(relativeDirPath: String) {
        workspaceRelativePath = PrivateProjectStorageModule.normalizeRelativePath(relativeDirPath)
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun navigateUpWorkspaceDirectory() {
        if (workspaceRelativePath.isNotEmpty()) {
            workspaceRelativePath = PrivateProjectStorageModule.extractParentPath(workspaceRelativePath)
        } else {
            selectedWorkspaceId = ""
        }
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun addSafWorkspaceUri(treeUri: android.net.Uri) {
        val added = storageModule.addSafWorkspace(getApplication(), treeUri)
        isOpenProjectBrowserActive = true
        if (added != null) {
            transientBanner = "Workspace added: ${added.name}"
        }
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun confirmOpenCurrentWorkspaceDirectory() {
        if (selectedWorkspaceId.isEmpty()) return
        if (storageModule.hasActiveProject()) {
            for (tab in tabManager.tabsSnapshot) {
                if (tab.isModified) {
                    storageModule.writeFile(tab.id, tab.content)
                }
            }
        }
        val opened = storageModule.openWorkspaceDirectoryAsProject(selectedWorkspaceId, workspaceRelativePath)
        if (!opened) return

        tabManager.clearAll()
        isOpenProjectBrowserActive = false
        selectedWorkspaceId = ""
        workspaceRelativePath = ""
        currentDirectoryPath = ""
        currentSearchQuery = ""
        val candidateApk = ProjectBuildToolchainModule.OUTPUT_APK_RELATIVE_PATH
        builtApkRelPath = if (storageModule.getNode(candidateApk) != null) candidateApk else ""
        pendingApkInstallInfo = null
        transientBanner = "Opened project ${storageModule.activeProjectName}"
        syncState(computeCompletions = false, forceCompletions = false)
        warmUpCompletionIndexAsync()
    }

    fun selectMavenRepository(repository: MavenRepositorySource) {
        selectedRepo = repository
        remoteCatalogItems = dependencyCatalog.getCatalogForRepository(repository, depSearchQuery)
            .takeIf { it.isNotEmpty() }
        syncState(computeCompletions = false, forceCompletions = false)
        triggerRemoteDependencySearch(repository, depSearchQuery)
    }

    fun updateDependencySearchQuery(query: String) {
        depSearchQuery = query
        remoteCatalogItems = null
        syncState(computeCompletions = false, forceCompletions = false)
        val trimmed = query.trim()
        if (trimmed.isEmpty() || trimmed.length >= 2) {
            triggerRemoteDependencySearch(selectedRepo, trimmed)
        } else {
            remoteQueryJob?.cancel()
            isQueryingRemoteDeps = false
            syncState(computeCompletions = false, forceCompletions = false)
        }
    }

    private fun triggerRemoteDependencySearch(repo: MavenRepositorySource, query: String) {
        remoteQueryJob?.cancel()
        isQueryingRemoteDeps = true
        syncState(computeCompletions = false, forceCompletions = false)

        remoteQueryJob = viewModelScope.launch {
            val merged = withContext(Dispatchers.IO) {
                dependencyCatalog.queryRepositoryWithRemoteIndex(repo, query)
            }
            remoteCatalogItems = merged
            isQueryingRemoteDeps = false
            syncState(computeCompletions = false, forceCompletions = false)
        }
    }

    fun toggleDependency(item: DependencyArtifactItem, checked: Boolean) {
        if (!storageModule.hasActiveProject()) return
        val buildGradlePath = "app/build.gradle"
        val openBuildGradleTab = tabManager.tabsSnapshot.find { it.id == buildGradlePath }
        val currentContent = openBuildGradleTab?.content ?: storageModule.readFile(buildGradlePath)
        val updatedContent = dependencyPatcher.setDependencyChecked(currentContent, item, checked)
        storageModule.writeFile(buildGradlePath, updatedContent)

        if (openBuildGradleTab != null) {
            val previousActiveId = tabManager.activeTabId
            tabManager.selectTab(buildGradlePath)
            tabManager.updateActiveBuffer(
                updatedContent,
                openBuildGradleTab.cursorIndex.coerceIn(0, updatedContent.length)
            )
            tabManager.markTabSaved(buildGradlePath)
            if (previousActiveId.isNotEmpty() && previousActiveId != buildGradlePath) {
                tabManager.selectTab(previousActiveId)
            }
        }

        val filesDir = getApplication<Application>().filesDir
        val projectRoot = storageModule.activeProjectRootDir
        completionEngine.librarySymbolIndexer.setAppFilesDir(filesDir)
        if (!checked) {
            completionEngine.librarySymbolIndexer.evictDependencyModule(projectRoot, item.moduleKey)
        }

        transientBanner = if (checked) {
            "Added ${item.coordinate} — downloading classes for autocomplete..."
        } else {
            "Removed ${item.moduleKey} from app/build.gradle"
        }
        syncState(computeCompletions = false, forceCompletions = false)

        if (checked && completionMode == CompletionEngineMode.INTERNAL) {
            val coordinate = item.coordinate
            val artifactId = item.artifactId
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val indexedCount = completionEngine.librarySymbolIndexer
                        .prefetchAndIndexDependency(filesDir, projectRoot, coordinate)
                    if (indexedCount > 0) {
                        withContext(Dispatchers.Main) {
                            transientBanner = "Indexed $indexedCount classes from $artifactId for autocomplete"
                            _uiState.value = _uiState.value.copy(statusBannerMessage = transientBanner)
                            if (tabManager.activeTab != null && _uiState.value.completionPrefix.isNotEmpty()) {
                                syncEditorTypingStateAsync(computeCompletions = true, forceCompletions = false)
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    fun openBuildGradleInEditor() {
        if (!storageModule.hasActiveProject()) return
        openFileInTab("app/build.gradle")
    }

    fun setBuildEngine(kind: EngineKind) {
        BuildEngineManager.getInstance().activeEngineKind = kind
        transientBanner = "Switched to ${kind.title}"
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun toggleBuildEngine() {
        val current = BuildEngineManager.getInstance().activeEngineKind
        val next = if (current == EngineKind.NATIVE_OPENJDK_JNI) {
            EngineKind.IN_PROCESS_BYTECODE
        } else {
            EngineKind.NATIVE_OPENJDK_JNI
        }
        setBuildEngine(next)
    }

    fun saveActiveFile() {
        val active = tabManager.activeTab ?: return
        storageModule.writeFile(active.id, active.content)
        tabManager.markTabSaved(active.id)
        transientBanner = "Saved ${active.title}"
        syncState(computeCompletions = false, forceCompletions = false)
        if (active.id == "app/build.gradle") {
            warmUpCompletionIndexAsync()
        }
    }

    fun saveAllOpenFiles() {
        val tabs = tabManager.tabsSnapshot
        if (tabs.isEmpty()) return
        var buildGradleSaved = false
        for (tab in tabs) {
            storageModule.writeFile(tab.id, tab.content)
            if (tab.id == "app/build.gradle") {
                buildGradleSaved = true
            }
        }
        tabManager.markAllTabsSaved()
        transientBanner = "Saved all ${tabs.size} open file(s)"
        syncState(computeCompletions = false, forceCompletions = false)
        if (buildGradleSaved) {
            warmUpCompletionIndexAsync()
        }
    }

    fun runProjectBuild() {
        if (isBuildRunning) return
        if (!storageModule.hasActiveProject()) {
            isFileSheetVisible = true
            currentSheetPage = 0
            syncState(computeCompletions = false, forceCompletions = false)
            return
        }

        for (tab in tabManager.tabsSnapshot) {
            storageModule.writeFile(tab.id, tab.content)
        }
        tabManager.markAllTabsSaved()

        val projectDir = storageModule.activeProjectRootDir ?: return
        val artifactTarget = storageModule.captureBuildArtifactTarget() ?: return
        val projName = storageModule.activeProjectName
        val appContext = getApplication<Application>()
        val filesDir = appContext.filesDir
        RuntimeTempManager.initAppDirs(filesDir, appContext.cacheDir)

        com.example.core.zsh.ZshManager.currentTerminalViewMode = 0
        isBuildRunning = true
        isFileSheetVisible = true
        currentSheetPage = 1

        val headerEntry = TerminalLogEntry(
            TerminalLogEntry.LineKind.COMMAND,
            "=== Building Project '$projName' (gradle assembleDebug) in ${projectDir.absolutePath} ==="
        )
        buildLogs = buildLogs + headerEntry
        buildTranscript = if (buildTranscript.isEmpty()) headerEntry.text else (buildTranscript + "\n" + headerEntry.text)
        syncState(computeCompletions = false, forceCompletions = false)

        val liveLogCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                buildLogs = buildLogs + entry
                buildTranscript = if (buildTranscript.isEmpty()) entry.text else (buildTranscript + "\n" + entry.text)
                _uiState.value = _uiState.value.copy(
                    terminalLogs = buildLogs,
                    terminalTranscript = buildTranscript
                )
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val openJdkManager = OpenJdk25ToolchainManager.getInstance()
                val gradleManager = GradleToolchainManager.getInstance()
                val sdkManager = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance()

                if (!openJdkManager.isJdkInstalled(filesDir)) {
                    val jdkOk = openJdkManager.installOpenJdk25(filesDir, liveLogCallback)
                    if (!jdkOk) {
                        withContext(Dispatchers.Main) {
                            isBuildRunning = false
                            transientBanner = "Build failed: OpenJDK 25 is not installed"
                            syncState(computeCompletions = false, forceCompletions = false)
                        }
                        return@launch
                    }
                }

                if (!gradleManager.isGradleInstalled(filesDir)) {
                    val gradleOk = gradleManager.installGradle(filesDir, null, liveLogCallback)
                    if (!gradleOk) {
                        withContext(Dispatchers.Main) {
                            isBuildRunning = false
                            transientBanner = "Build failed: Gradle 9.8.2 is not installed"
                            syncState(computeCompletions = false, forceCompletions = false)
                        }
                        return@launch
                    }
                }

                try {
                    val sdkDir = sdkManager.getAndroidSdkDir(filesDir)
                    val localProps = File(projectDir, "local.properties")
                    if (!localProps.exists()) {
                        localProps.writeText("sdk.dir=${sdkDir.absolutePath}\n")
                    }
                } catch (_: Exception) {
                }

                val output = gradleManager.executeGradleCommand(
                    filesDir,
                    projectDir,
                    listOf("assembleDebug"),
                    liveLogCallback
                )

                val debugApk = File(projectDir, ProjectBuildToolchainModule.OUTPUT_APK_RELATIVE_PATH)
                val isSuccess = output.exitCode == 0 && debugApk.isFile && debugApk.length() > 0
                val exportError = if (isSuccess) publishDebugApk(artifactTarget, debugApk) else null

                completionEngine.librarySymbolIndexer.invalidateGradleCacheLookup()
                com.example.core.completion.RuntimeClassIntrospector.getInstance()
                    .indexPlatformAndroidJarIfPresent(filesDir)

                withContext(Dispatchers.Main) {
                    isBuildRunning = false
                    if (storageModule.isActiveBuildArtifactTarget(artifactTarget)) {
                        if (isSuccess && exportError == null) {
                            builtApkRelPath = ProjectBuildToolchainModule.OUTPUT_APK_RELATIVE_PATH
                            transientBanner = "Build succeeded (${debugApk.length()} bytes)"
                        } else if (isSuccess) {
                            builtApkRelPath = ""
                            transientBanner = "Build succeeded, but APK export failed: $exportError"
                        } else if (output.exitCode == 0) {
                            builtApkRelPath = ""
                            transientBanner = "Gradle completed, but no debug APK was found"
                            appendToBuildLog(TerminalLogEntry(TerminalLogEntry.LineKind.STDERR,
                                "Expected APK missing: ${debugApk.absolutePath}"))
                        } else {
                            builtApkRelPath = ""
                            transientBanner = "Build failed (exit code ${output.exitCode}) — check Build Logs"
                        }
                    }
                    syncState(computeCompletions = false, forceCompletions = false)
                    warmUpCompletionIndexAsync()
                }
            } catch (e: Exception) {
                val errEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, "Build execution error: ${e.message}")
                withContext(Dispatchers.Main) {
                    isBuildRunning = false
                    buildLogs = buildLogs + errEntry
                    buildTranscript = buildTranscript + "\n" + errEntry.text
                    transientBanner = "Build error: ${e.message}"
                    syncState(computeCompletions = false, forceCompletions = false)
                }
            }
        }
    }

    /** Called on the I/O dispatcher after Gradle has finished writing the APK. */
    private suspend fun publishDebugApk(
        target: PrivateProjectStorageModule.BuildArtifactTarget,
        apk: File
    ): String? {
        return try {
            // SAF mirrors are shared by project name in the existing storage implementation.
            // Avoid exporting a different project's file if the user switched mid-build.
            if (!withContext(Dispatchers.Main) { storageModule.isActiveBuildArtifactTarget(target) }) {
                throw java.io.IOException("Active project changed during build; export skipped")
            }
            storageModule.publishBuildArtifact(target, apk, ProjectBuildToolchainModule.OUTPUT_APK_RELATIVE_PATH)
            if (target.isShared) {
                withContext(Dispatchers.Main) {
                    appendToBuildLog(TerminalLogEntry(TerminalLogEntry.LineKind.SUCCESS,
                        "[APK export] Verified shared output: ${ProjectBuildToolchainModule.OUTPUT_APK_RELATIVE_PATH}"))
                }
            }
            null
        } catch (e: Exception) {
            val message = e.message ?: "Unknown shared-storage error"
            withContext(Dispatchers.Main) {
                appendToBuildLog(TerminalLogEntry(TerminalLogEntry.LineKind.STDERR,
                    "[APK export] $message; original APK retained at ${apk.absolutePath}"))
            }
            message
        }
    }

    private fun appendToBuildLog(entry: TerminalLogEntry) {
        ZshManager.currentTerminalViewMode = 0
        buildLogs = buildLogs + entry
        buildTranscript = if (buildTranscript.isEmpty()) entry.text else (buildTranscript + "\n" + entry.text)
        _uiState.value = _uiState.value.copy(
            terminalLogs = buildLogs,
            terminalTranscript = buildTranscript
        )
    }

    fun installOpenJdk25Toolchain(openSheet: Boolean = true) {
        if (isOpenJdk25Installing) return
        isOpenJdk25Installing = true
        ZshManager.currentTerminalViewMode = 0
        if (openSheet) {
            isFileSheetVisible = true
            currentSheetPage = 1
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Downloading & Installing OpenJDK 25 ==="
            )
        )
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val filesDir = appContext.filesDir

        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val success = OpenJdk25ToolchainManager.getInstance().installOpenJdk25(
                filesDir,
                logCallback
            )
            withContext(Dispatchers.Main) {
                isOpenJdk25Installing = false
                transientBanner = if (success) {
                    "OpenJDK 25 installed successfully!"
                } else {
                    "Failed to install OpenJDK 25. Check Build Log."
                }
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun uninstallOpenJdk25Toolchain() {
        if (isOpenJdk25Installing) return
        val filesDir = getApplication<Application>().filesDir
        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Uninstalling OpenJDK 25 ==="
            )
        )
        viewModelScope.launch(Dispatchers.IO) {
            val removed = OpenJdk25ToolchainManager.getInstance().uninstallOpenJdk25(filesDir, logCallback)
            withContext(Dispatchers.Main) {
                transientBanner = if (removed) "OpenJDK 25 removed" else "Failed to remove OpenJDK 25"
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun installZshToolchain(openSheet: Boolean = false) {
        if (isZshInstalling) return
        isZshInstalling = true
        ZshManager.currentTerminalViewMode = 0
        if (openSheet) {
            isFileSheetVisible = true
            currentSheetPage = 1
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Downloading & Installing Zsh 5.9.2 (ARM64) ==="
            )
        )
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            var success = false
            try {
                success = com.example.core.zsh.ZshManager.installZshPackageOnly(appContext) { msg ->
                    logCallback.onLog(TerminalLogEntry(TerminalLogEntry.LineKind.STDOUT, "[zsh] $msg"))
                }
            } catch (e: Exception) {
                logCallback.onLog(
                    TerminalLogEntry(
                        TerminalLogEntry.LineKind.STDERR,
                        "[zsh] Failed to install Zsh: ${e.message}"
                    )
                )
            } finally {
                withContext(Dispatchers.Main) {
                    isZshInstalling = false
                    transientBanner = if (success) {
                        "Zsh 5.9.2 installed successfully!"
                    } else {
                        "Failed to install Zsh 5.9.2. Check Build Log."
                    }
                    syncState(computeCompletions = false, forceCompletions = false)
                }
            }
        }
    }

    fun uninstallZshToolchain() {
        if (isZshInstalling) return
        val filesDir = getApplication<Application>().filesDir
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Uninstalling Zsh 5.9.2 ==="
            )
        )
        viewModelScope.launch(Dispatchers.IO) {
            val removed = com.example.core.zsh.ZshManager.uninstallZsh(filesDir)
            withContext(Dispatchers.Main) {
                appendToBuildLog(
                    TerminalLogEntry(
                        if (removed) TerminalLogEntry.LineKind.SUCCESS else TerminalLogEntry.LineKind.STDERR,
                        if (removed) "[zsh] Uninstalled Zsh from Lumina" else "[zsh] Failed to uninstall Zsh 5.9.2"
                    )
                )
                transientBanner = if (removed) "Zsh 5.9.2 removed" else "Failed to remove Zsh 5.9.2"
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun installCurlToolchain(openSheet: Boolean = false) {
        if (isCurlInstalling) return
        isCurlInstalling = true
        ZshManager.currentTerminalViewMode = 0
        if (openSheet) {
            isFileSheetVisible = true
            currentSheetPage = 1
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Downloading & Installing curl (ARM64) ==="
            )
        )
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            var success = false
            try {
                success = com.example.core.zsh.ZshManager.installCurlIfNeeded(appContext) { msg ->
                    logCallback.onLog(TerminalLogEntry(TerminalLogEntry.LineKind.STDOUT, "[curl] $msg"))
                }
            } catch (e: Exception) {
                logCallback.onLog(
                    TerminalLogEntry(
                        TerminalLogEntry.LineKind.STDERR,
                        "[curl] Failed to install curl: ${e.message}"
                    )
                )
            } finally {
                withContext(Dispatchers.Main) {
                    isCurlInstalling = false
                    transientBanner = if (success) {
                        "curl installed successfully!"
                    } else {
                        "Failed to install curl. Check Build Log."
                    }
                    syncState(computeCompletions = false, forceCompletions = false)
                }
            }
        }
    }

    fun uninstallCurlToolchain() {
        if (isCurlInstalling) return
        val filesDir = getApplication<Application>().filesDir
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Uninstalling curl ==="
            )
        )
        viewModelScope.launch(Dispatchers.IO) {
            val removed = com.example.core.zsh.ZshManager.uninstallCurl(filesDir)
            withContext(Dispatchers.Main) {
                appendToBuildLog(
                    TerminalLogEntry(
                        if (removed) TerminalLogEntry.LineKind.SUCCESS else TerminalLogEntry.LineKind.STDERR,
                        if (removed) "[curl] Uninstalled curl from Lumina" else "[curl] Failed to uninstall curl"
                    )
                )
                transientBanner = if (removed) "curl removed" else "Failed to remove curl"
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun installGitToolchain(openSheet: Boolean = false) {
        if (isGitInstalling) return
        isGitInstalling = true
        ZshManager.currentTerminalViewMode = 0
        if (openSheet) {
            isFileSheetVisible = true
            currentSheetPage = 1
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Downloading & Installing Git (ARM64) ==="
            )
        )
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            var success = false
            try {
                success = com.example.core.zsh.ZshManager.installGitIfNeeded(appContext) { msg ->
                    logCallback.onLog(TerminalLogEntry(TerminalLogEntry.LineKind.STDOUT, "[git] $msg"))
                }
            } catch (e: Exception) {
                logCallback.onLog(
                    TerminalLogEntry(
                        TerminalLogEntry.LineKind.STDERR,
                        "[git] Failed to install git: ${e.message}"
                    )
                )
            } finally {
                withContext(Dispatchers.Main) {
                    isGitInstalling = false
                    transientBanner = if (success) {
                        "Git installed successfully!"
                    } else {
                        "Failed to install Git. Check Build Log."
                    }
                    syncState(computeCompletions = false, forceCompletions = false)
                }
            }
        }
    }

    fun uninstallGitToolchain() {
        if (isGitInstalling) return
        val filesDir = getApplication<Application>().filesDir
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Uninstalling Git ==="
            )
        )
        viewModelScope.launch(Dispatchers.IO) {
            val removed = com.example.core.zsh.ZshManager.uninstallGit(filesDir)
            withContext(Dispatchers.Main) {
                appendToBuildLog(
                    TerminalLogEntry(
                        if (removed) TerminalLogEntry.LineKind.SUCCESS else TerminalLogEntry.LineKind.STDERR,
                        if (removed) "[git] Uninstalled Git from Lumina" else "[git] Failed to uninstall Git"
                    )
                )
                transientBanner = if (removed) "Git removed" else "Failed to remove Git"
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun runOpenJdk25ValidationSuite() {
        isFileSheetVisible = true
        currentSheetPage = 1
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val filesDir = appContext.filesDir
        val projectRootDir = storageModule.activeProjectRootDir

        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val report = OpenJdk25ToolchainManager.getInstance().runValidationSuite(
                filesDir,
                projectRootDir,
                logCallback
            )
            withContext(Dispatchers.Main) {
                transientBanner = if (report.allPassed) {
                    "OpenJDK 25 validation passed (${report.steps.count { it.passed }}/${report.steps.size})"
                } else {
                    "OpenJDK 25 validation completed with notes (${report.steps.count { it.passed }}/${report.steps.size})"
                }
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun installGradleToolchain(downloadUrl: String? = null, openSheet: Boolean = true) {
        if (isGradleInstalling) return
        isGradleInstalling = true
        ZshManager.currentTerminalViewMode = 0
        if (openSheet) {
            isFileSheetVisible = true
            currentSheetPage = 1
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Downloading & Installing Gradle 9.8.2 ==="
            )
        )
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val filesDir = appContext.filesDir

        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val success = GradleToolchainManager.getInstance().installGradle(
                filesDir,
                downloadUrl,
                logCallback
            )
            withContext(Dispatchers.Main) {
                isGradleInstalling = false
                transientBanner = if (success) {
                    "Gradle 9.8.2 installed successfully!"
                } else {
                    "Failed to install Gradle 9.8.2. Check Build Log."
                }
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun uninstallGradleToolchain() {
        if (isGradleInstalling) return
        val filesDir = getApplication<Application>().filesDir
        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Uninstalling Gradle 9.8.2 ==="
            )
        )
        viewModelScope.launch(Dispatchers.IO) {
            val removed = GradleToolchainManager.getInstance().uninstallGradle(filesDir, logCallback)
            withContext(Dispatchers.Main) {
                transientBanner = if (removed) "Gradle 9.8.2 removed" else "Failed to remove Gradle 9.8.2"
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun runGradleValidationSuite() {
        isFileSheetVisible = true
        currentSheetPage = 1
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val filesDir = appContext.filesDir
        val projectRootDir = storageModule.activeProjectRootDir

        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val report = GradleToolchainManager.getInstance().runValidationSuite(
                filesDir,
                projectRootDir,
                logCallback
            )
            withContext(Dispatchers.Main) {
                transientBanner = if (report.allPassed) {
                    "Gradle 9.8.2 validation passed (${report.steps.count { it.passed }}/${report.steps.size})"
                } else {
                    "Gradle 9.8.2 validation completed with notes (${report.steps.count { it.passed }}/${report.steps.size})"
                }
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun installAndroidSdkPackage(openSheet: Boolean = false) {
        if (isAndroidSdkInstalling) return
        isAndroidSdkInstalling = true
        ZshManager.currentTerminalViewMode = 0
        if (openSheet) {
            isFileSheetVisible = true
            currentSheetPage = 1
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Downloading & Installing Android SDK (API 36 & Build-Tools 36.0.0) ==="
            )
        )
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val filesDir = appContext.filesDir
        val sdkManager = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance()
        val jdkManager = OpenJdk25ToolchainManager.getInstance()

        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            if (!jdkManager.isJdkInstalled(filesDir)) {
                jdkManager.installOpenJdk25(filesDir, logCallback)
            }
            val sdkOk = sdkManager.downloadAndExtractAndroidSdk(filesDir, logCallback)
            val packagesOk = if (sdkOk) sdkManager.installSdkPackages(filesDir, logCallback) else false

            withContext(Dispatchers.Main) {
                isAndroidSdkInstalling = false
                transientBanner = if (sdkOk && packagesOk) {
                    "Android SDK installed successfully!"
                } else {
                    "Android SDK installation completed with notes. Check Build Log."
                }
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun uninstallAndroidSdkPackage() {
        if (isAndroidSdkInstalling) return
        val filesDir = getApplication<Application>().filesDir
        val sdkManager = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance()
        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Uninstalling Android SDK ==="
            )
        )
        viewModelScope.launch(Dispatchers.IO) {
            val removed = sdkManager.uninstallAndroidSdk(filesDir, logCallback)
            withContext(Dispatchers.Main) {
                transientBanner = if (removed) "Android SDK removed" else "Failed to remove Android SDK"
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun installAapt2Package(openSheet: Boolean = false) {
        if (isAapt2Installing) return
        isAapt2Installing = true
        ZshManager.currentTerminalViewMode = 0
        if (openSheet) {
            isFileSheetVisible = true
            currentSheetPage = 1
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Downloading & Installing AAPT2 2.20 (ARM64) ==="
            )
        )
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val filesDir = appContext.filesDir
        val sdkManager = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance()

        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val aapt2Ok = sdkManager.downloadAndExtractAapt2(filesDir, logCallback)
            withContext(Dispatchers.Main) {
                isAapt2Installing = false
                transientBanner = if (aapt2Ok) {
                    "AAPT2 installed successfully!"
                } else {
                    "Failed to install AAPT2. Check Build Log."
                }
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun uninstallAapt2Package() {
        if (isAapt2Installing) return
        val filesDir = getApplication<Application>().filesDir
        val sdkManager = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance()
        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }
        appendToBuildLog(
            TerminalLogEntry(
                TerminalLogEntry.LineKind.COMMAND,
                "=== [Package Manager] Uninstalling AAPT2 ==="
            )
        )
        viewModelScope.launch(Dispatchers.IO) {
            val removed = sdkManager.uninstallAapt2(filesDir, logCallback)
            withContext(Dispatchers.Main) {
                transientBanner = if (removed) "AAPT2 removed" else "Failed to remove AAPT2"
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun installAndroidSdkAndAapt2(openSheet: Boolean = true) {
        if (isAndroidSdkInstalling || isAapt2Installing) return
        isAndroidSdkInstalling = true
        isAapt2Installing = true
        ZshManager.currentTerminalViewMode = 0
        if (openSheet) {
            isFileSheetVisible = true
            currentSheetPage = 1
        }
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val filesDir = appContext.filesDir
        val sdkManager = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance()

        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                appendToBuildLog(entry)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val sdkOk = sdkManager.downloadAndExtractAndroidSdk(filesDir, logCallback)
            val packagesOk = if (sdkOk) sdkManager.installSdkPackages(filesDir, logCallback) else false
            val aapt2Ok = sdkManager.downloadAndExtractAapt2(filesDir, logCallback)

            withContext(Dispatchers.Main) {
                isAndroidSdkInstalling = false
                isAapt2Installing = false
                transientBanner = if (sdkOk && packagesOk && aapt2Ok) {
                    "Android SDK & AAPT2 installed successfully!"
                } else {
                    "Android SDK / AAPT2 installation completed with notes. Check terminal log."
                }
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun runApkSmokeTest() {
        if (isSmokeTestRunning) return
        isSmokeTestRunning = true
        isFileSheetVisible = true
        currentSheetPage = 1
        syncState(computeCompletions = false, forceCompletions = false)

        val appContext = getApplication<Application>()
        val filesDir = appContext.filesDir
        val sdkManager = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance()

        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                buildLogs = buildLogs + entry
                buildTranscript = if (buildTranscript.isEmpty()) entry.text else (buildTranscript + "\n" + entry.text)
                _uiState.value = _uiState.value.copy(
                    terminalLogs = buildLogs,
                    terminalTranscript = buildTranscript
                )
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val result = sdkManager.runSmokeTestBuild(filesDir, logCallback)
            withContext(Dispatchers.Main) {
                isSmokeTestRunning = false
                if (result.success && result.apkFile != null) {
                    builtApkRelPath = ".temp/apk-smoke-test/app/build/outputs/apk/debug/app-debug.apk"
                    transientBanner = "APK Smoke Test succeeded! app-debug.apk generated."
                } else {
                    transientBanner = "APK Smoke Test failed: ${result.message}"
                }
                syncState(computeCompletions = false, forceCompletions = false)
            }
        }
    }

    fun runInteractiveShellCommand(rawCommand: String) {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return

        val appContext = getApplication<Application>()
        val filesDir = appContext.filesDir
        val nativeDir = File(appContext.applicationInfo.nativeLibraryDir)
        val userHomeDir = ZshManager.getUserHomeDir(filesDir)
        val currentCwd = interactiveShellCwd?.takeIf { it.exists() && it.isDirectory }
            ?: storageModule.activeProjectRootDir
            ?: userHomeDir
        val terminalProjectRoot = storageModule.activeProjectRootDir
        val terminalArtifactTarget = if (terminalProjectRoot != null &&
            runCatching { terminalProjectRoot.canonicalFile == currentCwd.canonicalFile }.getOrDefault(false)) {
            storageModule.captureBuildArtifactTarget()
        } else null

        if (trimmed == "ide" || trimmed.startsWith("ide ")) {
            val cmdEntry = TerminalLogEntry(TerminalLogEntry.LineKind.COMMAND, "$ " + trimmed)
            buildLogs = buildLogs + cmdEntry
            buildTranscript = if (buildTranscript.isEmpty()) cmdEntry.text else (buildTranscript + "\n" + cmdEntry.text)
            val arg = trimmed.removePrefix("ide").trim()
            if (arg.isEmpty()) {
                val usageEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, "Usage: ide <path/to/file>")
                buildLogs = buildLogs + usageEntry
                buildTranscript = buildTranscript + "\n" + usageEntry.text
                transientBanner = "Usage: ide <path/to/file>"
                syncState(computeCompletions = false, forceCompletions = false)
                return
            }
            openFileFromTerminalCommand(arg, currentCwd)
            return
        }

        if (trimmed == "devbin-openjdk25 --validate-all" || trimmed == "validate-openjdk25" || trimmed == "test-openjdk25") {
            runOpenJdk25ValidationSuite()
            return
        }

        if (trimmed == "devbin-openjdk25 --install" || trimmed == "install-openjdk25") {
            installOpenJdk25Toolchain()
            return
        }

        if (trimmed == "devbin-gradle --validate-all" || trimmed == "validate-gradle" || trimmed == "test-gradle") {
            runGradleValidationSuite()
            return
        }

        if (trimmed == "devbin-gradle --install" || trimmed == "install-gradle") {
            installGradleToolchain()
            return
        }

        if (trimmed == "devbin-android-sdk --install" || trimmed == "install-android-sdk") {
            installAndroidSdkAndAapt2()
            return
        }

        if (trimmed == "devbin-smoke-test" || trimmed == "smoke-test" || trimmed == "run-smoke-test") {
            runApkSmokeTest()
            return
        }

        val cmdEntry = TerminalLogEntry(TerminalLogEntry.LineKind.COMMAND, "$ " + trimmed)
        buildLogs = buildLogs + cmdEntry
        buildTranscript = if (buildTranscript.isEmpty()) cmdEntry.text else (buildTranscript + "\n" + cmdEntry.text)
        syncState(computeCompletions = false, forceCompletions = false)

        val logCallback = LiveBuildLogCallback { entry ->
            viewModelScope.launch(Dispatchers.Main) {
                buildLogs = buildLogs + entry
                buildTranscript = if (buildTranscript.isEmpty()) entry.text else (buildTranscript + "\n" + entry.text)
                _uiState.value = _uiState.value.copy(
                    terminalLogs = buildLogs,
                    terminalTranscript = buildTranscript
                )
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val openJdkManager = OpenJdk25ToolchainManager.getInstance()
                val gradleManager = GradleToolchainManager.getInstance()
                val javaHome = openJdkManager.getJavaHome(filesDir)

                if ((trimmed.startsWith("java") || trimmed.startsWith("javac") || trimmed.startsWith("jar") || trimmed.startsWith("jshell"))
                        && !openJdkManager.isJdkInstalled(filesDir)) {
                    val installed = openJdkManager.installOpenJdk25(filesDir, logCallback)
                    if (!installed) {
                        val failEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, "Cannot execute '$trimmed': OpenJDK 25 installation failed.")
                        withContext(Dispatchers.Main) {
                            buildLogs = buildLogs + failEntry
                            buildTranscript = buildTranscript + "\n" + failEntry.text
                            syncState(computeCompletions = false, forceCompletions = false)
                        }
                        return@launch
                    }
                }

                if ((trimmed.startsWith("gradle") || trimmed.startsWith("./gradlew") || trimmed.startsWith("gradlew"))
                        && !gradleManager.isGradleInstalled(filesDir)) {
                    val installed = gradleManager.installGradle(filesDir, null, logCallback)
                    if (!installed) {
                        val failEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, "Cannot execute '$trimmed': Gradle 9.8.2 installation failed.")
                        withContext(Dispatchers.Main) {
                            buildLogs = buildLogs + failEntry
                            buildTranscript = buildTranscript + "\n" + failEntry.text
                            syncState(computeCompletions = false, forceCompletions = false)
                        }
                        return@launch
                    }
                }

                if (trimmed == "gradle" || trimmed.startsWith("gradle ")) {
                    val rawArgs = if (trimmed == "gradle") {
                        emptyList()
                    } else {
                        trimmed.substring(7).trim().split("\\s+".toRegex()).filter { it.isNotEmpty() }
                    }
                    if (storageModule.hasActiveProject()) {
                        withContext(Dispatchers.Main) {
                            for (tab in tabManager.tabsSnapshot) {
                                storageModule.writeFile(tab.id, tab.content)
                            }
                            tabManager.markAllTabsSaved()
                            syncState(computeCompletions = false, forceCompletions = false)
                        }
                        try {
                            val sdkDir = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance().getAndroidSdkDir(filesDir)
                            val localProps = File(currentCwd, "local.properties")
                            if (!localProps.exists()) {
                                localProps.writeText("sdk.dir=${sdkDir.absolutePath}\n")
                            }
                        } catch (_: Exception) {
                        }
                    }
                    val output = gradleManager.executeGradleCommand(filesDir, currentCwd, rawArgs, logCallback)
                    val debugApk = File(currentCwd, ProjectBuildToolchainModule.OUTPUT_APK_RELATIVE_PATH)
                    val hasApk = output.exitCode == 0 && debugApk.isFile && debugApk.length() > 0
                    val exportError = if (hasApk && terminalArtifactTarget != null) {
                        publishDebugApk(terminalArtifactTarget, debugApk)
                    } else null
                    withContext(Dispatchers.Main) {
                        if (terminalArtifactTarget != null && storageModule.isActiveBuildArtifactTarget(terminalArtifactTarget)) {
                            if (hasApk && exportError == null) {
                                builtApkRelPath = ProjectBuildToolchainModule.OUTPUT_APK_RELATIVE_PATH
                            } else if (exportError != null) {
                                builtApkRelPath = ""
                                transientBanner = "Gradle succeeded, but APK export failed: $exportError"
                            }
                        }
                        syncState(computeCompletions = false, forceCompletions = false)
                    }
                    return@launch
                }

                if (trimmed == "cd" || trimmed.startsWith("cd ")) {
                    val targetPath = if (trimmed == "cd") "~" else trimmed.substring(3).trim().ifEmpty { "~" }
                    val resolvedDir = storageModule.resolveTerminalPathToFile(targetPath, currentCwd, userHomeDir)
                    val outEntry = if (resolvedDir != null && resolvedDir.exists() && resolvedDir.isDirectory) {
                        interactiveShellCwd = resolvedDir
                        TerminalLogEntry(TerminalLogEntry.LineKind.STDOUT, "[cwd] " + resolvedDir.absolutePath)
                    } else {
                        TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, "cd: no such file or directory: $targetPath")
                    }
                    withContext(Dispatchers.Main) {
                        buildLogs = buildLogs + outEntry
                        buildTranscript = buildTranscript + "\n" + outEntry.text
                        syncState(computeCompletions = false, forceCompletions = false)
                    }
                    return@launch
                }

                if ((trimmed == "curl" || trimmed.startsWith("curl "))
                        && !com.example.core.zsh.ZshManager.isCurlInstalled(filesDir)) {
                    try {
                        com.example.core.zsh.ZshManager.installCurlIfNeeded(appContext) { msg ->
                            logCallback.onLog(TerminalLogEntry(TerminalLogEntry.LineKind.STDOUT, "[curl] $msg"))
                        }
                    } catch (e: Exception) {
                        val failEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, "Cannot execute '$trimmed': curl installation failed (${e.message}).")
                        withContext(Dispatchers.Main) {
                            buildLogs = buildLogs + failEntry
                            buildTranscript = buildTranscript + "\n" + failEntry.text
                            syncState(computeCompletions = false, forceCompletions = false)
                        }
                        return@launch
                    }
                }

                if ((trimmed == "git" || trimmed.startsWith("git "))
                        && !com.example.core.zsh.ZshManager.isGitInstalled(filesDir)) {
                    try {
                        com.example.core.zsh.ZshManager.installGitIfNeeded(appContext) { msg ->
                            logCallback.onLog(TerminalLogEntry(TerminalLogEntry.LineKind.STDOUT, "[git] $msg"))
                        }
                    } catch (e: Exception) {
                        val failEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, "Cannot execute '$trimmed': git installation failed (${e.message}).")
                        withContext(Dispatchers.Main) {
                            buildLogs = buildLogs + failEntry
                            buildTranscript = buildTranscript + "\n" + failEntry.text
                            syncState(computeCompletions = false, forceCompletions = false)
                        }
                        return@launch
                    }
                }

                val customEnv = HashMap<String, String>()
                if (!openJdkManager.isJdkInstalled(filesDir)) {
                    val virtualPrefix = File(filesDir, "usr")
                    val virtualBin = File(virtualPrefix, "bin")
                    val virtualLib = File(virtualPrefix, "lib")
                    val virtualJvm = File(virtualLib, "jvm/java-17-openjdk")
                    val virtualJvmBin = File(virtualJvm, "bin")
                    customEnv["PREFIX"] = virtualPrefix.absolutePath
                    customEnv["TERMUX_PREFIX"] = virtualPrefix.absolutePath
                    customEnv["JAVA_HOME"] = virtualJvm.absolutePath
                    customEnv["PATH"] = virtualJvmBin.absolutePath + ":" + virtualBin.absolutePath + ":/system/bin"
                    customEnv["LD_LIBRARY_PATH"] = nativeDir.absolutePath + ":" + virtualLib.absolutePath + ":" + File(virtualJvm, "lib").absolutePath + ":" + File(virtualJvm, "lib/server").absolutePath
                }

                val pb = ToolchainProcessBuilder.create(currentCwd, customEnv, "/system/bin/sh", "-c", trimmed)
                pb.redirectErrorStream(true)

                val process = pb.start()
                val reader = java.io.BufferedReader(java.io.InputStreamReader(process.inputStream))
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val ln = line ?: ""
                    val entry = TerminalLogEntry(TerminalLogEntry.LineKind.STDOUT, ln)
                    withContext(Dispatchers.Main) {
                        buildLogs = buildLogs + entry
                        buildTranscript = buildTranscript + "\n" + ln
                        syncState(computeCompletions = false, forceCompletions = false)
                    }
                }
                val exitCode = process.waitFor()
                val exitEntry = TerminalLogEntry(
                    if (exitCode == 0) TerminalLogEntry.LineKind.SUCCESS else TerminalLogEntry.LineKind.STDERR,
                    "[Process exited with code $exitCode]"
                )
                withContext(Dispatchers.Main) {
                    buildLogs = buildLogs + exitEntry
                    buildTranscript = buildTranscript + "\n" + exitEntry.text
                    ZshManager.pollAndDispatchIdeOpenRequests(filesDir)
                    syncState(computeCompletions = false, forceCompletions = false)
                }
            } catch (e: Exception) {
                val errEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, "Error executing command: ${e.message}")
                withContext(Dispatchers.Main) {
                    buildLogs = buildLogs + errEntry
                    buildTranscript = buildTranscript + "\n" + errEntry.text
                    syncState(computeCompletions = false, forceCompletions = false)
                }
            }
        }
    }

    fun openApkOutputFolder() {
        if (!storageModule.hasActiveProject()) return
        val folderPath = if (builtApkRelPath.isNotEmpty()) {
            PrivateProjectStorageModule.extractParentPath(builtApkRelPath)
        } else {
            ApkInstallModule.DEFAULT_APK_OUTPUT_FOLDER
        }
        currentDirectoryPath = folderPath
        currentSearchQuery = ""
        currentSheetPage = 0
        isFileSheetVisible = true
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun promptInstallApk(apkRelativePath: String) {
        launchSystemInstaller(apkRelativePath)
    }

    fun launchSystemInstaller(apkRelativePath: String) {
        val projectRoot = storageModule.activeProjectRootDir ?: return
        pendingApkInstallInfo = null
        apkInstaller.launchSystemPackageInstaller(
            getApplication(),
            projectRoot,
            apkRelativePath
        )
        transientBanner = null
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun dismissApkInstallDialog() {
        pendingApkInstallInfo = null
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun enterDirectory(relativeDirPath: String) {
        currentDirectoryPath = PrivateProjectStorageModule.normalizeRelativePath(relativeDirPath)
        currentSearchQuery = ""
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun navigateUpDirectory() {
        currentDirectoryPath = PrivateProjectStorageModule.extractParentPath(currentDirectoryPath)
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun onSheetPageChanged(page: Int) {
        val clamped = page.coerceIn(0, 2)
        if (currentSheetPage == clamped && _uiState.value.activeSheetPage == clamped) return
        currentSheetPage = clamped
        _uiState.value = _uiState.value.copy(activeSheetPage = clamped)
        if (clamped == 2 && remoteCatalogItems.isNullOrEmpty() && !isQueryingRemoteDeps) {
            triggerRemoteDependencySearch(selectedRepo, depSearchQuery)
        }
    }

    fun onPinchZoom(pinchFactor: Float) {
        val nextScale = zoomController.applyFactor(currentZoomScale, pinchFactor)
        if (nextScale != currentZoomScale) {
            currentZoomScale = nextScale
            _uiState.value = _uiState.value.copy(
                editorZoomScale = currentZoomScale,
                editorZoomPercent = zoomController.toPercentage(currentZoomScale)
            )
        }
    }

    fun resetEditorZoom() {
        currentZoomScale = zoomController.reset()
        transientBanner = "Editor zoom reset to 100%"
        _uiState.value = _uiState.value.copy(
            editorZoomScale = currentZoomScale,
            editorZoomPercent = zoomController.toPercentage(currentZoomScale),
            statusBannerMessage = transientBanner
        )
    }

    fun openFileFromTerminalCommand(rawPath: String, baseCwd: File? = null): Boolean {
        val filesDir = getApplication<Application>().filesDir
        val userHomeDir = ZshManager.getUserHomeDir(filesDir)
        val effectiveCwd = baseCwd
            ?: interactiveShellCwd?.takeIf { it.exists() && it.isDirectory }
            ?: storageModule.activeProjectRootDir
            ?: userHomeDir

        val resolvedFile = storageModule.resolveTerminalPathToFile(rawPath, effectiveCwd, userHomeDir)
        if (resolvedFile == null || !resolvedFile.exists()) {
            val msg = "ide: file not found: $rawPath"
            val errEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, msg)
            buildLogs = buildLogs + errEntry
            buildTranscript = if (buildTranscript.isEmpty()) msg else (buildTranscript + "\n" + msg)
            transientBanner = msg
            syncState(computeCompletions = false, forceCompletions = false)
            return false
        }

        if (resolvedFile.isDirectory) {
            val msg = "ide: '$rawPath' is a directory (please specify a text file)"
            val errEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, msg)
            buildLogs = buildLogs + errEntry
            buildTranscript = if (buildTranscript.isEmpty()) msg else (buildTranscript + "\n" + msg)
            transientBanner = msg
            syncState(computeCompletions = false, forceCompletions = false)
            return false
        }

        if (!resolvedFile.isFile || !resolvedFile.canRead()) {
            val msg = "ide: cannot read file: $rawPath"
            val errEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, msg)
            buildLogs = buildLogs + errEntry
            buildTranscript = if (buildTranscript.isEmpty()) msg else (buildTranscript + "\n" + msg)
            transientBanner = msg
            syncState(computeCompletions = false, forceCompletions = false)
            return false
        }

        if (PrivateProjectStorageModule.isBinaryFile(resolvedFile)) {
            val msg = "ide: cannot open '${resolvedFile.name}' — binary file is not allowed in the text editor"
            val errEntry = TerminalLogEntry(TerminalLogEntry.LineKind.STDERR, msg)
            buildLogs = buildLogs + errEntry
            buildTranscript = if (buildTranscript.isEmpty()) msg else (buildTranscript + "\n" + msg)
            transientBanner = msg
            syncState(computeCompletions = false, forceCompletions = false)
            return false
        }

        val tabPath = storageModule.toEditorTabPath(resolvedFile)
        val node = storageModule.getNode(tabPath) ?: return false

        val previousActive = tabManager.activeTab
        if (previousActive != null && previousActive.isModified) {
            storageModule.writeFile(previousActive.id, previousActive.content)
            tabManager.markTabSaved(previousActive.id)
        }

        val content = storageModule.readFile(node.path)
        tabManager.openOrSelectTab(node.path, node.name, node.extension, content)
        val isJavaFile = node.extension.equals("java", ignoreCase = true) || node.path.endsWith(".java")
        if (isJavaFile && content.length <= 12_000) {
            completionEngine.librarySymbolIndexer.updateInMemorySource(node.path, content)
        }
        if (!node.path.startsWith("/")) {
            currentDirectoryPath = node.parentPath
        }
        storageModule.setLastOpenFileRelativePath(node.path)

        val okMsg = "Opened in IDE editor: ${node.path}"
        val okEntry = TerminalLogEntry(TerminalLogEntry.LineKind.SUCCESS, okMsg)
        buildLogs = buildLogs + okEntry
        buildTranscript = if (buildTranscript.isEmpty()) okMsg else (buildTranscript + "\n" + okMsg)

        isFileSheetVisible = false
        currentScreen = DevBinActiveScreen.WORKSPACE
        transientBanner = "Opened ${node.name} in editor"
        syncState(computeCompletions = false, forceCompletions = false)
        return true
    }

    fun openFileInTab(path: String) {
        val node = storageModule.getNode(path) ?: return
        if (node.isDirectory) {
            enterDirectory(node.path)
            return
        }
        if (node.extension.equals("apk", ignoreCase = true)) {
            launchSystemInstaller(node.path)
            return
        }
        val filesDir = getApplication<Application>().filesDir
        val resolvedFile = storageModule.resolveTerminalPathToFile(
            node.path,
            storageModule.activeProjectRootDir,
            ZshManager.getUserHomeDir(filesDir)
        )
        if (resolvedFile != null && PrivateProjectStorageModule.isBinaryFile(resolvedFile)) {
            transientBanner = "Cannot open binary file '${node.name}' in text editor"
            syncState(computeCompletions = false, forceCompletions = false)
            return
        }
        val previousActive = tabManager.activeTab
        if (previousActive != null && previousActive.isModified) {
            storageModule.writeFile(previousActive.id, previousActive.content)
            tabManager.markTabSaved(previousActive.id)
        }
        val content = storageModule.readFile(node.path)
        tabManager.openOrSelectTab(node.path, node.name, node.extension, content)
        if (node.extension.equals("java", ignoreCase = true) && content.length <= 12_000) {
            completionEngine.librarySymbolIndexer.updateInMemorySource(node.path, content)
        }
        storageModule.setLastOpenFileRelativePath(node.path)
        isFileSheetVisible = false
        currentScreen = DevBinActiveScreen.WORKSPACE
        transientBanner = null
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun selectTab(tabId: String) {
        val previousActive = tabManager.activeTab
        if (previousActive != null && previousActive.isModified && storageModule.hasActiveProject()) {
            storageModule.writeFile(previousActive.id, previousActive.content)
            tabManager.markTabSaved(previousActive.id)
        }
        tabManager.selectTab(tabId)
        storageModule.setLastOpenFileRelativePath(tabId)
        transientBanner = null
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun closeTab(tabId: String) {
        tabManager.closeTab(tabId)
        storageModule.setLastOpenFileRelativePath(tabManager.activeTabId)
        transientBanner = null
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun onCodeAndCursorEdited(newText: String, newCursorIndex: Int) {
        val active = tabManager.activeTab ?: return
        val oldText = active.content
        val oldCursor = active.cursorIndex
        val textChanged = oldText != newText
        if (textChanged) {
            val safeCursor = newCursorIndex.coerceIn(0, newText.length)
            val adjusted = if (active.extension.equals("java", ignoreCase = true) && newText.length == oldText.length + 1 && safeCursor > 0 &&
                (newText[safeCursor - 1] == '\n' || newText[safeCursor - 1] == '}')
            ) {
                sourceFormatter.applySmartTypingAdjustments(
                    oldText,
                    oldCursor,
                    oldCursor,
                    newText,
                    safeCursor,
                    active.id
                )
            } else {
                JavaSourceFormatter.EditTransformResult(newText, safeCursor, false)
            }
            tabManager.updateActiveBuffer(adjusted.text, adjusted.cursorIndex)
            transientBanner = null
            syncEditorTypingStateAsync(computeCompletions = true, forceCompletions = false)
        } else {
            val safeCursor = newCursorIndex.coerceIn(0, newText.length)
            if (oldCursor == safeCursor) return
            tabManager.updateActiveBuffer(newText, safeCursor)
            // Cursor-only movement can enter/leave a call or change its active argument.
            syncEditorTypingStateAsync(computeCompletions = false, forceCompletions = false)
        }
    }

    fun insertSymbolOrSnippet(symbolText: String) {
        val active = tabManager.activeTab ?: return
        val currentText = active.content
        val safeCursor = active.cursorIndex.coerceIn(0, currentText.length)

        val effectiveSymbol = if (symbolText == "    ") {
            FormatConfig.detectFromSource(currentText, active.id).indentUnit
        } else {
            symbolText
        }

        val autoPair = when (effectiveSymbol) {
            "{" -> "{}" to 1
            "(" -> "()" to 1
            "[" -> "[]" to 1
            "\"" -> "\"\"" to 1
            else -> effectiveSymbol to effectiveSymbol.length
        }

        val rawUpdatedText = StringBuilder(currentText)
            .insert(safeCursor, autoPair.first)
            .toString()
        val rawNextCursor = safeCursor + autoPair.second

        val adjusted = if (active.extension.equals("java", ignoreCase = true) && effectiveSymbol == "}") {
            sourceFormatter.applySmartTypingAdjustments(
                currentText,
                safeCursor,
                safeCursor,
                rawUpdatedText,
                rawNextCursor,
                active.id
            )
        } else {
            JavaSourceFormatter.EditTransformResult(rawUpdatedText, rawNextCursor, false)
        }

        tabManager.updateActiveBuffer(adjusted.text, adjusted.cursorIndex)
        val xml = active.extension.equals("xml", ignoreCase = true)
        syncEditorTypingStateAsync(computeCompletions = xml || symbolText == ".", forceCompletions = !xml && symbolText == ".")
    }

    fun formatActiveJavaSource() {
        val active = tabManager.activeTab ?: return
        if (!active.extension.equals("java", ignoreCase = true)) return
        val detectedConfig = FormatConfig.detectFromSource(active.content, active.id)
        val result = sourceFormatter.formatWithCursor(
            active.content,
            active.cursorIndex,
            active.id,
            detectedConfig
        )
        tabManager.updateActiveBuffer(result.formattedText, result.updatedCursorIndex)
        transientBanner = "Formatted ${active.title}"
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun triggerCodeCompletion() {
        if (tabManager.activeTab == null) return
        syncEditorTypingStateAsync(computeCompletions = true, forceCompletions = true)
    }

    fun acceptCompletionCandidate(candidate: CompletionCandidate) {
        languageJob?.cancel()
        completionAnalysisJob?.cancel()
        val active = tabManager.activeTab ?: return
        val currentText = active.content
        val safeCursor = active.cursorIndex.coerceIn(0, currentText.length)
        if ((candidate is LspCompletionCandidate) != (completionMode == CompletionEngineMode.LSP)) return
        if (candidate is LspCompletionCandidate) {
            val edit = candidate.applyTo(currentText, safeCursor) ?: return
            tabManager.updateActiveBuffer(edit.text, edit.cursor)
            syncEditorTypingStateAsync(computeCompletions = false, forceCompletions = false)
            return
        }
        val replaceStart = if (active.extension.equals("xml", ignoreCase = true)) {
            resourceCompletion.xmlContext(currentText, safeCursor)?.start ?: return
        } else {
            completionEngine.extractPrefix(currentText, safeCursor).tokenStartIndex
        }.coerceIn(0, safeCursor)

        val updatedText = StringBuilder(currentText)
            .replace(replaceStart, safeCursor, candidate.insertText)
            .toString()

        val rawEndCursor = replaceStart + candidate.insertText.length
        val initialCursor = (rawEndCursor - candidate.cursorOffsetFromEnd).coerceIn(0, updatedText.length)

        val autoImportResult = if (active.extension.equals("java", ignoreCase = true) && candidate.hasRequiredImport()) {
            autoImportModule.ensureImported(updatedText, initialCursor, candidate.requiredImportFqcn)
        } else {
            JavaAutoImportModule.AutoImportResult(updatedText, initialCursor, false, "")
        }

        tabManager.updateActiveBuffer(autoImportResult.sourceCode, autoImportResult.cursorOffset)
        if (autoImportResult.isImportAdded) {
            transientBanner = "Auto-imported ${autoImportResult.importedFqcn}"
        }
        syncEditorTypingStateAsync(computeCompletions = false, forceCompletions = false)
    }

    fun dismissCompletion() {
        languageJob?.cancel()
        completionAnalysisJob?.cancel()
        _uiState.value = _uiState.value.copy(
            completionPrefix = "",
            completionCandidates = emptyList(),
            signatureHelp = null
        )
    }

    private fun warmUpCompletionIndexAsync() {
        if (completionMode != CompletionEngineMode.INTERNAL) return
        val filesDir = getApplication<Application>().filesDir
        val projectRoot = storageModule.activeProjectRootDir
        val enabledDeps = _uiState.value.enabledDependencyKeys
        val buildGradleContent = if (storageModule.hasActiveProject()) {
            tabManager.tabsSnapshot.find { it.id == "app/build.gradle" }?.content
                ?: storageModule.readFile("app/build.gradle")
        } else {
            ""
        }
        val enabledCoordinates = dependencyPatcher.parseEnabledCoordinates(buildGradleContent)

        viewModelScope.launch(Dispatchers.IO) {
            try {
                com.example.core.completion.RuntimeClassIntrospector.getInstance().getDiscoverableClassCandidates()
                com.example.core.completion.RuntimeClassIntrospector.getInstance().indexPlatformAndroidJarIfPresent(filesDir)
                completionEngine.librarySymbolIndexer.scanAvailableLibrarySymbols(projectRoot, enabledDeps)
                for (coord in enabledCoordinates) {
                    completionEngine.librarySymbolIndexer.prefetchAndIndexDependency(filesDir, projectRoot, coord)
                }
                completionEngine.librarySymbolIndexer.scanAvailableLibrarySymbols(projectRoot, enabledDeps)
            } catch (_: Exception) {
            }
        }
    }

    private fun editorCompletions(
        active: TabBufferItem,
        snapshot: AnalysisSnapshot,
        projectRoot: File?,
        enabledDeps: Set<String>,
        tabs: List<TabBufferItem>,
        namespace: String,
        force: Boolean
    ): Pair<String, List<CompletionCandidate>> {
        val content = active.content
        val cursor = active.cursorIndex
        val isXml = active.extension.equals("xml", ignoreCase = true)
        val isJava = active.extension.equals("java", ignoreCase = true)
        if (!isXml && !isJava) return "" to emptyList()
        val overlays by lazy {
            tabs.filter { it.isModified && (it.extension.equals("xml", true) ||
                it.title == "build.gradle" || it.title == "build.gradle.kts") }
                .associate { it.id to it.content }
        }
        if (isXml) {
            val ctx = resourceCompletion.xmlContext(content, cursor) ?: return "" to emptyList()
            val resources = resourceIndex.snapshot(projectRoot, overlays, namespace)
            return ctx.prefix to resourceCompletion.suggestXml(resources, active.id, content, cursor, force)
        }
        if (!JavaCompletionEngine.isCodePosition(content, cursor)) return "" to emptyList()
        val ctx = completionEngine.extractPrefix(content, cursor)
        val displayPrefix = ctx.prefix.ifEmpty { if (ctx.receiver.isEmpty()) "" else ctx.receiver + "." }
        if (ctx.receiver == "R" || ctx.receiver.startsWith("R.") ||
            ctx.receiver.endsWith(".R") || ctx.receiver.contains(".R.")) {
            val resources = resourceIndex.snapshot(projectRoot, overlays, namespace)
            val suggestions = resourceCompletion.suggestJava(resources, content, ctx.receiver, ctx.prefix)
            if (suggestions != null) return displayPrefix to suggestions
        }
        val javaCandidates = completionEngine.suggest(
            content, cursor, snapshot.symbols, projectRoot, enabledDeps, force
        )
        if (projectRoot != null && ctx.receiver.isEmpty() && ctx.prefix == "R") {
            val resources = resourceIndex.snapshot(projectRoot, overlays, namespace)
            val r = resourceCompletion.suggestResourceClass(resources, content)
            if (r != null) return displayPrefix to (listOf(r) + javaCandidates.filter { it.label != "R" }).take(80)
        }
        return displayPrefix to javaCandidates
    }

    private fun syncEditorTypingStateAsync(computeCompletions: Boolean, forceCompletions: Boolean) {
        val active = tabManager.activeTab ?: return
        val content = active.content
        val cursor = active.cursorIndex
        val tabId = active.id
        val isJavaTab = active.extension.equals("java", ignoreCase = true) || tabId.endsWith(".java")
        val projectRoot = storageModule.activeProjectRootDir
        val enabledDeps = _uiState.value.enabledDependencyKeys
        val namespace = storageModule.activePackageName

        val openTabsSnapshot = tabManager.tabsSnapshot
        val mode = completionMode

        // Preserve only still-valid suggestions during a single identifier insertion.
        val previous = _uiState.value
        val continuedPrefix = EditorAnalysisCache.continuedPrefix(previous, tabId, content, cursor, computeCompletions && isJavaTab && mode == CompletionEngineMode.INTERNAL)
        _uiState.value = previous.copy(
            openTabs = openTabsSnapshot,
            activeTabId = tabManager.activeTabId,
            activeFileName = active.title,
            activeCodeContent = content,
            activeCursorIndex = cursor,
            canUndo = tabManager.canUndoActive(),
            canRedo = tabManager.canRedoActive(),
            statusBannerMessage = transientBanner,
            completionPrefix = continuedPrefix.orEmpty(),
            completionCandidates = if (continuedPrefix == null) emptyList() else previous.completionCandidates.filter { it.label.startsWith(continuedPrefix, ignoreCase = true) },
            signatureHelp = if (isJavaTab && previous.activeTabId == tabId) previous.signatureHelp else null
        )

        scheduleLanguage(active, projectRoot, openTabsSnapshot, computeCompletions || forceCompletions)
        // 2. Compute AST analysis and dynamic code completion off the main thread
        completionAnalysisJob?.cancel()
        completionAnalysisJob = viewModelScope.launch(Dispatchers.Default) {
            if (!forceCompletions) {
                if (content.length > 20_000) {
                    kotlinx.coroutines.delay(140L)
                } else if (content.length > 4096) {
                    kotlinx.coroutines.delay(75L)
                }
            }

            ensureActive()
            val snapshot = if (isJavaTab) editorAnalysisCache.analyze(projectRoot, tabId, content, codeAnalyzer) {
                ensureActive()
                if (mode == CompletionEngineMode.INTERNAL) completionEngine.librarySymbolIndexer.updateInMemorySource(tabId, content)
            }
                else AnalysisSnapshot("", "", emptyList(), emptyList(), countLinesUpTo(content, content.length), 0, 0)
            ensureActive()
            val cursorLine = countLinesUpTo(content, cursor)
            val breadcrumb = if (isJavaTab) codeAnalyzer.resolveActiveScopeBreadcrumb(snapshot, cursorLine) else ""

            val (prefix, candidates) = if (mode == CompletionEngineMode.INTERNAL && (computeCompletions || forceCompletions)) {
                editorCompletions(active, snapshot, projectRoot, enabledDeps, openTabsSnapshot, namespace, forceCompletions)
            } else {
                "" to emptyList()
            }

            val signatureHelp = if (mode == CompletionEngineMode.INTERNAL && isJavaTab) completionEngine.signatureHelp(
                content, cursor, snapshot.symbols, projectRoot, enabledDeps
            ) else null

            withContext(Dispatchers.Main) {
                val latestActive = tabManager.activeTab
                if (completionMode == mode && latestActive != null && latestActive.id == tabId && latestActive.content == content &&
                    latestActive.cursorIndex == cursor && storageModule.activeProjectRootDir == projectRoot) {
                    localSnapshot = snapshot
                    val mergedSnapshot = withLanguageDiagnostics(snapshot, latestActive, projectRoot)
                    val cur = _uiState.value
                    if (cur.analysisSnapshot != mergedSnapshot ||
                        cur.scopeBreadcrumb != breadcrumb ||
                        (mode == CompletionEngineMode.INTERNAL &&
                            (cur.completionPrefix != prefix ||
                            cur.completionCandidates != candidates ||
                            cur.signatureHelp != signatureHelp))
                    ) {
                        _uiState.value = cur.copy(
                            analysisSnapshot = mergedSnapshot,
                            scopeBreadcrumb = breadcrumb,
                            completionPrefix = if (mode == CompletionEngineMode.INTERNAL) prefix else cur.completionPrefix,
                            completionCandidates = if (mode == CompletionEngineMode.INTERNAL) candidates else cur.completionCandidates,
                            signatureHelp = if (mode == CompletionEngineMode.INTERNAL) signatureHelp else cur.signatureHelp
                        )
                    }
                }
            }
        }
    }

    private fun withLanguageDiagnostics(snapshot: AnalysisSnapshot, tab: TabBufferItem?, project: File?): AnalysisSnapshot {
        if (completionMode == CompletionEngineMode.INTERNAL) return snapshot
        val remote = languageDiagnostics
        val diagnostics = if (remote != null && tab != null && project?.canonicalFile == remote.root &&
            tab.id == remote.tab && tab.content == remote.text) remote.issues else emptyList()
        return AnalysisSnapshot(snapshot.packageName, snapshot.primaryTypeName, snapshot.symbols, diagnostics,
            snapshot.lineCount, snapshot.braceBalance, snapshot.parenBalance)
    }

    private fun scheduleLanguage(active: TabBufferItem?, project: File?, tabs: List<TabBufferItem>, complete: Boolean) {
        languageJob?.cancel()
        if (completionMode != CompletionEngineMode.LSP) return
        if (active == null || LanguageServer.forExtension(active.extension) == null) {
            _uiState.value = _uiState.value.copy(languageStatus = null)
        }
        languageJob = viewModelScope.launch {
            val job = coroutineContext[Job]!!
            if (complete) kotlinx.coroutines.delay(120)
            val server = active?.let { LanguageServer.forExtension(it.extension) }
            val retry = complete && server == LanguageServer.JAVA && project != null
            val deadline = android.os.SystemClock.elapsedRealtime() + 120_000
            var retriedReady = false
            while (job.isActive) {
                val result = languageMutex.withLock {
                    withContext(Dispatchers.IO) {
                        languageService.query(project, active, tabs, complete) { !job.isActive }
                    }
                }
                val latest = tabManager.activeTab
                if (completionMode != CompletionEngineMode.LSP || active == null || latest == null ||
                    latest.id != active.id || latest.content != active.content ||
                    latest.cursorIndex != active.cursorIndex || storageModule.activeProjectRootDir != project) return@launch
                if (result != null) {
                    val state = _uiState.value
                    _uiState.value = state.copy(
                        completionCandidates = if (complete) result.candidates else emptyList(),
                        completionPrefix = if (complete) result.prefix else "",
                        signatureHelp = result.signature
                    )
                    if (result.candidates.isNotEmpty() || !retry) return@launch
                    if (result.ready) {
                        if (retriedReady) return@launch
                        retriedReady = true
                    }
                } else if (!retry || server?.installed(getApplication<Application>().filesDir) != true) {
                    return@launch
                }
                if (android.os.SystemClock.elapsedRealtime() >= deadline) return@launch
                kotlinx.coroutines.delay(if (result == null) 15_000 else 1500)
            }
        }
    }

    fun setCompletionEngineMode(mode: CompletionEngineMode) {
        if (mode == completionMode) return
        completionMode = mode
        editorPreferences.edit().putString("completion_engine", mode.name).apply()
        completionAnalysisJob?.cancel()
        languageJob?.cancel()
        dismissLanguagePanel()
        languageDiagnostics = null
        _uiState.value = _uiState.value.copy(completionEngineMode = mode, languageStatus = null,
            completionCandidates = emptyList(), completionPrefix = "", signatureHelp = null)
        if (mode == CompletionEngineMode.INTERNAL) {
            viewModelScope.launch {
                languageMutex.withLock {
                    if (completionMode == CompletionEngineMode.INTERNAL)
                        withContext(Dispatchers.IO) { languageService.reset() }
                }
            }
            warmUpCompletionIndexAsync()
        }
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun requestLanguageAction(action: LanguageAction, argument: String = "") {
        if (completionMode != CompletionEngineMode.LSP) return
        val active = tabManager.activeTab ?: return
        val root = storageModule.activeProjectRootDir ?: return
        if (action == LanguageAction.RENAME && argument.isBlank()) return
        val tabs = tabManager.tabsSnapshot
        languageActionJob?.cancel()
        languageJob?.cancel()
        languagePanelRoot = root
        _uiState.value = _uiState.value.copy(languagePanel = LanguagePanel(action.title, "Waiting for language server…"))
        languageActionJob = viewModelScope.launch {
            val result = languageMutex.withLock {
                withContext(Dispatchers.IO) { languageService.action(root, active, tabs, action, argument) }
            }
            val current = tabManager.activeTab
            if (storageModule.activeProjectRootDir != root || current == null || current.id != active.id ||
                current.content != active.content || current.cursorIndex != active.cursorIndex) {
                dismissLanguagePanel()
                return@launch
            }
            _uiState.value = _uiState.value.copy(languagePanel = result)
        }
    }

    fun dismissLanguagePanel() {
        languageActionJob?.cancel()
        languagePanelRoot = null
        _uiState.value = _uiState.value.copy(languagePanel = null)
    }

    fun openLanguageLocation(location: LanguageLocation) {
        if (languagePanelRoot != storageModule.activeProjectRootDir) return
        dismissLanguagePanel()
        openFileInTab(location.path)
        val tab = tabManager.activeTab ?: return
        if (tab.id != location.path) return
        val offset = runCatching {
            LspEdits.offset(tab.content, com.example.core.lsp.json("line" to location.line, "character" to location.column))
        }.getOrDefault(0)
        tabManager.updateActiveBuffer(tab.content, offset)
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun applyLanguageChoice(choice: LanguageChoice) {
        val root = storageModule.activeProjectRootDir ?: return
        if (languagePanelRoot != root) return
        val currentTabs = tabManager.tabsSnapshot.associateBy { it.id }
        val nodes = choice.changes.associate { it.path to storageModule.getNode(it.path) }
        val valid = choice.changes.all { change ->
            val file = runCatching { File(root, change.path).canonicalFile }.getOrNull()
            nodes[change.path]?.isDirectory == false && file != null && file.isFile &&
                file.path.startsWith(root.canonicalPath + File.separator) &&
                (currentTabs[change.path]?.content ?: storageModule.readFile(change.path)) == change.before
        }
        if (!valid) {
            _uiState.value = _uiState.value.copy(languagePanel = LanguagePanel(choice.title, "Files changed; request the action again"))
            return
        }
        val previous = tabManager.activeTabId
        // Keep edits in undoable editor buffers. Save uses the existing storage pipeline.
        for (change in choice.changes) {
            val node = checkNotNull(nodes[change.path])
            val oldTab = currentTabs[change.path]
            tabManager.openOrSelectTab(change.path, node.name, node.extension, change.before)
            tabManager.updateActiveBuffer(change.after, (oldTab?.cursorIndex ?: 0).coerceAtMost(change.after.length))
        }
        tabManager.selectTab(previous)
        dismissLanguagePanel()
        transientBanner = "${choice.changes.size} file(s) updated. Save to persist changes."
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun changeLanguagePackage(server: LanguageServer, install: Boolean) {
        if (languagePackageBusy.isNotEmpty()) return
        val files = getApplication<Application>().filesDir
        languagePackageBusy = setOf(server)
        languageJob?.cancel()
        languageDiagnostics = null
        _uiState.value = _uiState.value.copy(languagePackagesBusy = languagePackageBusy)
        appendToBuildLog(TerminalLogEntry(TerminalLogEntry.LineKind.COMMAND,
            "${if (install) "Install" else "Remove"} ${server.packageName}"))
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    languageMutex.withLock {
                        languageService.reset()
                        val manager = ToolchainPackageManager.getInstance()
                        if (install) {
                            manager.installPackage(files, server.packageName) { line ->
                                viewModelScope.launch(Dispatchers.Main) {
                                    appendToBuildLog(TerminalLogEntry(TerminalLogEntry.LineKind.STDOUT, "[${server.packageName}] $line"))
                                }
                            }
                            check(server.installed(files)) { "Language server executable missing" }
                        } else check(manager.uninstallPackage(files, server.packageName)) { "Package removal failed" }
                    }
                }
            }
            languagePackageBusy = emptySet()
            transientBanner = if (result.isSuccess) "${server.title} ${if (install) "installed" else "removed"}"
                else "${server.title}: ${result.exceptionOrNull()?.message ?: "Package operation failed"}"
            appendToBuildLog(TerminalLogEntry(if (result.isSuccess) TerminalLogEntry.LineKind.SUCCESS else TerminalLogEntry.LineKind.STDERR,
                transientBanner.orEmpty()))
            syncState(computeCompletions = false, forceCompletions = false)
        }
    }

    override fun onCleared() {
        languageActionJob?.cancel()
        languageJob?.cancel()
        Thread({ languageService.close() }, "devbin-lsp-close").apply { isDaemon = true; start() }
        super.onCleared()
    }

    fun undo() {
        if (tabManager.undoActive()) {
            transientBanner = "Undid last edit"
            syncState(computeCompletions = false, forceCompletions = false)
        }
    }

    fun redo() {
        if (tabManager.redoActive()) {
            transientBanner = "Redid edit"
            syncState(computeCompletions = false, forceCompletions = false)
        }
    }

    fun setFileManagerOpen(open: Boolean, page: Int = 0) {
        isFileSheetVisible = open
        if (open) {
            currentSheetPage = page.coerceIn(0, 2)
        }
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun updateFileSearchQuery(query: String) {
        currentSearchQuery = query
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun createNewJavaFile(rawFileName: String) {
        if (!storageModule.hasActiveProject()) return
        val sanitized = rawFileName.trim()
        if (sanitized.isEmpty()) return
        val pkg = storageModule.activePackageName.ifEmpty { "com.devbin.app" }
        val pkgDir = pkg.replace('.', '/')
        val fileName = sanitized

        val targetFolder = if (currentDirectoryPath.isNotEmpty()) {
            currentDirectoryPath
        } else if (fileName.endsWith(".java", ignoreCase = true)) {
            "app/src/main/java/$pkgDir"
        } else {
            ""
        }
        val fullPath = if (targetFolder.isNotEmpty()) "$targetFolder/$fileName" else fileName

        val templateContent = if (fileName.endsWith(".java", ignoreCase = true)) {
            val className = fileName.substringBeforeLast(".")
                .replace(" ", "")
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            "package $pkg;\n\n" +
                "public class $className {\n\n" +
                "    public $className() {\n" +
                "    }\n" +
                "}\n"
        } else if (fileName.endsWith(".xml", ignoreCase = true) &&
            (targetFolder.contains("layout", ignoreCase = true) ||
                fileName.startsWith("activity_", ignoreCase = true) ||
                fileName.startsWith("fragment_", ignoreCase = true) ||
                fileName.startsWith("item_", ignoreCase = true) ||
                fileName.startsWith("dialog_", ignoreCase = true) ||
                fileName.startsWith("layout_", ignoreCase = true))
        ) {
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
                "<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\"\n" +
                "    android:layout_width=\"match_parent\"\n" +
                "    android:layout_height=\"match_parent\"\n" +
                "    android:orientation=\"vertical\"\n" +
                "    android:gravity=\"center\"\n" +
                "    android:padding=\"24dp\">\n\n" +
                "    <TextView\n" +
                "        android:id=\"@+id/title_text\"\n" +
                "        android:layout_width=\"wrap_content\"\n" +
                "        android:layout_height=\"wrap_content\"\n" +
                "        android:text=\"Hello Layout\"\n" +
                "        android:textSize=\"20sp\"\n" +
                "        android:textStyle=\"bold\" />\n\n" +
                "</LinearLayout>\n"
        } else {
            ""
        }

        val writtenNode = storageModule.writeFile(fullPath, templateContent)
        currentDirectoryPath = targetFolder
        if (writtenNode != null) {
            val previousActive = tabManager.activeTab
            if (previousActive != null && previousActive.isModified) {
                storageModule.writeFile(previousActive.id, previousActive.content)
                tabManager.markTabSaved(previousActive.id)
            }
            tabManager.openOrSelectTab(
                writtenNode.path,
                writtenNode.name,
                writtenNode.extension,
                templateContent
            )
            if (writtenNode.extension.equals("java", ignoreCase = true) && templateContent.length <= 12_000) {
                completionEngine.librarySymbolIndexer.updateInMemorySource(writtenNode.path, templateContent)
            }
            storageModule.setLastOpenFileRelativePath(writtenNode.path)
            isFileSheetVisible = false
            currentScreen = DevBinActiveScreen.WORKSPACE
            transientBanner = "Created ${writtenNode.name}"
            syncState(computeCompletions = false, forceCompletions = false)
        } else {
            openFileInTab(fullPath)
        }
    }

    fun deleteFile(path: String) {
        tabManager.closeTab(path)
        storageModule.deletePath(path)
        syncState(computeCompletions = false, forceCompletions = false)
    }

    private fun countLinesUpTo(text: String, cursorOffset: Int): Int {
        val safeLimit = cursorOffset.coerceIn(0, text.length)
        var line = 1
        for (i in 0 until safeLimit) {
            if (text[i] == '\n') {
                line++
            }
        }
        return line
    }

    private fun syncState(computeCompletions: Boolean, forceCompletions: Boolean) {
        completionAnalysisJob?.cancel()
        val active = tabManager.activeTab
        val content = active?.content.orEmpty()
        val cursor = active?.cursorIndex ?: 0
        val oldState = _uiState.value
        val sameEditorPosition = active != null && oldState.activeTabId == active.id &&
            oldState.activeCodeContent == content && oldState.activeCursorIndex == cursor
        val isJavaTab = active?.extension.equals("java", ignoreCase = true)
        val isLanguageTab = active?.let { LanguageServer.forExtension(it.extension) != null } == true
        val isLargeBuffer = content.length > 12_000 && !computeCompletions && !forceCompletions

        val snapshot = if (!isJavaTab) {
            AnalysisSnapshot("", "", emptyList(), emptyList(), countLinesUpTo(content, content.length), 0, 0)
        } else if (isLargeBuffer) {
            if (_uiState.value.activeTabId == tabManager.activeTabId) {
                _uiState.value.analysisSnapshot
            } else {
                AnalysisSnapshot("", "", emptyList(), emptyList(), 1, 0, 0)
            }
        } else {
            codeAnalyzer.analyze(content)
        }
        val cursorLine = countLinesUpTo(content, cursor)
        val breadcrumb = codeAnalyzer.resolveActiveScopeBreadcrumb(snapshot, cursorLine)

        val buildGradleContent = if (storageModule.hasActiveProject()) {
            tabManager.tabsSnapshot.find { it.id == "app/build.gradle" }?.content
                ?: storageModule.readFile("app/build.gradle")
        } else {
            ""
        }
        val enabledDepKeys = dependencyPatcher.parseEnabledModuleKeys(buildGradleContent)
        val remoteOrCached = remoteCatalogItems
            ?: dependencyCatalog.getCatalogForRepository(selectedRepo, depSearchQuery)
        val declaredInBuildGradle = dependencyPatcher.parseDeclaredArtifacts(buildGradleContent, selectedRepo)
        val availableDeps = if (declaredInBuildGradle.isEmpty()) {
            remoteOrCached
        } else {
            val merged = LinkedHashMap<String, DependencyArtifactItem>()
            val filter = depSearchQuery.trim().lowercase()
            for (declared in declaredInBuildGradle) {
                if (filter.isEmpty() ||
                    declared.displayName.lowercase().contains(filter) ||
                    declared.artifactId.lowercase().contains(filter) ||
                    declared.groupId.lowercase().contains(filter)
                ) {
                    merged[declared.moduleKey] = declared
                }
            }
            for (item in remoteOrCached) {
                if (!merged.containsKey(item.moduleKey)) {
                    merged[item.moduleKey] = item
                }
            }
            merged.values.toList()
        }

        // All completion work, including disk-backed resource indexing, runs off the UI thread.
        val prefix = ""
        val candidates = emptyList<CompletionCandidate>()

        val directNodes = storageModule.listDirectChildren(currentDirectoryPath, currentSearchQuery)
        val workspaces = storageModule.listWorkspaces()
        val selectedWorkspace = workspaces.firstOrNull { it.id == selectedWorkspaceId }
        val workspaceDirs = if (isOpenProjectBrowserActive && selectedWorkspace != null) {
            storageModule.listWorkspaceDirectories(selectedWorkspace.id, workspaceRelativePath)
        } else {
            emptyList()
        }

        localSnapshot = snapshot
        _uiState.value = DevBinWorkspaceUiState(
            hasActiveProject = storageModule.hasActiveProject(),
            currentProjectName = storageModule.activeProjectName,
            currentPackageName = storageModule.activePackageName,
            currentDirectoryPath = currentDirectoryPath,
            openTabs = tabManager.tabsSnapshot,
            activeTabId = tabManager.activeTabId,
            activeFileName = active?.title.orEmpty(),
            activeCodeContent = content,
            activeCursorIndex = cursor,
            editorZoomScale = currentZoomScale,
            editorZoomPercent = zoomController.toPercentage(currentZoomScale),
            canUndo = tabManager.canUndoActive(),
            canRedo = tabManager.canRedoActive(),
            analysisSnapshot = withLanguageDiagnostics(snapshot, active, storageModule.activeProjectRootDir),
            scopeBreadcrumb = breadcrumb,
            completionEngineMode = completionMode,
            languageStatus = oldState.languageStatus.takeIf { completionMode == CompletionEngineMode.LSP &&
                oldState.currentProjectName == storageModule.activeProjectName && oldState.activeTabId == active?.id },
            completionPrefix = if (sameEditorPosition && oldState.completionEngineMode == completionMode) oldState.completionPrefix else prefix,
            completionCandidates = if (sameEditorPosition && oldState.completionEngineMode == completionMode) oldState.completionCandidates else candidates,
            signatureHelp = if (sameEditorPosition && isLanguageTab && oldState.completionEngineMode == completionMode) oldState.signatureHelp else null,
            languagePackagesInstalled = LanguageServer.entries.filter { it.installed(getApplication<Application>().filesDir) }.toSet(),
            languagePackagesBusy = languagePackageBusy,
            languagePanel = oldState.languagePanel.takeIf { languagePanelRoot == storageModule.activeProjectRootDir },
            directoryNodes = directNodes,
            fileSearchQuery = currentSearchQuery,
            isFileManagerOpen = isFileSheetVisible,
            activeSheetPage = currentSheetPage,
            isBuilding = isBuildRunning,
            terminalLogs = buildLogs,
            terminalTranscript = buildTranscript,
            builtApkRelativePath = builtApkRelPath,
            selectedApkForInstall = pendingApkInstallInfo,
            selectedRepository = selectedRepo,
            availableDependencies = availableDeps,
            enabledDependencyKeys = enabledDepKeys,
            dependencySearchQuery = depSearchQuery,
            isQueryingRemoteDependencies = isQueryingRemoteDeps,
            activeEngineKind = BuildEngineManager.getInstance().activeEngineKind,
            statusBannerMessage = transientBanner,
            isOpenJdk25Installed = OpenJdk25ToolchainManager.getInstance().isJdkInstalled(getApplication<Application>().filesDir),
            isOpenJdk25Installing = isOpenJdk25Installing,
            isGradleInstalled = GradleToolchainManager.getInstance().isGradleInstalled(getApplication<Application>().filesDir),
            isGradleInstalling = isGradleInstalling,
            gradleStatusText = GradleToolchainManager.getInstance().inspectInstallationStatus(getApplication<Application>().filesDir).details,
            isAndroidSdkInstalled = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance().isAndroidSdkInstalled(getApplication<Application>().filesDir),
            isAndroidSdkInstalling = isAndroidSdkInstalling,
            isAapt2Installed = com.example.core.toolchain.android.AndroidSdkAndAapt2Manager.getInstance().isAapt2Installed(getApplication<Application>().filesDir),
            isAapt2Installing = isAapt2Installing,
            isZshInstalled = ZshManager.isZshInstalled(getApplication<Application>().filesDir),
            isZshInstalling = isZshInstalling,
            isCurlInstalled = ZshManager.isCurlInstalled(getApplication<Application>().filesDir),
            isCurlInstalling = isCurlInstalling,
            isGitInstalled = ZshManager.isGitInstalled(getApplication<Application>().filesDir),
            isGitInstalling = isGitInstalling,
            isSmokeTestRunning = isSmokeTestRunning,
            activeScreen = currentScreen,
            toolchainSettings = currentToolchainSettings,
            isOpenProjectBrowserActive = isOpenProjectBrowserActive,
            workspaceItems = workspaces,
            selectedWorkspaceId = selectedWorkspace?.id.orEmpty(),
            selectedWorkspaceName = selectedWorkspace?.name.orEmpty(),
            workspaceRelativePath = workspaceRelativePath,
            workspaceDirectoryNodes = workspaceDirs
        )

        if (active != null && ((isLanguageTab && !sameEditorPosition) || isLargeBuffer || computeCompletions || forceCompletions)) {
            syncEditorTypingStateAsync(computeCompletions, forceCompletions)
        } else {
            scheduleLanguage(active, storageModule.activeProjectRootDir, tabManager.tabsSnapshot, false)
        }
    }

    fun openTerminalScreen() {
        ZshManager.currentTerminalViewMode = 1
        currentScreen = DevBinActiveScreen.TERMINAL
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun navigateBackFromTerminal() {
        currentScreen = DevBinActiveScreen.WORKSPACE
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun openSettingsScreen() {
        currentToolchainSettings = ToolchainSettingsManager.getInstance().load(getApplication<Application>().filesDir)
        currentScreen = DevBinActiveScreen.SETTINGS
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun openGradleSettingsScreen() {
        currentToolchainSettings = ToolchainSettingsManager.getInstance().load(getApplication<Application>().filesDir)
        currentScreen = DevBinActiveScreen.GRADLE_SETTINGS
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun openJavaSettingsScreen() {
        currentToolchainSettings = ToolchainSettingsManager.getInstance().load(getApplication<Application>().filesDir)
        currentScreen = DevBinActiveScreen.JAVA_SETTINGS
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun openPackageManagerSettingsScreen() {
        currentScreen = DevBinActiveScreen.PACKAGE_MANAGER_SETTINGS
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun openXmlLayoutDesignerScreen() {
        val active = tabManager.activeTab ?: return
        if (!com.example.ui.modules.layoutdesigner.XmlLayoutParserSerializer.isXmlLayoutFile(active.id, active.content)) {
            return
        }
        currentScreen = DevBinActiveScreen.XML_LAYOUT_DESIGNER
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun navigateBackFromXmlLayoutDesigner() {
        currentScreen = DevBinActiveScreen.WORKSPACE
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun updateXmlFromLayoutDesigner(updatedXml: String) {
        val active = tabManager.activeTab ?: return
        tabManager.updateActiveBuffer(updatedXml, updatedXml.length.coerceAtMost(active.cursorIndex))
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun openBuildLogsFromSettings() {
        ZshManager.currentTerminalViewMode = 0
        currentScreen = DevBinActiveScreen.WORKSPACE
        isFileSheetVisible = true
        currentSheetPage = 1
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun navigateBackFromSettings() {
        currentScreen = when (currentScreen) {
            DevBinActiveScreen.GRADLE_SETTINGS -> DevBinActiveScreen.SETTINGS
            DevBinActiveScreen.JAVA_SETTINGS -> DevBinActiveScreen.SETTINGS
            DevBinActiveScreen.PACKAGE_MANAGER_SETTINGS -> DevBinActiveScreen.SETTINGS
            DevBinActiveScreen.SETTINGS -> DevBinActiveScreen.WORKSPACE
            DevBinActiveScreen.TERMINAL -> DevBinActiveScreen.WORKSPACE
            DevBinActiveScreen.XML_LAYOUT_DESIGNER -> DevBinActiveScreen.WORKSPACE
            DevBinActiveScreen.WORKSPACE -> DevBinActiveScreen.WORKSPACE
        }
        syncState(computeCompletions = false, forceCompletions = false)
    }

    fun updateGradleDaemonEnabled(enabled: Boolean) {
        val current = currentToolchainSettings
        applyNewToolchainSettings(
            ToolchainSettingsManager.ToolchainSettings(
                enabled,
                current.gradleBuildCacheEnabled,
                current.gradleConfigCacheEnabled,
                current.gradleParallelEnabled,
                current.gradleOfflineMode,
                current.gradleStacktraceEnabled,
                current.javaMaxHeapMb,
                current.javaInitialHeapMb,
                current.javaMetaspaceMb
            )
        )
    }

    fun updateGradleBuildCacheEnabled(enabled: Boolean) {
        val current = currentToolchainSettings
        applyNewToolchainSettings(
            ToolchainSettingsManager.ToolchainSettings(
                current.gradleDaemonEnabled,
                enabled,
                current.gradleConfigCacheEnabled,
                current.gradleParallelEnabled,
                current.gradleOfflineMode,
                current.gradleStacktraceEnabled,
                current.javaMaxHeapMb,
                current.javaInitialHeapMb,
                current.javaMetaspaceMb
            )
        )
    }

    fun updateGradleConfigCacheEnabled(enabled: Boolean) {
        val current = currentToolchainSettings
        applyNewToolchainSettings(
            ToolchainSettingsManager.ToolchainSettings(
                current.gradleDaemonEnabled,
                current.gradleBuildCacheEnabled,
                enabled,
                current.gradleParallelEnabled,
                current.gradleOfflineMode,
                current.gradleStacktraceEnabled,
                current.javaMaxHeapMb,
                current.javaInitialHeapMb,
                current.javaMetaspaceMb
            )
        )
    }

    fun updateGradleParallelEnabled(enabled: Boolean) {
        val current = currentToolchainSettings
        applyNewToolchainSettings(
            ToolchainSettingsManager.ToolchainSettings(
                current.gradleDaemonEnabled,
                current.gradleBuildCacheEnabled,
                current.gradleConfigCacheEnabled,
                enabled,
                current.gradleOfflineMode,
                current.gradleStacktraceEnabled,
                current.javaMaxHeapMb,
                current.javaInitialHeapMb,
                current.javaMetaspaceMb
            )
        )
    }

    fun updateGradleOfflineMode(enabled: Boolean) {
        val current = currentToolchainSettings
        applyNewToolchainSettings(
            ToolchainSettingsManager.ToolchainSettings(
                current.gradleDaemonEnabled,
                current.gradleBuildCacheEnabled,
                current.gradleConfigCacheEnabled,
                current.gradleParallelEnabled,
                enabled,
                current.gradleStacktraceEnabled,
                current.javaMaxHeapMb,
                current.javaInitialHeapMb,
                current.javaMetaspaceMb
            )
        )
    }

    fun updateGradleStacktraceEnabled(enabled: Boolean) {
        val current = currentToolchainSettings
        applyNewToolchainSettings(
            ToolchainSettingsManager.ToolchainSettings(
                current.gradleDaemonEnabled,
                current.gradleBuildCacheEnabled,
                current.gradleConfigCacheEnabled,
                current.gradleParallelEnabled,
                current.gradleOfflineMode,
                enabled,
                current.javaMaxHeapMb,
                current.javaInitialHeapMb,
                current.javaMetaspaceMb
            )
        )
    }

    fun updateJavaMaxHeapMb(maxHeapMb: Int) {
        val current = currentToolchainSettings
        val adjustedInitial = current.javaInitialHeapMb.coerceAtMost(maxHeapMb)
        applyNewToolchainSettings(
            ToolchainSettingsManager.ToolchainSettings(
                current.gradleDaemonEnabled,
                current.gradleBuildCacheEnabled,
                current.gradleConfigCacheEnabled,
                current.gradleParallelEnabled,
                current.gradleOfflineMode,
                current.gradleStacktraceEnabled,
                maxHeapMb,
                adjustedInitial,
                current.javaMetaspaceMb
            )
        )
    }

    fun updateJavaInitialHeapMb(initialHeapMb: Int) {
        val current = currentToolchainSettings
        applyNewToolchainSettings(
            ToolchainSettingsManager.ToolchainSettings(
                current.gradleDaemonEnabled,
                current.gradleBuildCacheEnabled,
                current.gradleConfigCacheEnabled,
                current.gradleParallelEnabled,
                current.gradleOfflineMode,
                current.gradleStacktraceEnabled,
                current.javaMaxHeapMb,
                initialHeapMb.coerceAtMost(current.javaMaxHeapMb),
                current.javaMetaspaceMb
            )
        )
    }

    fun updateJavaMetaspaceMb(metaspaceMb: Int) {
        val current = currentToolchainSettings
        applyNewToolchainSettings(
            ToolchainSettingsManager.ToolchainSettings(
                current.gradleDaemonEnabled,
                current.gradleBuildCacheEnabled,
                current.gradleConfigCacheEnabled,
                current.gradleParallelEnabled,
                current.gradleOfflineMode,
                current.gradleStacktraceEnabled,
                current.javaMaxHeapMb,
                current.javaInitialHeapMb,
                metaspaceMb
            )
        )
    }

    fun resetToolchainSettingsToDefaults() {
        applyNewToolchainSettings(ToolchainSettingsManager.ToolchainSettings.defaults())
    }

    private fun applyNewToolchainSettings(updated: ToolchainSettingsManager.ToolchainSettings) {
        val filesDir = getApplication<Application>().filesDir
        ToolchainSettingsManager.getInstance().save(filesDir, updated)
        currentToolchainSettings = ToolchainSettingsManager.getInstance().load(filesDir)
        syncState(computeCompletions = false, forceCompletions = false)

        viewModelScope.launch(Dispatchers.IO) {
            val gradleMgr = GradleToolchainManager.getInstance()
            gradleMgr.setupGradleUserHome(gradleMgr.getGradleUserHome(filesDir))
            gradleMgr.inspectInstallationStatus(filesDir)
            if (ZshManager.isZshInstalled(filesDir)) {
                ZshManager.ensureUserHomeConfigured(filesDir)
            }
        }
    }
}



