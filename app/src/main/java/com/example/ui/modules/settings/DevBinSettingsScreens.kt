package com.example.ui.modules.settings

import com.example.core.lsp.LanguageServer
import com.example.core.completion.CompletionEngineMode
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.toolchain.ToolchainSettingsManager
import com.example.ui.theme.DarkGrayBackground
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatAmberWarning
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatRedError
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextLowContrast
import com.example.ui.theme.TextMediumContrast
import kotlin.math.roundToInt

/**
 * Primary Settings Screen (Page 1):
 * - Clean, uncluttered overview with navigation items:
 *   1. Gradle Settings item (with Gradle icon) -> opens GradleSettingsScreen
 *   2. Java Environment Settings item (with Memory icon) -> opens JavaSettingsScreen
 *   3. Package Manager item (with Inventory icon) -> opens PackageManagerSettingsScreen
 */
@Composable
fun DevBinSettingsScreen(
    settings: ToolchainSettingsManager.ToolchainSettings,
    onNavigateBack: () -> Unit,
    onOpenGradleSettings: () -> Unit,
    onOpenJavaSettings: () -> Unit,
    installedPackageCount: Int = 0,
    totalPackageCount: Int = 7,
    onOpenPackageManagerSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
    completionEngineMode: CompletionEngineMode = CompletionEngineMode.LSP,
    onCompletionEngineChanged: (CompletionEngineMode) -> Unit = {}
) {
    BackHandler(onBack = onNavigateBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGrayBackground)
            .testTag("devbin_settings_screen")
    ) {
        SettingsTopBar(
            title = stringResource(R.string.settings_title),
            onBackClick = onNavigateBack,
            backButtonTag = "settings_back_button"
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth().border(1.dp, DarkGrayBorder, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkGraySurface)
                ) {
                    Column(Modifier.padding(16.dp).selectableGroup()) {
                        Text("Suggestion engine", style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold, color = TextHighContrast)
                        CompletionEngineMode.entries.forEach { mode ->
                            Row(Modifier.fillMaxWidth().selectable(
                                selected = completionEngineMode == mode,
                                onClick = { onCompletionEngineChanged(mode) },
                                role = Role.RadioButton
                            ).padding(vertical = 8.dp).testTag("completion_engine_" + mode.name.lowercase()),
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = completionEngineMode == mode, onClick = null)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(mode.title, color = TextHighContrast)
                                    Text(mode.description, style = MaterialTheme.typography.bodySmall, color = TextMediumContrast)
                                }
                            }
                        }
                    }
                }

                // 1. Gradle Settings Navigation Item
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenGradleSettings)
                        .testTag("open_gradle_settings_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkGraySurface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(FlatGreen.copy(alpha = 0.14f))
                                    .border(1.dp, FlatGreen.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_gradle),
                                    contentDescription = stringResource(R.string.settings_gradle_button_title),
                                    tint = FlatGreen,
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_gradle_button_title),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = TextHighContrast
                                    )
                                )
                                Text(
                                    text = stringResource(R.string.settings_gradle_button_subtitle),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = TextMediumContrast
                                    )
                                )
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(DarkGraySurfaceElevated)
                                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (settings.gradleDaemonEnabled) "Daemon: ON" else "Daemon: OFF",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            color = if (settings.gradleDaemonEnabled) FlatGreen else TextLowContrast
                                        )
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = TextMediumContrast,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // 2. Java Environment Settings Navigation Item
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenJavaSettings)
                        .testTag("open_java_settings_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkGraySurface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(FlatPurple.copy(alpha = 0.14f))
                                    .border(1.dp, FlatPurple.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Memory,
                                    contentDescription = stringResource(R.string.settings_java_button_title),
                                    tint = FlatPurple,
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_java_button_title),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = TextHighContrast
                                    )
                                )
                                Text(
                                    text = stringResource(R.string.settings_java_button_subtitle),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = TextMediumContrast
                                    )
                                )
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(DarkGraySurfaceElevated)
                                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "-Xms${settings.javaInitialHeapMb}m  -Xmx${settings.javaMaxHeapMb}m",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            color = FlatPurple
                                        )
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = TextMediumContrast,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // 3. Package Manager Navigation Item
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenPackageManagerSettings)
                        .testTag("open_package_manager_settings_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkGraySurface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(FlatBlue.copy(alpha = 0.14f))
                                    .border(1.dp, FlatBlue.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Inventory2,
                                    contentDescription = stringResource(R.string.settings_package_manager_button_title),
                                    tint = FlatBlue,
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_package_manager_button_title),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = TextHighContrast
                                    )
                                )
                                Text(
                                    text = stringResource(R.string.settings_package_manager_button_subtitle),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = TextMediumContrast
                                    )
                                )
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(DarkGraySurfaceElevated)
                                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "Packages: $installedPackageCount / $totalPackageCount Installed",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            color = if (installedPackageCount == totalPackageCount) FlatGreen else FlatBlue
                                        )
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = TextMediumContrast,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

