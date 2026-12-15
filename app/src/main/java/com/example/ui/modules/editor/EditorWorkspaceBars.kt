package com.example.ui.modules.editor

import com.example.core.lsp.LanguageAction

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.DevBinDimensions
import com.example.ui.theme.DarkGrayBackground
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatRedError
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextMediumContrast

private val QUICK_JAVA_SYMBOLS = listOf(
    "{", "}", "(", ")", "[", "]", ";", ".", "=", "\"", "    "
)

@Composable
internal fun AstBreadcrumbStrip(
    breadcrumb: String,
    isValid: Boolean,
    diagnosticCount: Int,
    statusBannerMessage: String?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkGrayBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DevBinDimensions.Gap, vertical = DevBinDimensions.Tiny),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Code,
                    contentDescription = null,
                    tint = FlatBlue,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusBannerMessage ?: breadcrumb,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (statusBannerMessage != null) FlatGreen else TextMediumContrast,
                        fontSize = 11.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!isValid && diagnosticCount > 0) {
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(FlatRedError.copy(alpha = 0.18f))
                        .border(
                            width = 1.dp,
                            color = FlatRedError.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("ast_status_badge"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = FlatRedError,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$diagnosticCount Issue(s)",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = FlatRedError,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp
                        )
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
    }
}

@Composable
internal fun QuickSymbolBar(
    onInsertSymbol: (String) -> Unit,
    modifier: Modifier = Modifier
) {
        Row(
            modifier = modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = DevBinDimensions.Small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            QUICK_JAVA_SYMBOLS.forEach { symbol ->
                val label = if (symbol == "    ") "Tab" else symbol
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = DevBinDimensions.Touch, minHeight = DevBinDimensions.Touch)
                        .clip(RoundedCornerShape(DevBinDimensions.Corner))
                        .background(DarkGraySurfaceElevated)
                        .clickable { onInsertSymbol(symbol) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("quick_symbol_$label"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (label == "{" || label == "}") FlatPurple else TextHighContrast,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp
                        )
                    )
                }
            }
        }
}

@Composable
internal fun BottomWorkspaceBar(
    hasActiveFile: Boolean,
    keyboardVisible: Boolean,
    focusMode: Boolean,
    onToggleFocusMode: () -> Unit,
    onInsertSymbol: (String) -> Unit,
    currentLine: Int,
    currentColumn: Int,
    zoomPercent: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    onOpenFileManager: () -> Unit,
    onSaveActiveFile: () -> Unit,
    onSaveAllFiles: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTriggerCompletion: () -> Unit,
    onFormatCode: () -> Unit,
    onResetZoom: () -> Unit,
    languageActionsEnabled: Boolean = false,
    onLanguageAction: (LanguageAction) -> Unit = {}
) {
    var menuOpen by remember { mutableStateOf(false) }
    // Fixed touch cells with a weighted status region; optional actions go into overflow.
    Column(Modifier.fillMaxWidth().background(DarkGraySurface)) {
        HorizontalDivider(thickness = DevBinDimensions.Hairline, color = DarkGrayBorder)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val availableWidth = maxWidth
            val wide = availableWidth >= 480.dp
            Row(Modifier.fillMaxWidth().height(DevBinDimensions.Toolbar),
                verticalAlignment = Alignment.CenterVertically) {
                if (keyboardVisible && hasActiveFile) {
                    QuickSymbolBar(onInsertSymbol, Modifier.weight(1f))
                } else {
                WorkspaceAction(Icons.Outlined.FolderOpen, stringResource(R.string.action_files),
                    "open_file_manager_button", true, onOpenFileManager)
                WorkspaceAction(Icons.Outlined.Save, "Save file", "save_file_button", hasActiveFile, onSaveActiveFile)
                WorkspaceAction(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.action_undo),
                    "undo_button", hasActiveFile && canUndo, onUndo)
                if (wide || !keyboardVisible && availableWidth >= 360.dp) {
                    WorkspaceAction(Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.action_redo),
                        "redo_button", hasActiveFile && canRedo, onRedo)
                }
                if (wide) {
                    WorkspaceAction(Icons.Outlined.AutoAwesome, stringResource(R.string.action_complete),
                        "trigger_completion_button", hasActiveFile, onTriggerCompletion)
                    WorkspaceAction(Icons.Outlined.AutoFixHigh, stringResource(R.string.action_format),
                        "format_code_button", hasActiveFile, onFormatCode)
                }
                Column(Modifier.weight(1f).padding(horizontal = DevBinDimensions.Small),
                    horizontalAlignment = Alignment.End) {
                    if (hasActiveFile) {
                        Text("Ln $currentLine:$currentColumn", fontSize = 11.sp, color = TextMediumContrast,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("cursor_line_col_column"))
                        Text("$zoomPercent%", fontSize = 11.sp, color = TextMediumContrast, maxLines = 1)
                    }
                }
                }
                Box {
                    WorkspaceAction(Icons.Outlined.MoreVert, "Editor actions", "editor_actions_menu", true) { menuOpen = true }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (keyboardVisible && hasActiveFile) {
                            DropdownMenuItem(text = { Text("Files") }, onClick = { menuOpen = false; onOpenFileManager() })
                            DropdownMenuItem(text = { Text("Save file") }, onClick = { menuOpen = false; onSaveActiveFile() })
                            DropdownMenuItem(text = { Text("Undo") }, enabled = canUndo, onClick = { menuOpen = false; onUndo() })
                            DropdownMenuItem(text = { Text("Ln $currentLine:$currentColumn") }, enabled = false, onClick = {})
                        }
                        DropdownMenuItem(text = { Text(if (focusMode) "Exit focus mode" else "Focus mode") }, enabled = hasActiveFile,
                            onClick = { menuOpen = false; onToggleFocusMode() })
                        DropdownMenuItem(text = { Text("Save all") }, enabled = hasActiveFile,
                            onClick = { menuOpen = false; onSaveAllFiles() })
                        DropdownMenuItem(text = { Text("Redo") }, enabled = hasActiveFile && canRedo,
                            onClick = { menuOpen = false; onRedo() })
                        DropdownMenuItem(text = { Text("Code completion") }, enabled = hasActiveFile,
                            onClick = { menuOpen = false; onTriggerCompletion() })
                        DropdownMenuItem(text = { Text("Format code") }, enabled = hasActiveFile,
                            onClick = { menuOpen = false; onFormatCode() })
                        if (languageActionsEnabled) {
                            LanguageAction.entries.forEach { action ->
                                DropdownMenuItem(text = { Text(action.title) }, onClick = {
                                    menuOpen = false
                                    onLanguageAction(action)
                                })
                            }
                        }
                        DropdownMenuItem(text = { Text("Reset zoom ($zoomPercent%)") }, enabled = hasActiveFile,
                            onClick = { menuOpen = false; onResetZoom() },
                            modifier = Modifier.testTag("zoom_reset_badge"))
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String,
    tag: String, enabled: Boolean, action: () -> Unit) {
    IconButton(onClick = action, enabled = enabled,
        modifier = Modifier.size(DevBinDimensions.Touch).testTag(tag)) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(DevBinDimensions.Icon),
            tint = if (enabled) TextHighContrast else TextMediumContrast.copy(alpha = 0.45f))
    }
}

