package com.example.ui.modules.dependencies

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
                        .clip(RoundedCornerShape(8.dp))
                        .background(FlatBlueSurface)
                        .border(1.dp, FlatBlue.copy(alpha = 0.65f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = FlatBlue,
                        modifier = Modifier.size(18.dp)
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
                                    shape = RoundedCornerShape(8.dp),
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
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) surfaceColor else DarkGraySurface)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) accentColor else DarkGrayBorder,
                            shape = RoundedCornerShape(8.dp)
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
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("dependency_search_input")
                )

                HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
            }
        }

        // 4. Library Checkbox List
        LazyColumn(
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

private val CheckedRowBackground = FlatGreenSurface.copy(alpha = 0.28f)
private val DependencyRowDividerColor = DarkGrayBorder.copy(alpha = 0.55f)
private val BadgeCornerShape = RoundedCornerShape(4.dp)

@Composable
private fun DependencyItemRow(
    item: DependencyArtifactItem,
    isChecked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val rowBg = if (isChecked) CheckedRowBackground else DarkGraySurface
    val bodyMedium = MaterialTheme.typography.bodyMedium
    val labelSmall = MaterialTheme.typography.labelSmall

    val titleStyle = remember(bodyMedium, isChecked) {
        bodyMedium.copy(
            color = if (isChecked) FlatGreen else TextHighContrast,
            fontWeight = FontWeight.SemiBold
        )
    }
    val versionStyle = remember(labelSmall) {
        labelSmall.copy(
            fontFamily = JetBrainsMonoFamily,
            color = FlatPurple,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
    val categoryStyle = remember(labelSmall) {
        labelSmall.copy(
            color = FlatBlue,
            fontSize = 10.sp
        )
    }
    val descriptionStyle = remember(labelSmall) {
        labelSmall.copy(
            color = TextMediumContrast,
            fontSize = 11.sp
        )
    }
    val gradleStatementStyle = remember(labelSmall, isChecked) {
        labelSmall.copy(
            fontFamily = JetBrainsMonoFamily,
            color = if (isChecked) FlatGreen else TextLowContrast,
            fontSize = 10.5.sp
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable { onToggle(!isChecked) }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("dependency_row_${item.artifactId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = isChecked,
            onCheckedChange = onToggle,
            colors = CheckboxDefaults.colors(
                checkedColor = FlatGreen,
                uncheckedColor = TextMediumContrast,
                checkmarkColor = DarkGrayBackground
            ),
            modifier = Modifier.testTag("dependency_checkbox_${item.artifactId}")
        )

        Spacer(modifier = Modifier.width(6.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = item.displayName,
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Box(
                    modifier = Modifier
                        .clip(BadgeCornerShape)
                        .background(FlatPurpleSurface)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = item.version,
                        style = versionStyle
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(BadgeCornerShape)
                        .background(FlatBlueSurface)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = item.category,
                        style = categoryStyle
                    )
                }
            }

            Spacer(modifier = Modifier.height(3.dp))

            Text(
                text = item.description,
                style = descriptionStyle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = item.gradleStatement,
                style = gradleStatementStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    HorizontalDivider(thickness = 0.5.dp, color = DependencyRowDividerColor)
}