data class DownloadablePackageUiItem(
    val id: String,
    val title: String,
    val versionBadge: String,
    val description: String,
    val installPathBadge: String,
    val accentColor: Color,
    val isInstalled: Boolean,
    val isInstalling: Boolean,
    val onDownload: () -> Unit,
    val onDelete: () -> Unit
)

/**
 * Dedicated Package Manager Screen in Settings:
 * - Displays all downloadable IDE toolchain & runtime packages in the flat dark-gray IDE theme.
 * - Shows whether each package is Downloaded, Not Downloaded, or Downloading.
 * - Provides a Delete button for installed packages and an enabled Download button when a package is not installed,
 *   streaming all download/install logs to the Build Log.
 */
@Composable
fun PackageManagerSettingsScreen(
    isOpenJdk25Installed: Boolean,
    isOpenJdk25Installing: Boolean,
    onDownloadOpenJdk25: () -> Unit,
    onDeleteOpenJdk25: () -> Unit,
    isGradleInstalled: Boolean,
    isGradleInstalling: Boolean,
    onDownloadGradle: () -> Unit,
    onDeleteGradle: () -> Unit,
    isAndroidSdkInstalled: Boolean,
    isAndroidSdkInstalling: Boolean,
    onDownloadAndroidSdk: () -> Unit,
    onDeleteAndroidSdk: () -> Unit,
    isAapt2Installed: Boolean,
    isAapt2Installing: Boolean,
    onDownloadAapt2: () -> Unit,
    onDeleteAapt2: () -> Unit,
    isZshInstalled: Boolean,
    isZshInstalling: Boolean,
    onDownloadZsh: () -> Unit,
    onDeleteZsh: () -> Unit,
    isCurlInstalled: Boolean,
    isCurlInstalling: Boolean,
    onDownloadCurl: () -> Unit,
    onDeleteCurl: () -> Unit,
    isGitInstalled: Boolean,
    isGitInstalling: Boolean,
    onDownloadGit: () -> Unit,
    onDeleteGit: () -> Unit,
    languagePackagesInstalled: Set<LanguageServer> = emptySet(),
    languagePackagesBusy: Set<LanguageServer> = emptySet(),
    onChangeLanguagePackage: (LanguageServer, Boolean) -> Unit = { _, _ -> },
    statusBannerMessage: String?,
    latestBuildLogLine: String?,
    onOpenBuildLogs: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    val packages = listOf(
        DownloadablePackageUiItem(
            id = "openjdk25",
            title = "OpenJDK 25",
            versionBadge = "Lumina",
            description = "Java 25 Development Kit (java, javac, jar, jshell, libjvm.so)",
            installPathBadge = "lumina • openjdk-25",
            accentColor = FlatPurple,
            isInstalled = isOpenJdk25Installed,
            isInstalling = isOpenJdk25Installing,
            onDownload = onDownloadOpenJdk25,
            onDelete = onDeleteOpenJdk25
        ),
        DownloadablePackageUiItem(
            id = "gradle",
            title = "Gradle 9.8.2",
            versionBadge = "v9.8.2",
            description = "Official Portable Gradle Build System distribution for Android & Java projects",
            installPathBadge = "tools/gradle/gradle-9.8.2 • gradle-9.8.2-bin.zip",
            accentColor = FlatGreen,
            isInstalled = isGradleInstalled,
            isInstalling = isGradleInstalling,
            onDownload = onDownloadGradle,
            onDelete = onDeleteGradle
        ),
        DownloadablePackageUiItem(
            id = "android_sdk",
            title = "Android SDK (API 36)",
            versionBadge = "API 36",
            description = "Android SDK Command-line Tools, sdkmanager, platform-tools, build-tools 36.0.0 & android.jar",
            installPathBadge = "tools/android-sdk • commandlinetools-linux",
            accentColor = FlatBlue,
            isInstalled = isAndroidSdkInstalled,
            isInstalling = isAndroidSdkInstalling,
            onDownload = onDownloadAndroidSdk,
            onDelete = onDeleteAndroidSdk
        ),
        DownloadablePackageUiItem(
            id = "aapt2",
            title = "Android Build Tools",
            versionBadge = "Lumina",
            description = "Native AAPT, AAPT2, AIDL and ZIP alignment tools",
            installPathBadge = "lumina • android-build-tools",
            accentColor = FlatAmberWarning,
            isInstalled = isAapt2Installed,
            isInstalling = isAapt2Installing,
            onDownload = onDownloadAapt2,
            onDelete = onDeleteAapt2
        ),
        DownloadablePackageUiItem(
            id = "zsh",
            title = "Zsh Interactive Shell",
            versionBadge = "Lumina",
            description = "Interactive Zsh shell with xterm-256color terminfo",
            installPathBadge = "lumina • zsh",
            accentColor = FlatBlue,
            isInstalled = isZshInstalled,
            isInstalling = isZshInstalling,
            onDownload = onDownloadZsh,
            onDelete = onDeleteZsh
        ),
        DownloadablePackageUiItem(
            id = "curl",
            title = "cURL Network Client",
            versionBadge = "Lumina",
            description = "Native command-line HTTP/HTTPS transfer utility",
            installPathBadge = "lumina • curl",
            accentColor = FlatGreen,
            isInstalled = isCurlInstalled,
            isInstalling = isCurlInstalling,
            onDownload = onDownloadCurl,
            onDelete = onDeleteCurl
        ),
        DownloadablePackageUiItem(
            id = "git",
            title = "Git Version Control",
            versionBadge = "Lumina",
            description = "Native distributed version control system with HTTPS remote helpers",
            installPathBadge = "lumina • git",
            accentColor = FlatAmberWarning,
            isInstalled = isGitInstalled,
            isInstalling = isGitInstalling,
            onDownload = onDownloadGit,
            onDelete = onDeleteGit
        )
    ) + LanguageServer.entries.map { server ->
        DownloadablePackageUiItem(
            id = server.packageName,
            title = server.title,
            versionBadge = "Lumina",
            description = server.description,
            installPathBadge = "lumina • ${server.packageName}",
            accentColor = FlatPurple,
            isInstalled = server in languagePackagesInstalled,
            isInstalling = server in languagePackagesBusy,
            onDownload = { onChangeLanguagePackage(server, true) },
            onDelete = { onChangeLanguagePackage(server, false) }
        )
    }

    val installedCount = packages.count { it.isInstalled }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGrayBackground)
            .testTag("package_manager_settings_screen")
    ) {
        SettingsTopBar(
            title = stringResource(R.string.package_manager_screen_title),
            onBackClick = onNavigateBack,
            backButtonTag = "package_manager_settings_back_button"
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header Summary Card + Open Build Log button
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkGraySurface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(FlatBlue.copy(alpha = 0.14f))
                                        .border(1.dp, FlatBlue.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Inventory2,
                                        contentDescription = null,
                                        tint = FlatBlue,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.package_manager_header_title),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = TextHighContrast
                                        )
                                    )
                                    Text(
                                        text = "$installedCount / ${packages.size} packages downloaded",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            color = if (installedCount == packages.size) FlatGreen else FlatBlue
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            OutlinedButton(
                                onClick = onOpenBuildLogs,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("open_build_logs_from_package_manager_button"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Terminal,
                                    contentDescription = stringResource(R.string.package_action_view_build_logs),
                                    tint = FlatBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.package_action_view_build_logs),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextHighContrast
                                    )
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.package_manager_header_subtitle),
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = TextMediumContrast
                            )
                        )

                        val liveNote = latestBuildLogLine?.takeIf { it.isNotBlank() }
                            ?: statusBannerMessage?.takeIf { it.isNotBlank() }
                        if (liveNote != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DarkGraySurfaceElevated)
                                    .border(1.dp, DarkGrayBorder, RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenBuildLogs)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = liveNote,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = FlatGreen
                                    )
                                )
                            }
                        }
                    }
                }

                // Package Cards List
                packages.forEach { pkg ->
                    PackageManagerItemCard(item = pkg)
                }
            }
        }
    }
}

