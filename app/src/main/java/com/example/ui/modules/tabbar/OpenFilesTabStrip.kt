package com.example.ui.modules.tabbar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.tabbuffer.TabBufferItem
import com.example.ui.theme.DarkGrayBackground
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextMediumContrast

/**
 * Isolated Open-Files Tab Bar module.
 * Responsibility: Display open document tabs at the top of the workspace and emit tab selection/close events.
 */
@Composable
fun OpenFilesTabStrip(
    tabs: List<TabBufferItem>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(DarkGraySurface)
            .testTag("open_files_tab_bar")
    ) {
        if (tabs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "No open editor tabs",
                    style = MaterialTheme.typography.labelMedium.copy(color = TextMediumContrast)
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    key(tab.id) {
                        val isSelected = tab.id == activeTabId
                        FileTabChip(
                            title = tab.title,
                            extension = tab.extension,
                            isModified = tab.isModified,
                            isSelected = isSelected,
                            onSelect = { onSelectTab(tab.id) },
                            onClose = { onCloseTab(tab.id) }
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
    }
}

@Composable
private fun FileTabChip(
    title: String,
    extension: String,
    isModified: Boolean,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit
) {
    val badgeColor = when (extension) {
        "java" -> FlatBlue
        "xml" -> FlatPurple
        "c", "h", "cpp" -> FlatGreen
        else -> TextMediumContrast
    }
    val badgeLabel = when (extension) {
        "java" -> "J"
        "xml" -> "X"
        "c", "cpp" -> "C"
        else -> "F"
    }

    Column(
        modifier = Modifier
            .background(if (isSelected) DarkGrayBackground else DarkGraySurface)
            .clickable(onClick = onSelect)
            .testTag("tab_item_$title")
    ) {
        Row(
            modifier = Modifier
                .height(44.dp)
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            // Flat colored badge for file type
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(badgeColor.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = badgeColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    )
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    color = if (isSelected) TextHighContrast else TextMediumContrast,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                )
            )

            if (isModified) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(FlatGreen)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(32.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onClose)
                    .testTag("close_tab_$title"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Close $title",
                    tint = if (isSelected) TextHighContrast else TextMediumContrast,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        // Active Tab Bottom Indicator Bar in Flat Saturated Purple
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(if (isSelected) FlatPurple else DarkGraySurfaceElevated.copy(alpha = 0f))
        )
    }
}
