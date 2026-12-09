package com.example.ui.modules.terminal

import com.example.ui.theme.DevBinDimensions
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatPurpleBright
import com.example.ui.theme.TextHighContrast

/**
 * Control and Navigation Keys Bar (Up, Down, Left, Right, Ctrl, Alt, Esc, Tab).
 * Features single-use bright toggling for Ctrl and Alt modifier keys.
 */
@Composable
fun ControlKeysBar(
    ctrlActive: Boolean,
    altActive: Boolean,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onKeyClick: (String) -> Unit
) {
    val keys = listOf("↑", "↓", "←", "→", "Ctrl", "Alt", "Esc", "Tab")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkGraySurface)
            .testTag("control_keys_bar")
    ) {
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            keys.forEach { key ->
                val isActive = (key == "Ctrl" && ctrlActive) || (key == "Alt" && altActive)
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 42.dp)
                        .clip(RoundedCornerShape(DevBinDimensions.Corner))
                        .background(
                            if (isActive) FlatPurple else DarkGraySurfaceElevated
                        )
                        .border(
                            1.dp,
                            if (isActive) FlatPurpleBright else DarkGrayBorder,
                            RoundedCornerShape(DevBinDimensions.Corner)
                        )
                        .clickable {
                            if (key == "Ctrl") {
                                onToggleCtrl()
                            } else if (key == "Alt") {
                                onToggleAlt()
                            } else {
                                onKeyClick(key)
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("control_key_$key"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = key,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (isActive) Color.White else TextHighContrast,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        )
                    )
                }
            }
        }
    }
}
