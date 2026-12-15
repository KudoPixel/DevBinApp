package com.example.ui.modules.topbar

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.theme.DevBinDimensions
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DesignServices
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.R
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatPurpleBright
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextMediumContrast

/**
 * Isolated Top Header Bar module for DevBin IDE.
 * Responsibility: Render application logo, title, active project name, XML Layout Designer button (when active file is an XML layout),
 * Play build trigger button, and More Options button (containing Terminal and Settings) at the rightmost end of the top bar.
 */
@Composable
fun DevBinHeaderBar(
    projectName: String,
    hasActiveProject: Boolean,
    isBuilding: Boolean,
    onRunBuild: () -> Unit,
    showXmlLayoutDesignerButton: Boolean = false,
    onOpenXmlLayoutDesigner: () -> Unit = {},
    onOpenTerminal: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onSelectProject: () -> Unit = {},
    modifier: Modifier = Modifier,
    onOpenLogcat: () -> Unit = {}
) {
    val isProjectOpen = hasActiveProject && projectName.isNotEmpty()
    var isMoreMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(DarkGraySurface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = DevBinDimensions.Toolbar)
                .padding(start = DevBinDimensions.Gap, end = DevBinDimensions.Small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f).clickable(onClick = onSelectProject),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isProjectOpen) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, DarkGrayBorder, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_devbin_logo),
                            contentDescription = stringResource(R.string.app_name),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = TextHighContrast
                        )
                    )
                } else {
                    Text(
                        text = projectName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = TextHighContrast),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                if (showXmlLayoutDesignerButton) {
                    IconButton(
                        onClick = onOpenXmlLayoutDesigner,
                        modifier = Modifier
                            .size(DevBinDimensions.Touch)
                            .testTag("open_xml_layout_designer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DesignServices,
                            contentDescription = "Visual XML Layout Designer",
                            tint = FlatPurpleBright,
                            modifier = Modifier.size(DevBinDimensions.Icon)
                        )
                    }
                }

                IconButton(
                    onClick = onRunBuild,
                    enabled = !isBuilding,
                    modifier = Modifier
                        .size(DevBinDimensions.Touch)
                        .testTag("run_build_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.action_build_apk),
                        tint = if (hasActiveProject) FlatGreen else Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(DevBinDimensions.IconLarge)
                    )
                }

                Box {
                    IconButton(
                        onClick = { isMoreMenuExpanded = true },
                        modifier = Modifier
                            .size(DevBinDimensions.Touch)
                            .testTag("header_more_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "More Options",
                            tint = TextHighContrast,
                            modifier = Modifier.size(DevBinDimensions.Icon)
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
                                    .testTag("header_more_menu")
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    // 1. Terminal (placed before Settings)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                isMoreMenuExpanded = false
                                                onOpenTerminal()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                            .testTag("open_terminal_button"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Terminal,
                                            contentDescription = null,
                                            tint = FlatGreen,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Terminal",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                color = TextHighContrast,
                                                fontWeight = FontWeight.Medium
                                            )
                                        )
                                    }

                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = DarkGrayBorder.copy(alpha = 0.65f)
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                isMoreMenuExpanded = false
                                                onOpenLogcat()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                            .testTag("open_logcat_button"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Terminal,
                                            contentDescription = null,
                                            tint = TextMediumContrast,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text("Logcat", style = MaterialTheme.typography.labelLarge.copy(
                                            color = TextHighContrast, fontWeight = FontWeight.Medium))
                                    }
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = DarkGrayBorder.copy(alpha = 0.65f)
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                isMoreMenuExpanded = false
                                                onOpenSettings()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                            .testTag("open_settings_button"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Settings,
                                            contentDescription = null,
                                            tint = FlatBlue,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = stringResource(R.string.action_open_settings),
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
            }
        }
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
    }
}