@Composable
private fun PackageManagerItemCard(
    item: DownloadablePackageUiItem
) {
    val statusColor = when {
        item.isInstalling -> FlatAmberWarning
        item.isInstalled -> FlatGreen
        else -> FlatRedError
    }
    val statusLabel = when {
        item.isInstalling -> stringResource(R.string.package_status_downloading)
        item.isInstalled -> stringResource(R.string.package_status_installed)
        else -> stringResource(R.string.package_status_not_installed)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = 1.dp,
                color = if (item.isInstalled) FlatGreen.copy(alpha = 0.35f) else DarkGrayBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("package_card_${item.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DarkGraySurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = TextHighContrast
                            )
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(item.accentColor.copy(alpha = 0.15f))
                                .border(1.dp, item.accentColor.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = item.versionBadge,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    color = item.accentColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(DarkGraySurfaceElevated)
                            .border(1.dp, DarkGrayBorder, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = item.installPathBadge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                color = TextLowContrast
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Status Badge (Downloaded / Not Downloaded / Downloading)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(statusColor.copy(alpha = 0.14f))
                        .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("package_status_${item.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.isInstalling) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = statusColor
                        )
                    } else {
                        Icon(
                            imageVector = if (item.isInstalled) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                            contentDescription = statusLabel,
                            tint = statusColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                    )
                }
            }

            Text(
                text = item.description,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = TextMediumContrast
                )
            )

            HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

            // Action Buttons: Download (enabled when not installed) & Delete (enabled when installed)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val canDownload = !item.isInstalled && !item.isInstalling
                val canDelete = item.isInstalled && !item.isInstalling

                Button(
                    onClick = item.onDownload,
                    enabled = canDownload,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("package_download_${item.id}_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FlatBlue,
                        contentColor = Color.White,
                        disabledContainerColor = DarkGraySurfaceElevated,
                        disabledContentColor = TextLowContrast
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDownload,
                        contentDescription = stringResource(R.string.package_action_download),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (item.isInstalling) {
                            stringResource(R.string.package_status_downloading)
                        } else {
                            stringResource(R.string.package_action_download)
                        },
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }

                OutlinedButton(
                    onClick = item.onDelete,
                    enabled = canDelete,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("package_delete_${item.id}_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (canDelete) FlatRedError.copy(alpha = 0.10f) else DarkGraySurfaceElevated,
                        contentColor = if (canDelete) FlatRedError else TextLowContrast,
                        disabledContainerColor = DarkGraySurfaceElevated,
                        disabledContentColor = TextLowContrast
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.package_action_delete),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.package_action_delete),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            }
        }
    }
}

