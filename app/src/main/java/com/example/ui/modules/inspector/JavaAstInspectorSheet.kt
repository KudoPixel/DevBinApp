package com.example.ui.modules.inspector

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.analyzer.AnalysisSnapshot
import com.example.core.analyzer.CodeDiagnostic
import com.example.core.analyzer.CodeSymbol
import com.example.core.toolchain.OfflineJniCatalog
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
import com.example.ui.theme.FlatRedError
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextLowContrast
import com.example.ui.theme.TextMediumContrast

/**
 * Isolated Java AST Structure & Offline JNI Architecture Inspector Sheet module.
 * Responsibility: Display parsed symbols/diagnostics of the active file and the offline JNI build pipeline stages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JavaAstInspectorSheet(
    activeFileName: String,
    snapshot: AnalysisSnapshot,
    jniStages: List<OfflineJniCatalog.JniStageSpec>,
    onJumpToLine: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedSection by remember { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DarkGraySurface,
        contentColor = TextHighContrast,
        scrimColor = DarkGrayBackground.copy(alpha = 0.72f),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = Modifier.testTag("java_ast_inspector_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(FlatPurpleSurface)
                            .border(1.dp, FlatPurple.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DataObject,
                            contentDescription = null,
                            tint = FlatPurple,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.outline_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = TextHighContrast,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = "$activeFileName • ${snapshot.symbols.size} symbols",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_inspector_sheet_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close Inspector",
                        tint = TextMediumContrast
                    )
                }
            }

            // Section Toggle Pills (0 = Java Symbols & Diagnostics, 1 = Offline JNI Build Chain)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SectionToggleButton(
                    title = "Java AST Outline (${snapshot.symbols.size})",
                    isSelected = selectedSection == 0,
                    activeColor = FlatPurple,
                    activeSurface = FlatPurpleSurface,
                    onClick = { selectedSection = 0 },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tab_ast_outline")
                )
                SectionToggleButton(
                    title = "JNI Toolchain (${jniStages.size})",
                    isSelected = selectedSection == 1,
                    activeColor = FlatGreen,
                    activeSurface = FlatGreenSurface,
                    onClick = { selectedSection = 1 },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tab_jni_toolchain")
                )
            }

            HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

            if (selectedSection == 0) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 400.dp)
                ) {
                    if (snapshot.diagnostics.isNotEmpty()) {
                        items(snapshot.diagnostics) { diag ->
                            DiagnosticRow(
                                diagnostic = diag,
                                onClick = { onJumpToLine(diag.lineNumber) }
                            )
                        }
                    }

                    items(snapshot.symbols) { symbol ->
                        SymbolOutlineRow(
                            symbol = symbol,
                            onClick = { onJumpToLine(symbol.lineNumber) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 400.dp)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(jniStages) { stage ->
                        JniStageCard(stage = stage)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionToggleButton(
    title: String,
    isSelected: Boolean,
    activeColor: androidx.compose.ui.graphics.Color,
    activeSurface: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) activeSurface else DarkGrayBackground)
            .border(
                width = 1.dp,
                color = if (isSelected) activeColor else DarkGrayBorder,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(
                color = if (isSelected) TextHighContrast else TextMediumContrast,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
            )
        )
    }
}

@Composable
private fun SymbolOutlineRow(
    symbol: CodeSymbol,
    onClick: () -> Unit
) {
    val (badgeLabel, badgeColor) = when (symbol.kind) {
        CodeSymbol.Kind.PACKAGE -> "PKG" to FlatPurple
        CodeSymbol.Kind.IMPORT -> "IMP" to TextMediumContrast
        CodeSymbol.Kind.CLASS, CodeSymbol.Kind.INTERFACE, CodeSymbol.Kind.ENUM -> "CLS" to FlatPurple
        CodeSymbol.Kind.METHOD -> "MTD" to FlatBlue
        CodeSymbol.Kind.FIELD -> "FLD" to FlatGreen
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("outline_symbol_${symbol.name}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(badgeColor.copy(alpha = 0.16f))
                    .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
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
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = symbol.signature,
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = TextHighContrast,
                        fontWeight = FontWeight.Medium
                    )
                )
                Text(
                    text = "${symbol.visibility} • ${symbol.returnOrFieldType}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextLowContrast,
                        fontSize = 10.sp
                    )
                )
            }
        }

        Text(
            text = "Ln ${symbol.lineNumber}",
            style = MaterialTheme.typography.labelSmall.copy(color = FlatBlue)
        )
    }
    HorizontalDivider(thickness = 0.5.dp, color = DarkGrayBorder.copy(alpha = 0.5f))
}

@Composable
private fun DiagnosticRow(
    diagnostic: CodeDiagnostic,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(FlatRedError.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = diagnostic.message,
            style = MaterialTheme.typography.bodyMedium.copy(color = FlatRedError),
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Ln ${diagnostic.lineNumber}",
            style = MaterialTheme.typography.labelSmall.copy(
                color = FlatRedError,
                fontWeight = FontWeight.Bold
            )
        )
    }
    HorizontalDivider(thickness = 0.5.dp, color = DarkGrayBorder)
}

@Composable
private fun JniStageCard(
    stage: OfflineJniCatalog.JniStageSpec
) {
    val accentColor = when (stage.stepOrder % 3) {
        1 -> FlatPurple
        2 -> FlatBlue
        else -> FlatGreen
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(DarkGraySurfaceElevated)
            .border(1.dp, DarkGrayBorder, RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(accentColor.copy(alpha = 0.2f))
                .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stage.stepOrder.toString(),
                style = MaterialTheme.typography.labelMedium.copy(
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stage.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextHighContrast,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(FlatBlueSurface)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Memory,
                        contentDescription = null,
                        tint = FlatBlue,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stage.nativeLibrary,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = FlatBlue,
                            fontSize = 10.sp
                        )
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stage.summary,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextMediumContrast,
                    fontSize = 12.sp
                )
            )
        }
    }
}
