package com.example.ui.modules.dependencies

import com.example.ui.theme.DevBinDimensions
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.R
import com.example.core.dependencies.DependencyArtifactItem
import com.example.core.dependencies.MavenRepositorySource
import com.example.ui.theme.DarkGrayBackground
import com.example.ui.theme.DarkGrayBorder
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

private val MacBookCloseRed = Color(0xFFFF5F56)
private val MacBookCloseBorder = Color(0xFFE0443E)
private val MacBookCloseGlyph = Color(0xFF3B0503)

/**
 * Isolated Dependency Manager Page module.
 * Responsibility: Allow selecting a Maven repository, browsing/searching available libraries,
 * and checking/unchecking items to automatically inject or remove them in app/build.gradle.
 */
@Composable
fun DependencyManagerPage(
    hasActiveProject: Boolean,
    projectName: String,
    selectedRepository: MavenRepositorySource,
    availableDependencies: List<DependencyArtifactItem>,
    enabledModuleKeys: Set<String>,
    searchQuery: String,
    isQueryingRemote: Boolean,
    onSelectRepository: (MavenRepositorySource) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleDependency: (DependencyArtifactItem, Boolean) -> Unit,
    onOpenBuildGradleFile: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isMoreMenuExpanded by remember { mutableStateOf(false) }
    var isSearchBarVisible by remember { mutableStateOf(searchQuery.isNotEmpty()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGraySurface)
            .testTag("dependency_manager_page")
    ) {
        // 1. Header Bar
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
                        .clip(RoundedCornerShape(DevBinDimensions.PanelCorner))
                        .background(FlatBlueSurface)
                        .border(1.dp, FlatBlue.copy(alpha = 0.65f), RoundedCornerShape(DevBinDimensions.PanelCorner)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = FlatBlue,
                        modifier = Modifier.size(DevBinDimensions.IconSmall)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Gradle Dependencies",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextHighContrast,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = if (hasActiveProject) {
                            "${enabledModuleKeys.size} active in app/build.gradle • ${selectedRepository.hostLabel}"
                        } else {
                            "Create or open a project to manage dependencies"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (enabledModuleKeys.isNotEmpty()) FlatGreen else TextMediumContrast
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
                if (hasActiveProject) {
                    // Backgroundless More Options (vertical 3-dots) button with floating menu right over the button
                    Box {
                        IconButton(
                            onClick = { isMoreMenuExpanded = true },
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("dependencies_more_options_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "More Options",
                                tint = TextHighContrast,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        if (isMoreMenuExpanded) {
                            Popup(
                                alignment = Alignment.TopEnd,
                                onDismissRequest = { isMoreMenuExpanded = false },
                                properties = PopupProperties(focusable = true)
                            ) {
                                Surface(
                                    color = DarkGraySurfaceElevated,
                                    shape = RoundedCornerShape(DevBinDimensions.PanelCorner),
                                    border = BorderStroke(1.dp, DarkGrayBorder),
                                    shadowElevation = 10.dp,
                                    modifier = Modifier
                                        .width(168.dp)
                                        .testTag("dependencies_more_options_menu")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    isMoreMenuExpanded = false
                                                    val nextVisible = !isSearchBarVisible
                                                    isSearchBarVisible = nextVisible
                                                    if (!nextVisible && searchQuery.isNotEmpty()) {
                                                        onSearchQueryChange("")
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 9.dp)
                                                .testTag("dependencies_more_search_button"),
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
                                                style = MaterialTheme.typography.labelLarge.copy(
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

                    Spacer(modifier = Modifier.width(4.dp))
                }

                // Compact circular MacBook red close button
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("close_dependencies_sheet_button"),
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

        if (!hasActiveProject) {
            HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No active project.\nSwitch to the Files tab and tap More (⋮) → New Project to create an Android Java project first.",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextMediumContrast,
                        textAlign = TextAlign.Center
                    )
                )
            }
            return@Column
        }

        // 2. Repository Selector Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkGrayBackground)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (repo in MavenRepositorySource.values()) {
                val isSelected = repo == selectedRepository
                val accentColor = when (repo) {
                    MavenRepositorySource.GOOGLE_MAVEN -> FlatGreen
                    MavenRepositorySource.MAVEN_CENTRAL -> FlatBlue
                    MavenRepositorySource.GRADLE_PORTAL -> FlatPurple
                }
                val surfaceColor = when (repo) {
                    MavenRepositorySource.GOOGLE_MAVEN -> FlatGreenSurface
                    MavenRepositorySource.MAVEN_CENTRAL -> FlatBlueSurface
                    MavenRepositorySource.GRADLE_PORTAL -> FlatPurpleSurface
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(DevBinDimensions.PanelCorner))
                        .background(if (isSelected) surfaceColor else DarkGraySurface)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) accentColor else DarkGrayBorder,
                            shape = RoundedCornerShape(DevBinDimensions.PanelCorner)
                        )
                        .clickable { onSelectRepository(repo) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("repo_chip_${repo.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        tint = if (isSelected) accentColor else TextLowContrast,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = repo.displayName,
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = if (isSelected) TextHighContrast else TextMediumContrast,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

        // 3. Toggleable Search Input Field (shown when selected from More Options menu)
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
                            text = if (isQueryingRemote) {
                                "Querying ${selectedRepository.displayName} index…"
                            } else {
                                stringResource(R.string.search_dependencies_hint)
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextLowContrast)
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = FlatBlue,
                            modifier = Modifier.size(DevBinDimensions.IconSmall)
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
                                contentDescription = "Close Search",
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
                    shape = RoundedCornerShape(DevBinDimensions.PanelCorner),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("dependency_search_input")
                )

                HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
            }
        }

        // 4. Library On/Off Toggle List
        if (availableDependencies.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp)
                    .testTag("dependency_catalog_list"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isQueryingRemote) {
                        "Fetching libraries from ${selectedRepository.hostLabel}…"
                    } else {
                        "No libraries found in ${selectedRepository.hostLabel}"
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextMediumContrast,
                        textAlign = TextAlign.Center
                    )
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("dependency_catalog_list")
            ) {
                items(
                    items = availableDependencies,
                    key = { it.moduleKey },
                    contentType = { "dependency_item" }
                ) { item ->
                    val isChecked = enabledModuleKeys.contains(item.moduleKey)
                    DependencyItemRow(
                        item = item,
                        isChecked = isChecked,
                        onToggle = { checked -> onToggleDependency(item, checked) }
                    )
                }
            }
        }
    }
}