/**
 * Dedicated Java Environment Settings Screen:
 * - Opened when tapping the Java Environment Settings card on the Settings screen.
 * - Configures JVM RAM values (-Xmx, -Xms, -XX:MaxMetaspaceSize) using Material 3 thick
 *   rounded-rectangle sliders with a circular thumb inside.
 */
@Composable
fun JavaSettingsScreen(
    settings: ToolchainSettingsManager.ToolchainSettings,
    onNavigateBack: () -> Unit,
    onJavaMaxHeapChanged: (Int) -> Unit,
    onJavaInitialHeapChanged: (Int) -> Unit,
    onJavaMetaspaceChanged: (Int) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGrayBackground)
            .testTag("java_settings_screen")
    ) {
        SettingsTopBar(
            title = stringResource(R.string.java_settings_screen_title),
            onBackClick = onNavigateBack,
            backButtonTag = "java_settings_back_button"
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header card with Memory icon and active JVM flags preview
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkGraySurface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(FlatPurple.copy(alpha = 0.14f))
                                .border(1.dp, FlatPurple.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Memory,
                                contentDescription = null,
                                tint = FlatPurple,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_java_env_section_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = TextHighContrast
                                )
                            )
                            Text(
                                text = stringResource(R.string.settings_java_env_section_subtitle),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = TextMediumContrast
                                )
                            )
                        }
                    }
                }

                // Sliders Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkGraySurface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // Slider 1: Max Heap (-Xmx)
                        JavaMemorySliderBlock(
                            title = stringResource(R.string.settings_java_max_heap_title),
                            description = stringResource(R.string.settings_java_max_heap_desc),
                            valueMb = settings.javaMaxHeapMb,
                            valueRange = ToolchainSettingsManager.MIN_JAVA_MAX_HEAP_MB.toFloat()..ToolchainSettingsManager.MAX_JAVA_MAX_HEAP_MB.toFloat(),
                            stepMb = 64,
                            accentColor = FlatPurple,
                            sliderTag = "java_max_heap_slider",
                            onValueChangeMb = onJavaMaxHeapChanged
                        )

                        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

                        // Slider 2: Initial Heap (-Xms)
                        val maxAllowedInitial = settings.javaMaxHeapMb.coerceAtMost(ToolchainSettingsManager.MAX_JAVA_INITIAL_HEAP_MB)
                        JavaMemorySliderBlock(
                            title = stringResource(R.string.settings_java_initial_heap_title),
                            description = stringResource(R.string.settings_java_initial_heap_desc),
                            valueMb = settings.javaInitialHeapMb.coerceAtMost(maxAllowedInitial),
                            valueRange = ToolchainSettingsManager.MIN_JAVA_INITIAL_HEAP_MB.toFloat()..maxAllowedInitial.coerceAtLeast(ToolchainSettingsManager.MIN_JAVA_INITIAL_HEAP_MB + 32).toFloat(),
                            stepMb = 32,
                            accentColor = FlatBlue,
                            sliderTag = "java_initial_heap_slider",
                            onValueChangeMb = onJavaInitialHeapChanged
                        )

                        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

                        // Slider 3: Max Metaspace (-XX:MaxMetaspaceSize)
                        JavaMemorySliderBlock(
                            title = stringResource(R.string.settings_java_metaspace_title),
                            description = stringResource(R.string.settings_java_metaspace_desc),
                            valueMb = settings.javaMetaspaceMb,
                            valueRange = ToolchainSettingsManager.MIN_JAVA_METASPACE_MB.toFloat()..ToolchainSettingsManager.MAX_JAVA_METASPACE_MB.toFloat(),
                            stepMb = 32,
                            accentColor = FlatGreen,
                            sliderTag = "java_metaspace_slider",
                            onValueChangeMb = onJavaMetaspaceChanged
                        )

                        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

                        // Live JVM Flags Preview + Reset button
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_java_preview_label),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = TextMediumContrast,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DarkGraySurfaceElevated)
                                    .border(1.dp, DarkGrayBorder, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "-Xms${settings.javaInitialHeapMb}m -Xmx${settings.javaMaxHeapMb}m -XX:MaxMetaspaceSize=${settings.javaMetaspaceMb}m",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = FlatGreen,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    modifier = Modifier.testTag("java_jvm_flags_preview")
                                )
                            }

                            OutlinedButton(
                                onClick = onResetDefaults,
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .height(48.dp)
                                    .testTag("reset_settings_defaults_button"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.RestartAlt,
                                    contentDescription = null,
                                    tint = TextHighContrast,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.settings_reset_defaults),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = TextHighContrast
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dedicated Gradle Settings Screen:
 * - Opened when tapping the Gradle Settings card on the Settings screen.
 * - Includes the Gradle Daemon switch (default OFF) with a clear explanation of what the Daemon is.
 * - Includes switches for Build Cache, Configuration Cache, Parallel Execution, Offline Mode, and Stacktrace.
 */
@Composable
fun GradleSettingsScreen(
    settings: ToolchainSettingsManager.ToolchainSettings,
    onNavigateBack: () -> Unit,
    onDaemonChanged: (Boolean) -> Unit,
    onBuildCacheChanged: (Boolean) -> Unit,
    onConfigCacheChanged: (Boolean) -> Unit,
    onParallelChanged: (Boolean) -> Unit,
    onOfflineModeChanged: (Boolean) -> Unit,
    onStacktraceChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGrayBackground)
            .testTag("gradle_settings_screen")
    ) {
        SettingsTopBar(
            title = stringResource(R.string.gradle_settings_screen_title),
            onBackClick = onNavigateBack,
            backButtonTag = "gradle_settings_back_button"
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header card with Gradle icon and active flags summary
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkGraySurface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(FlatGreen.copy(alpha = 0.14f))
                                .border(1.dp, FlatGreen.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_gradle),
                                contentDescription = null,
                                tint = FlatGreen,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.gradle_settings_screen_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = TextHighContrast
                                )
                            )
                            val cliSummary = buildList {
                                add(if (settings.gradleDaemonEnabled) "--daemon" else "--no-daemon")
                                if (settings.gradleBuildCacheEnabled) add("--build-cache")
                                if (settings.gradleConfigCacheEnabled) add("--configuration-cache")
                                if (settings.gradleParallelEnabled) add("--parallel")
                                if (settings.gradleOfflineMode) add("--offline")
                                if (settings.gradleStacktraceEnabled) add("--stacktrace")
                            }.joinToString(" ")
                            Text(
                                text = cliSummary,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    color = FlatGreen
                                ),
                                modifier = Modifier.testTag("gradle_cli_flags_summary")
                            )
                        }
                    }
                }

                // 1. Gradle Daemon Switch (Default OFF) + Detailed Explanation
                GradleSwitchCard(
                    title = stringResource(R.string.gradle_daemon_title),
                    badge = stringResource(R.string.gradle_daemon_badge_default_off),
                    description = stringResource(R.string.gradle_daemon_description),
                    checked = settings.gradleDaemonEnabled,
                    switchTag = "gradle_daemon_switch",
                    onCheckedChange = onDaemonChanged
                )

                // 2. Gradle Build Cache Switch
                GradleSwitchCard(
                    title = stringResource(R.string.gradle_build_cache_title),
                    badge = "--build-cache",
                    description = stringResource(R.string.gradle_build_cache_description),
                    checked = settings.gradleBuildCacheEnabled,
                    switchTag = "gradle_build_cache_switch",
                    onCheckedChange = onBuildCacheChanged
                )

                // 3. Gradle Configuration Cache Switch
                GradleSwitchCard(
                    title = stringResource(R.string.gradle_config_cache_title),
                    badge = "--configuration-cache",
                    description = stringResource(R.string.gradle_config_cache_description),
                    checked = settings.gradleConfigCacheEnabled,
                    switchTag = "gradle_config_cache_switch",
                    onCheckedChange = onConfigCacheChanged
                )

                // 4. Parallel Execution Switch
                GradleSwitchCard(
                    title = stringResource(R.string.gradle_parallel_title),
                    badge = "--parallel",
                    description = stringResource(R.string.gradle_parallel_description),
                    checked = settings.gradleParallelEnabled,
                    switchTag = "gradle_parallel_switch",
                    onCheckedChange = onParallelChanged
                )

                // 5. Offline Mode Switch
                GradleSwitchCard(
                    title = stringResource(R.string.gradle_offline_title),
                    badge = "--offline",
                    description = stringResource(R.string.gradle_offline_description),
                    checked = settings.gradleOfflineMode,
                    switchTag = "gradle_offline_switch",
                    onCheckedChange = onOfflineModeChanged
                )

                // 6. Stacktrace on Error Switch
                GradleSwitchCard(
                    title = stringResource(R.string.gradle_stacktrace_title),
                    badge = "--stacktrace",
                    description = stringResource(R.string.gradle_stacktrace_description),
                    checked = settings.gradleStacktraceEnabled,
                    switchTag = "gradle_stacktrace_switch",
                    onCheckedChange = onStacktraceChanged
                )
            }
        }
    }
}

