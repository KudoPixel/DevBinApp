package com.example.ui.modules.settings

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
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.toolchain.ToolchainSettingsManager
import com.example.ui.theme.DarkGrayBackground
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextLowContrast
import com.example.ui.theme.TextMediumContrast
import kotlin.math.roundToInt

/**
 * Primary Settings Screen (Page 1):
 * - Clean, uncluttered overview with two navigation items:
 *   1. Gradle Settings item (with Gradle icon) -> opens GradleSettingsScreen
 *   2. Java Environment Settings item (with Memory icon) -> opens JavaSettingsScreen
 */
@Composable
fun DevBinSettingsScreen(
    settings: ToolchainSettingsManager.ToolchainSettings,
    onNavigateBack: () -> Unit,
    onOpenGradleSettings: () -> Unit,
    onOpenJavaSettings: () -> Unit,
    modifier: Modifier = Modifier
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