private val ActiveItemBackground = FlatGreenSurface.copy(alpha = 0.65f)
private val ActiveItemBorder = FlatGreen.copy(alpha = 0.85f)
private val ActiveVersionBadgeBackground = FlatGreen.copy(alpha = 0.18f)
private val ActiveVersionBadgeBorder = FlatGreen.copy(alpha = 0.70f)
private val InactiveVersionBadgeBorder = FlatPurple.copy(alpha = 0.35f)
private val ItemCornerShape = RoundedCornerShape(DevBinDimensions.PanelCorner)
private val BadgeCornerShape = RoundedCornerShape(6.dp)

@Composable
private fun DependencyItemRow(
    item: DependencyArtifactItem,
    isChecked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val rowBg = if (isChecked) ActiveItemBackground else DarkGrayBackground
    val rowBorder = if (isChecked) ActiveItemBorder else DarkGrayBorder
    val badgeBg = if (isChecked) ActiveVersionBadgeBackground else FlatPurpleSurface
    val badgeBorder = if (isChecked) ActiveVersionBadgeBorder else InactiveVersionBadgeBorder

    val bodyMedium = MaterialTheme.typography.bodyMedium
    val labelSmall = MaterialTheme.typography.labelSmall

    val titleStyle = remember(bodyMedium, isChecked) {
        bodyMedium.copy(
            color = if (isChecked) FlatGreen else TextHighContrast,
            fontWeight = if (isChecked) FontWeight.Bold else FontWeight.Medium
        )
    }
    val versionStyle = remember(labelSmall, isChecked) {
        labelSmall.copy(
            fontFamily = JetBrainsMonoFamily,
            color = if (isChecked) FlatGreen else FlatPurple,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ItemCornerShape)
            .background(rowBg)
            .border(width = 1.dp, color = rowBorder, shape = ItemCornerShape)
            .clickable { onToggle(!isChecked) }
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag("dependency_row_${item.artifactId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = item.displayName,
            style = titleStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Box(
            modifier = Modifier
                .clip(BadgeCornerShape)
                .background(badgeBg)
                .border(width = 1.dp, color = badgeBorder, shape = BadgeCornerShape)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = item.version,
                style = versionStyle,
                maxLines = 1
            )
        }
    }
}