@Composable
private fun SettingsTopBar(
    title: String,
    onBackClick: () -> Unit,
    backButtonTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkGraySurface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag(backButtonTag)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = TextHighContrast,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = TextHighContrast
                )
            )
        }
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
    }
}

@Composable
private fun GradleSwitchCard(
    title: String,
    badge: String,
    description: String,
    checked: Boolean,
    switchTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = 1.dp,
                color = if (checked) FlatGreen.copy(alpha = 0.45f) else DarkGrayBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onCheckedChange(!checked) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DarkGraySurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = TextHighContrast
                        )
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(DarkGraySurfaceElevated)
                            .border(1.dp, DarkGrayBorder, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                color = if (checked) FlatGreen else TextLowContrast
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    modifier = Modifier.testTag(switchTag),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = FlatGreen,
                        uncheckedThumbColor = TextMediumContrast,
                        uncheckedTrackColor = DarkGraySurfaceElevated,
                        uncheckedBorderColor = DarkGrayBorder
                    )
                )
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = TextMediumContrast
                )
            )
        }
    }
}

@Composable
private fun JavaMemorySliderBlock(
    title: String,
    description: String,
    valueMb: Int,
    valueRange: ClosedFloatingPointRange<Float>,
    stepMb: Int,
    accentColor: Color,
    sliderTag: String,
    onValueChangeMb: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = TextHighContrast
                ),
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = 0.16f))
                    .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "$valueMb MB",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                )
            }
        }

        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall.copy(
                color = TextMediumContrast
            )
        )

        // Material 3 Thick Rounded-Rectangle Slider with Circular Thumb inside
        MaterialThickRoundedSlider(
            value = valueMb.toFloat().coerceIn(valueRange.start, valueRange.endInclusive),
            valueRange = valueRange,
            stepSize = stepMb,
            accentColor = accentColor,
            sliderTag = sliderTag,
            onValueChange = { snapped -> onValueChangeMb(snapped) }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${valueRange.start.roundToInt()} MB",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    color = TextLowContrast
                )
            )
            Text(
                text = "${valueRange.endInclusive.roundToInt()} MB",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    color = TextLowContrast
                )
            )
        }
    }
}

/**
 * Material 3 Slider (`androidx.compose.material3.Slider`) configured with custom `track` and `thumb`
 * slots to render a thick rounded-rectangle container (`36.dp` height, `RoundedCornerShape(14.dp)`)
 * with a circular draggable thumb (`CircleShape`) centered inside the track.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialThickRoundedSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    stepSize: Int,
    accentColor: Color,
    sliderTag: String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
    val stepsCount = ((span / stepSize).roundToInt() - 1).coerceAtLeast(0)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Slider(
            value = value,
            onValueChange = { rawValue ->
                val snapped = ((rawValue / stepSize).roundToInt() * stepSize)
                    .coerceIn(valueRange.start.roundToInt(), valueRange.endInclusive.roundToInt())
                onValueChange(snapped)
            },
            valueRange = valueRange,
            steps = stepsCount,
            interactionSource = interactionSource,
            modifier = modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag(sliderTag),
            thumb = {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .shadow(elevation = 4.dp, shape = CircleShape)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(3.dp, accentColor, CircleShape)
                )
            },
            track = { sliderState ->
                val fraction = ((sliderState.value - sliderState.valueRange.start) /
                    (sliderState.valueRange.endInclusive - sliderState.valueRange.start).coerceAtLeast(1f))
                    .coerceIn(0f, 1f)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(DarkGraySurfaceElevated)
                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(14.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(14.dp))
                            .background(accentColor.copy(alpha = 0.42f))
                    )
                }
            }
        )
    }
}
