package com.example.ui.modules.layoutdesigner

import com.example.ui.theme.DevBinDimensions
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.DarkGrayBackground
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGrayDeepCanvas
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatAmberWarning
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatBlueBright
import com.example.ui.theme.FlatBlueSurface
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatGreenBright
import com.example.ui.theme.FlatGreenSurface
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatPurpleBright
import com.example.ui.theme.FlatPurpleSurface
import com.example.ui.theme.FlatRedError
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextLowContrast
import com.example.ui.theme.TextMediumContrast

/**
 * Dedicated Visual Android XML Layout Designer Screen (100% English UI).
 * Features:
 * 1. Standard 9:19 smartphone aspect-ratio live interactive preview.
 * 2. Tapping any component opens an on-screen Component Menu where the top section provides
 *    context-aware Add Component placement buttons, and the lower section provides full attribute editing.
 * 3. Clicking any Add placement button opens a secondary Component Picker menu with all Android Views & ViewGroups.
 * 4. Slide-out Right Drawer for the Component Hierarchy Tree.
 */
@Composable
fun XmlLayoutDesignerScreen(
    activeFileName: String,
    activeFilePath: String,
    xmlContent: String,
    canUndo: Boolean,
    canRedo: Boolean,
    statusBannerMessage: String?,
    onXmlContentChanged: (String) -> Unit,
    onSaveXmlFile: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onNavigateBack: () -> Unit
) {
    var isRightTreeDrawerOpen by remember { mutableStateOf(false) }
    var isComponentMenuOpen by remember { mutableStateOf(false) }
    var activePickerPlacement by remember { mutableStateOf<InsertionPlacement?>(null) }

    BackHandler {
        when {
            activePickerPlacement != null -> activePickerPlacement = null
            isComponentMenuOpen -> isComponentMenuOpen = false
            isRightTreeDrawerOpen -> isRightTreeDrawerOpen = false
            else -> onNavigateBack()
        }
    }

    var rootNode by remember(activeFilePath) {
        mutableStateOf(XmlLayoutParserSerializer.parseXmlToTree(xmlContent))
    }
    var lastSerializedXml by remember(activeFilePath) {
        mutableStateOf(xmlContent)
    }

    LaunchedEffect(xmlContent) {
        if (xmlContent != lastSerializedXml && xmlContent.isNotBlank()) {
            val parsed = XmlLayoutParserSerializer.parseXmlToTree(xmlContent)
            rootNode = parsed
            lastSerializedXml = xmlContent
        }
    }

    var selectedNodeId by remember(activeFilePath) {
        mutableStateOf(rootNode.id)
    }

    val selectedNode = remember(rootNode, selectedNodeId) {
        XmlLayoutParserSerializer.findNodeById(rootNode, selectedNodeId) ?: rootNode
    }
    if (selectedNode.id != selectedNodeId) {
        selectedNodeId = selectedNode.id
    }

    var previewMode by remember { mutableStateOf(DesignerPreviewMode.DESIGN) }
    var showLayoutBounds by remember { mutableStateOf(true) }
    var isDarkPreviewDevice by remember { mutableStateOf(false) }

    val commitTreeUpdate: (XmlViewNode, String?) -> Unit = { updatedTree, nextSelectedId ->
        rootNode = updatedTree
        if (nextSelectedId != null) {
            selectedNodeId = nextSelectedId
        }
        val serialized = XmlLayoutParserSerializer.serializeToXml(updatedTree)
        lastSerializedXml = serialized
        onXmlContentChanged(serialized)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkGrayBackground)
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .pointerInput(Unit) {
                var totalDragX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDragX = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        totalDragX += dragAmount
                        if (totalDragX < -55f && !isRightTreeDrawerOpen) {
                            isRightTreeDrawerOpen = true
                        } else if (totalDragX > 55f && isRightTreeDrawerOpen) {
                            isRightTreeDrawerOpen = false
                        }
                    }
                )
            }
            .testTag("xml_layout_designer_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Top Header Bar
            XmlDesignerTopBar(
                fileName = activeFileName.ifEmpty { activeFilePath.substringAfterLast('/') },
                previewMode = previewMode,
                canUndo = canUndo,
                canRedo = canRedo,
                isTreeDrawerOpen = isRightTreeDrawerOpen,
                onPreviewModeChange = { previewMode = it },
                onUndo = onUndo,
                onRedo = onRedo,
                onSave = onSaveXmlFile,
                onToggleTreeDrawer = { isRightTreeDrawerOpen = !isRightTreeDrawerOpen },
                onNavigateBack = onNavigateBack
            )

            if (!statusBannerMessage.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(FlatPurpleSurface.copy(alpha = 0.7f))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = statusBannerMessage,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = FlatPurpleBright,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
            }

            // 2. Sub-toolbar: Active selection summary, quick edit trigger, bounds & theme toggles
            DesignerCanvasSubBar(
                selectedNode = selectedNode,
                isRoot = selectedNode.id == rootNode.id,
                showLayoutBounds = showLayoutBounds,
                isDarkPreviewDevice = isDarkPreviewDevice,
                onOpenSelectedNodeMenu = { isComponentMenuOpen = true },
                onToggleBounds = { showLayoutBounds = !showLayoutBounds },
                onToggleDeviceTheme = { isDarkPreviewDevice = !isDarkPreviewDevice }
            )

            // 3. Main Smartphone Emulator Workspace
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(DarkGrayDeepCanvas)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (previewMode == DesignerPreviewMode.SPLIT) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        XmlLiveDevicePreview(
                            rootNode = rootNode,
                            selectedNodeId = selectedNode.id,
                            previewMode = DesignerPreviewMode.DESIGN,
                            showLayoutBounds = showLayoutBounds,
                            isDarkPreviewDevice = isDarkPreviewDevice,
                            onTapNode = { tappedId ->
                                selectedNodeId = tappedId
                                isComponentMenuOpen = true
                            },
                            modifier = Modifier
                                .weight(0.52f)
                                .fillMaxHeight()
                        )

                        Surface(
                            color = DarkGraySurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DarkGrayBorder),
                            modifier = Modifier
                                .weight(0.48f)
                                .fillMaxHeight()
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(DarkGraySurfaceElevated)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "LIVE XML SOURCE",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = FlatPurpleBright
                                        )
                                    )
                                    Text(
                                        text = "${lastSerializedXml.lines().size} lines",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            color = TextMediumContrast
                                        )
                                    )
                                }
                                HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = lastSerializedXml,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp,
                                            color = TextHighContrast
                                        )
                                    )
                                }
                            }
                        }
                    }
                } else {
                    XmlLiveDevicePreview(
                        rootNode = rootNode,
                        selectedNodeId = selectedNode.id,
                        previewMode = previewMode,
                        showLayoutBounds = showLayoutBounds,
                        isDarkPreviewDevice = isDarkPreviewDevice,
                        onTapNode = { tappedId ->
                            selectedNodeId = tappedId
                            isComponentMenuOpen = true
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Right-edge pull handle for sliding Hierarchy Tree Drawer
                if (!isRightTreeDrawerOpen) {
                    Surface(
                        color = DarkGraySurfaceElevated,
                        shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
                        border = BorderStroke(1.dp, DarkGrayBorder),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .clickable { isRightTreeDrawerOpen = true }
                            .testTag("open_right_tree_drawer_handle")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                contentDescription = "Open Component Tree Drawer",
                                tint = FlatPurpleBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Icon(
                                imageVector = Icons.Outlined.AccountTree,
                                contentDescription = null,
                                tint = TextHighContrast,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        // 4. Right-Side Sliding Drawer Scrim + Hierarchy Tree Panel
        AnimatedVisibility(
            visible = isRightTreeDrawerOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        isRightTreeDrawerOpen = false
                    }
            )
        }

        AnimatedVisibility(
            visible = isRightTreeDrawerOpen,
            enter = slideInHorizontally(initialOffsetX = { it }),
            exit = slideOutHorizontally(targetOffsetX = { it }),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            RightSlidingHierarchyDrawer(
                rootNode = rootNode,
                selectedNodeId = selectedNode.id,
                onSelectNode = { nodeId ->
                    selectedNodeId = nodeId
                },
                onOpenNodeMenu = { nodeId ->
                    selectedNodeId = nodeId
                    isRightTreeDrawerOpen = false
                    isComponentMenuOpen = true
                },
                onMoveUp = { nodeId ->
                    val updated = XmlLayoutParserSerializer.moveNodeOffset(rootNode, nodeId, -1)
                    commitTreeUpdate(updated, nodeId)
                },
                onMoveDown = { nodeId ->
                    val updated = XmlLayoutParserSerializer.moveNodeOffset(rootNode, nodeId, +1)
                    commitTreeUpdate(updated, nodeId)
                },
                onDuplicate = { nodeId ->
                    val (updated, clonedId) = XmlLayoutParserSerializer.duplicateNode(rootNode, nodeId)
                    commitTreeUpdate(updated, clonedId ?: nodeId)
                },
                onDelete = { nodeId ->
                    val parent = XmlLayoutParserSerializer.findParentOfNode(rootNode, nodeId)
                    val updated = XmlLayoutParserSerializer.deleteNode(rootNode, nodeId)
                    commitTreeUpdate(updated, parent?.id ?: updated.id)
                },
                onCloseDrawer = { isRightTreeDrawerOpen = false }
            )
        }

        // 5. On-Screen Component Menu (Triggered when tapping any component on the phone preview)
        // Top of menu: Context-aware Add Component placement buttons
        // Bottom of menu: Component actions & full Attribute Editor
        if (isComponentMenuOpen && activePickerPlacement == null) {
            ComponentActionAndAttributesDialog(
                rootNode = rootNode,
                selectedNode = selectedNode,
                onDismiss = { isComponentMenuOpen = false },
                onRequestAddAtPlacement = { placement ->
                    activePickerPlacement = placement
                },
                onUpdateAttribute = { attrName, attrValue ->
                    val updatedTree = XmlLayoutParserSerializer.updateNodeAttribute(
                        root = rootNode,
                        targetId = selectedNode.id,
                        attrName = attrName,
                        attrValue = attrValue
                    )
                    commitTreeUpdate(updatedTree, selectedNode.id)
                },
                onMoveUp = {
                    if (selectedNode.id != rootNode.id) {
                        val updated = XmlLayoutParserSerializer.moveNodeOffset(rootNode, selectedNode.id, -1)
                        commitTreeUpdate(updated, selectedNode.id)
                    }
                },
                onMoveDown = {
                    if (selectedNode.id != rootNode.id) {
                        val updated = XmlLayoutParserSerializer.moveNodeOffset(rootNode, selectedNode.id, +1)
                        commitTreeUpdate(updated, selectedNode.id)
                    }
                },
                onDuplicate = {
                    if (selectedNode.id != rootNode.id) {
                        val (updated, clonedId) = XmlLayoutParserSerializer.duplicateNode(rootNode, selectedNode.id)
                        commitTreeUpdate(updated, clonedId ?: selectedNode.id)
                    }
                },
                onDelete = {
                    if (selectedNode.id != rootNode.id) {
                        val parent = XmlLayoutParserSerializer.findParentOfNode(rootNode, selectedNode.id)
                        val updated = XmlLayoutParserSerializer.deleteNode(rootNode, selectedNode.id)
                        isComponentMenuOpen = false
                        commitTreeUpdate(updated, parent?.id ?: updated.id)
                    }
                }
            )
        }

        // 6. Secondary Component Picker Menu (Opened when user clicks any "Add ..." button in the Component Menu)
        val currentPlacement = activePickerPlacement
        if (currentPlacement != null) {
            AddComponentPickerDialog(
                targetNode = selectedNode,
                placement = currentPlacement,
                onDismiss = { activePickerPlacement = null },
                onSelectComponentSpec = { spec ->
                    val newNode = AndroidWidgetCatalog.createNodeFromSpec(spec, rootNode)
                    val updatedTree = XmlLayoutParserSerializer.insertNodeAtPlacement(
                        root = rootNode,
                        targetNodeId = selectedNode.id,
                        newChild = newNode,
                        placement = currentPlacement
                    )
                    activePickerPlacement = null
                    isComponentMenuOpen = false
                    commitTreeUpdate(updatedTree, newNode.id)
                }
            )
        }
    }
}

@Composable
private fun XmlDesignerTopBar(
    fileName: String,
    previewMode: DesignerPreviewMode,
    canUndo: Boolean,
    canRedo: Boolean,
    isTreeDrawerOpen: Boolean,
    onPreviewModeChange: (DesignerPreviewMode) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onToggleTreeDrawer: () -> Unit,
    onNavigateBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkGraySurface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("navigate_back_from_designer_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back to Code Editor",
                        tint = TextHighContrast,
                        modifier = Modifier.size(DevBinDimensions.Icon)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column {
                    Text(
                        text = "XML LAYOUT DESIGNER",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = FlatPurpleBright,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp
                        )
                    )
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = TextHighContrast,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(DevBinDimensions.PanelCorner))
                        .background(DarkGrayDeepCanvas)
                        .border(1.dp, DarkGrayBorder, RoundedCornerShape(DevBinDimensions.PanelCorner))
                        .padding(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModeChipButton(
                        label = "Design",
                        selected = previewMode == DesignerPreviewMode.DESIGN,
                        onClick = { onPreviewModeChange(DesignerPreviewMode.DESIGN) }
                    )
                    ModeChipButton(
                        label = "Blueprint",
                        selected = previewMode == DesignerPreviewMode.BLUEPRINT,
                        onClick = { onPreviewModeChange(DesignerPreviewMode.BLUEPRINT) }
                    )
                    ModeChipButton(
                        label = "Split",
                        selected = previewMode == DesignerPreviewMode.SPLIT,
                        onClick = { onPreviewModeChange(DesignerPreviewMode.SPLIT) }
                    )
                }

                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) TextHighContrast else TextLowContrast,
                        modifier = Modifier.size(DevBinDimensions.IconSmall)
                    )
                }

                IconButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) TextHighContrast else TextLowContrast,
                        modifier = Modifier.size(DevBinDimensions.IconSmall)
                    )
                }

                IconButton(
                    onClick = onSave,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("save_xml_layout_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Save,
                        contentDescription = "Save Layout XML",
                        tint = FlatGreenBright,
                        modifier = Modifier.size(19.dp)
                    )
                }

                IconButton(
                    onClick = onToggleTreeDrawer,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("toggle_tree_drawer_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccountTree,
                        contentDescription = "Component Tree Drawer",
                        tint = if (isTreeDrawerOpen) FlatPurpleBright else TextHighContrast,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
    }
}

@Composable
private fun ModeChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) FlatPurple else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else TextMediumContrast
            )
        )
    }
}

@Composable
private fun DesignerCanvasSubBar(
    selectedNode: XmlViewNode,
    isRoot: Boolean,
    showLayoutBounds: Boolean,
    isDarkPreviewDevice: Boolean,
    onOpenSelectedNodeMenu: () -> Unit,
    onToggleBounds: () -> Unit,
    onToggleDeviceTheme: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkGraySurfaceElevated)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onOpenSelectedNodeMenu)
                .padding(vertical = 2.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.TouchApp,
                contentDescription = null,
                tint = FlatPurpleBright,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (selectedNode.isContainer) FlatBlueSurface else FlatPurpleSurface)
                    .border(
                        1.dp,
                        if (selectedNode.isContainer) FlatBlue else FlatPurple,
                        RoundedCornerShape(5.dp)
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = selectedNode.shortTagName,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedNode.isContainer) FlatBlueBright else FlatPurpleBright
                    )
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (selectedNode.androidId.isNotEmpty()) {
                    "#${selectedNode.androidId} • Tap any view on phone to edit/add"
                } else if (isRoot) {
                    "(Root) • Tap any view on phone to edit/add"
                } else {
                    "Tap any view on phone to edit/add"
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    color = TextMediumContrast
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Surface(
                color = FlatPurpleSurface,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, FlatPurple),
                modifier = Modifier
                    .clickable(onClick = onOpenSelectedNodeMenu)
                    .testTag("open_selected_component_menu_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = FlatPurpleBright,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Edit / Add",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextHighContrast
                        )
                    )
                }
            }

            SmallIconAction(
                icon = Icons.Outlined.GridOn,
                contentDescription = "Toggle Layout Bounds",
                tint = if (showLayoutBounds) FlatPurpleBright else TextMediumContrast,
                onClick = onToggleBounds
            )

            SmallIconAction(
                icon = if (isDarkPreviewDevice) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                contentDescription = "Toggle Device Theme",
                tint = if (isDarkPreviewDevice) FlatAmberWarning else TextMediumContrast,
                onClick = onToggleDeviceTheme
            )
        }
    }
    HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
}

@Composable
private fun SmallIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(DarkGraySurface)
            .border(1.dp, DarkGrayBorder, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
    }
}

// ============================================================================
// ON-SCREEN MENU 1: COMPONENT PLACEMENT ACTIONS + ATTRIBUTES INSPECTOR
// ============================================================================

@Composable
private fun ComponentActionAndAttributesDialog(
    rootNode: XmlViewNode,
    selectedNode: XmlViewNode,
    onDismiss: () -> Unit,
    onRequestAddAtPlacement: (InsertionPlacement) -> Unit,
    onUpdateAttribute: (String, String?) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val isRootNode = selectedNode.id == rootNode.id
    val placements = remember(rootNode, selectedNode) {
        XmlLayoutParserSerializer.getAvailablePlacementsForNode(rootNode, selectedNode)
    }
    val attrs = selectedNode.attributes
    val shortTag = selectedNode.shortTagName

    var customAttrName by remember(selectedNode.id) { mutableStateOf("") }
    var customAttrValue by remember(selectedNode.id) { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = DarkGraySurface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, DarkGrayBorder),
            shadowElevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f)
                .testTag("component_context_menu_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Dialog Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DarkGraySurfaceElevated)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(DevBinDimensions.PanelCorner))
                                .background(if (selectedNode.isContainer) FlatBlueSurface else FlatPurpleSurface)
                                .border(
                                    1.dp,
                                    if (selectedNode.isContainer) FlatBlue else FlatPurple,
                                    RoundedCornerShape(DevBinDimensions.PanelCorner)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (selectedNode.isContainer) Icons.Outlined.Layers else Icons.Outlined.Widgets,
                                contentDescription = null,
                                tint = if (selectedNode.isContainer) FlatBlueBright else FlatPurpleBright,
                                modifier = Modifier.size(DevBinDimensions.IconSmall)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = selectedNode.shortTagName,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = TextHighContrast
                                )
                            )
                            Text(
                                text = if (selectedNode.androidId.isNotEmpty()) {
                                    "@+id/${selectedNode.androidId} • ${selectedNode.layoutWidth} × ${selectedNode.layoutHeight}"
                                } else if (isRootNode) {
                                    "Root Container • ${selectedNode.layoutWidth} × ${selectedNode.layoutHeight}"
                                } else {
                                    "${selectedNode.layoutWidth} × ${selectedNode.layoutHeight}"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = TextMediumContrast
                                )
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!isRootNode) {
                            SmallIconAction(
                                icon = Icons.Outlined.ArrowUpward,
                                contentDescription = "Move Up",
                                tint = TextHighContrast,
                                onClick = onMoveUp
                            )
                            SmallIconAction(
                                icon = Icons.Outlined.ArrowDownward,
                                contentDescription = "Move Down",
                                tint = TextHighContrast,
                                onClick = onMoveDown
                            )
                            SmallIconAction(
                                icon = Icons.Outlined.ContentCopy,
                                contentDescription = "Duplicate",
                                tint = FlatBlueBright,
                                onClick = onDuplicate
                            )
                            SmallIconAction(
                                icon = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete",
                                tint = FlatRedError,
                                onClick = onDelete
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close Menu",
                                tint = TextHighContrast,
                                modifier = Modifier.size(DevBinDimensions.IconSmall)
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

                // Scrollable Body: 1. Add Component Placement Buttons at Top + 2. Attributes below
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // SECTION A: ADD NEW COMPONENT (PLACEMENT BUTTONS AT THE VERY TOP)
                    Surface(
                        color = DarkGraySurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, FlatGreen.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    tint = FlatGreenBright,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Add New Component (Choose Position)",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = FlatGreenBright,
                                        fontSize = 12.sp
                                    )
                                )
                            }

                            Text(
                                text = if (selectedNode.isContainer) {
                                    "Select where to place the new component relative to <${selectedNode.shortTagName}>:"
                                } else {
                                    "Select where to insert a sibling component next to <${selectedNode.shortTagName}>:"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = TextMediumContrast,
                                    fontSize = 11.sp
                                )
                            )

                            val chunkedPlacements = placements.chunked(2)
                            for (rowPair in chunkedPlacements) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    for (placement in rowPair) {
                                        val isInside = placement.name.startsWith("INSIDE_")
                                        Surface(
                                            color = if (isInside) FlatGreenSurface else FlatBlueSurface,
                                            shape = RoundedCornerShape(DevBinDimensions.PanelCorner),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isInside) FlatGreen.copy(alpha = 0.75f) else FlatBlue.copy(alpha = 0.75f)
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { onRequestAddAtPlacement(placement) }
                                                .testTag("placement_btn_${placement.name.lowercase()}")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Add,
                                                        contentDescription = null,
                                                        tint = if (isInside) FlatGreenBright else FlatBlueBright,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = placement.label,
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isInside) FlatGreenBright else FlatBlueBright
                                                        )
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = placement.description,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 9.sp,
                                                        color = TextMediumContrast
                                                    ),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    if (rowPair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    // SECTION B: COMPONENT ATTRIBUTES & PROPERTIES
                    // 1. Identity (android:id)
                    AttributeSectionCard(title = "Component ID (android:id)") {
                        val currentId = selectedNode.androidId
                        OutlinedTextField(
                            value = currentId,
                            onValueChange = { newRawId ->
                                val cleaned = newRawId.trim().removePrefix("@+id/").removePrefix("@id/")
                                if (cleaned.isEmpty()) {
                                    onUpdateAttribute("android:id", null)
                                } else {
                                    onUpdateAttribute("android:id", "@+id/$cleaned")
                                }
                            },
                            label = { Text("ID (@+id/...)", fontSize = 11.sp) },
                            placeholder = { Text("e.g. btn_submit or greeting_text", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                color = TextHighContrast,
                                fontSize = 12.sp
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkGrayDeepCanvas,
                                unfocusedContainerColor = DarkGrayDeepCanvas,
                                focusedBorderColor = FlatPurple,
                                unfocusedBorderColor = DarkGrayBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("attr_id_input")
                        )
                    }

                    // 2. Dimensions (layout_width, layout_height, layout_weight)
                    AttributeSectionCard(title = "Layout Dimensions (Width, Height & Weight)") {
                        Text(
                            text = "Width (android:layout_width): ${selectedNode.layoutWidth}",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        QuickValueChipRow(
                            options = listOf("match_parent", "wrap_content", "0dp", "48dp", "96dp", "140dp", "200dp", "280dp"),
                            currentValue = selectedNode.layoutWidth,
                            onSelect = { onUpdateAttribute("android:layout_width", it) }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = selectedNode.layoutWidth,
                            onValueChange = { if (it.isNotBlank()) onUpdateAttribute("android:layout_width", it.trim()) },
                            label = { Text("android:layout_width (match_parent, wrap_content, or dp)", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                color = TextHighContrast,
                                fontSize = 12.sp
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkGrayDeepCanvas,
                                unfocusedContainerColor = DarkGrayDeepCanvas,
                                focusedBorderColor = FlatPurple,
                                unfocusedBorderColor = DarkGrayBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Height (android:layout_height): ${selectedNode.layoutHeight}",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        QuickValueChipRow(
                            options = listOf("match_parent", "wrap_content", "0dp", "48dp", "56dp", "96dp", "160dp", "240dp"),
                            currentValue = selectedNode.layoutHeight,
                            onSelect = { onUpdateAttribute("android:layout_height", it) }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = selectedNode.layoutHeight,
                            onValueChange = { if (it.isNotBlank()) onUpdateAttribute("android:layout_height", it.trim()) },
                            label = { Text("android:layout_height (match_parent, wrap_content, or dp)", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                color = TextHighContrast,
                                fontSize = 12.sp
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkGrayDeepCanvas,
                                unfocusedContainerColor = DarkGrayDeepCanvas,
                                focusedBorderColor = FlatPurple,
                                unfocusedBorderColor = DarkGrayBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (!isRootNode) {
                            Spacer(modifier = Modifier.height(10.dp))
                            val curWeight = attrs["android:layout_weight"].orEmpty()
                            Text(
                                text = "Linear Weight (android:layout_weight): ${curWeight.ifEmpty { "none" }}",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            QuickValueChipRow(
                                options = listOf("", "1", "2", "3", "0.5"),
                                displayLabels = mapOf("" to "None"),
                                currentValue = curWeight,
                                onSelect = { value ->
                                    onUpdateAttribute("android:layout_weight", value.ifEmpty { null })
                                }
                            )
                        }
                    }

                    // 3. Container Orientation & Gravity
                    if (selectedNode.isContainer) {
                        AttributeSectionCard(title = "Container Layout Rules (Orientation & Gravity)") {
                            if (shortTag == "LinearLayout" || shortTag == "RadioGroup") {
                                val curOrientation = attrs["android:orientation"] ?: "vertical"
                                Text(
                                    text = "Orientation (android:orientation)",
                                    style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                QuickValueChipRow(
                                    options = listOf("vertical", "horizontal"),
                                    currentValue = curOrientation,
                                    onSelect = { onUpdateAttribute("android:orientation", it) }
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }

                            if (shortTag == "GridLayout") {
                                val colCount = attrs["android:columnCount"] ?: "2"
                                Text(
                                    text = "Column Count (android:columnCount)",
                                    style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                QuickValueChipRow(
                                    options = listOf("1", "2", "3", "4"),
                                    currentValue = colCount,
                                    onSelect = { onUpdateAttribute("android:columnCount", it) }
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }

                            val curGravity = attrs["android:gravity"].orEmpty()
                            Text(
                                text = "Content Gravity (android:gravity)",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            QuickValueChipRow(
                                options = listOf("", "center", "center_vertical", "center_horizontal", "start", "end", "bottom"),
                                displayLabels = mapOf("" to "Default"),
                                currentValue = curGravity,
                                onSelect = { onUpdateAttribute("android:gravity", it.ifEmpty { null }) }
                            )
                        }
                    }

                    // 4. Text, Hint & Typography
                    AttributeSectionCard(title = "Text, Hint & Typography") {
                        val textKey = if (shortTag == "Toolbar") "android:title" else "android:text"
                        val currentText = attrs[textKey].orEmpty()
                        OutlinedTextField(
                            value = currentText,
                            onValueChange = { newText ->
                                onUpdateAttribute(textKey, newText.ifEmpty { null })
                            },
                            label = { Text("$textKey (Display Text)", fontSize = 11.sp) },
                            singleLine = false,
                            maxLines = 3,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = TextHighContrast,
                                fontSize = 12.sp
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkGrayDeepCanvas,
                                unfocusedContainerColor = DarkGrayDeepCanvas,
                                focusedBorderColor = FlatPurple,
                                unfocusedBorderColor = DarkGrayBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("attr_text_input")
                        )

                        if (shortTag.contains("EditText") || shortTag.contains("AutoComplete") || shortTag == "SearchView") {
                            Spacer(modifier = Modifier.height(8.dp))
                            val hintKey = if (shortTag == "SearchView") "android:queryHint" else "android:hint"
                            val currentHint = attrs[hintKey].orEmpty()
                            OutlinedTextField(
                                value = currentHint,
                                onValueChange = { newHint ->
                                    onUpdateAttribute(hintKey, newHint.ifEmpty { null })
                                },
                                label = { Text("$hintKey (Placeholder Hint)", fontSize = 11.sp) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    color = TextHighContrast,
                                    fontSize = 12.sp
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = DarkGrayDeepCanvas,
                                    unfocusedContainerColor = DarkGrayDeepCanvas,
                                    focusedBorderColor = FlatPurple,
                                    unfocusedBorderColor = DarkGrayBorder
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        val curTextSize = attrs["android:textSize"].orEmpty()
                        Text(
                            text = "Font Size (android:textSize): ${curTextSize.ifEmpty { "default" }}",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        QuickValueChipRow(
                            options = listOf("12sp", "14sp", "16sp", "18sp", "20sp", "24sp", "28sp", "32sp"),
                            currentValue = curTextSize,
                            onSelect = { onUpdateAttribute("android:textSize", it) }
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        val curTextStyle = attrs["android:textStyle"].orEmpty()
                        Text(
                            text = "Font Style (android:textStyle)",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        QuickValueChipRow(
                            options = listOf("normal", "bold", "italic", "bold|italic"),
                            currentValue = curTextStyle.ifEmpty { "normal" },
                            onSelect = { style ->
                                onUpdateAttribute("android:textStyle", if (style == "normal") null else style)
                            }
                        )
                    }

                    // 5. Colors (Background & Text Color)
                    AttributeSectionCard(title = "Colors (Background & Text Color)") {
                        val curBg = attrs["android:background"].orEmpty()
                        Text(
                            text = "Background (android:background): ${curBg.ifEmpty { "transparent / default" }}",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        ColorPaletteSwatchesRow(
                            currentHex = curBg,
                            onSelectHex = { hex -> onUpdateAttribute("android:background", hex) }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = curBg,
                            onValueChange = { onUpdateAttribute("android:background", it.trim().ifEmpty { null }) },
                            label = { Text("android:background (e.g. #FFFFFF or #3B82F6)", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                color = TextHighContrast,
                                fontSize = 12.sp
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkGrayDeepCanvas,
                                unfocusedContainerColor = DarkGrayDeepCanvas,
                                focusedBorderColor = FlatPurple,
                                unfocusedBorderColor = DarkGrayBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        val curTextColor = attrs["android:textColor"].orEmpty()
                        Text(
                            text = "Text Color (android:textColor): ${curTextColor.ifEmpty { "default" }}",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        ColorPaletteSwatchesRow(
                            currentHex = curTextColor,
                            onSelectHex = { hex -> onUpdateAttribute("android:textColor", hex) }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = curTextColor,
                            onValueChange = { onUpdateAttribute("android:textColor", it.trim().ifEmpty { null }) },
                            label = { Text("android:textColor (e.g. #212121 or #FFFFFF)", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                color = TextHighContrast,
                                fontSize = 12.sp
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkGrayDeepCanvas,
                                unfocusedContainerColor = DarkGrayDeepCanvas,
                                focusedBorderColor = FlatPurple,
                                unfocusedBorderColor = DarkGrayBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 6. Spacing & Alignment (Padding, Margin, Layout Gravity, Visibility)
                    AttributeSectionCard(title = "Spacing, Alignment & Visibility") {
                        val curPadding = attrs["android:padding"].orEmpty()
                        Text(
                            text = "Padding (android:padding): ${curPadding.ifEmpty { "0dp" }}",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        QuickValueChipRow(
                            options = listOf("", "4dp", "8dp", "12dp", "16dp", "24dp", "32dp"),
                            displayLabels = mapOf("" to "0dp"),
                            currentValue = curPadding,
                            onSelect = { onUpdateAttribute("android:padding", it.ifEmpty { null }) }
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        val curMargin = attrs["android:layout_margin"].orEmpty()
                        Text(
                            text = "Margin (android:layout_margin): ${curMargin.ifEmpty { "0dp" }}",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        QuickValueChipRow(
                            options = listOf("", "4dp", "8dp", "12dp", "16dp", "24dp", "32dp"),
                            displayLabels = mapOf("" to "0dp"),
                            currentValue = curMargin,
                            onSelect = { onUpdateAttribute("android:layout_margin", it.ifEmpty { null }) }
                        )

                        if (!isRootNode) {
                            Spacer(modifier = Modifier.height(10.dp))
                            val curLayoutGravity = attrs["android:layout_gravity"].orEmpty()
                            Text(
                                text = "Layout Gravity in Parent (android:layout_gravity)",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            QuickValueChipRow(
                                options = listOf("", "start", "center_horizontal", "end", "center", "center_vertical", "bottom"),
                                displayLabels = mapOf("" to "Default"),
                                currentValue = curLayoutGravity,
                                onSelect = { onUpdateAttribute("android:layout_gravity", it.ifEmpty { null }) }
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        val curVisibility = attrs["android:visibility"] ?: "visible"
                        Text(
                            text = "Visibility (android:visibility)",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        QuickValueChipRow(
                            options = listOf("visible", "invisible", "gone"),
                            currentValue = curVisibility,
                            onSelect = { vis ->
                                onUpdateAttribute("android:visibility", if (vis == "visible") null else vis)
                            }
                        )
                    }

                    // 7. Widget-Specific State
                    if (shortTag in setOf("CheckBox", "RadioButton", "Switch", "ToggleButton", "CheckedTextView", "ProgressBar", "SeekBar", "RatingBar")) {
                        AttributeSectionCard(title = "Widget Specific State ($shortTag)") {
                            if (shortTag in setOf("CheckBox", "RadioButton", "Switch", "ToggleButton", "CheckedTextView")) {
                                val isChecked = (attrs["android:checked"] ?: "false").equals("true", ignoreCase = true)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Checked State (android:checked)",
                                        style = MaterialTheme.typography.bodySmall.copy(color = TextHighContrast)
                                    )
                                    Switch(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            onUpdateAttribute("android:checked", if (checked) "true" else "false")
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = FlatGreen
                                        )
                                    )
                                }
                            }

                            if (shortTag == "ProgressBar" || shortTag == "SeekBar") {
                                val curProgress = attrs["android:progress"] ?: "50"
                                Text(
                                    text = "Progress Value (android:progress): $curProgress",
                                    style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                QuickValueChipRow(
                                    options = listOf("0", "25", "50", "75", "100"),
                                    currentValue = curProgress,
                                    onSelect = { onUpdateAttribute("android:progress", it) }
                                )
                            }

                            if (shortTag == "RatingBar") {
                                val curRating = attrs["android:rating"] ?: "4.0"
                                Text(
                                    text = "Star Rating (android:rating): $curRating",
                                    style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                QuickValueChipRow(
                                    options = listOf("1.0", "2.0", "3.0", "3.5", "4.0", "4.5", "5.0"),
                                    currentValue = curRating,
                                    onSelect = { onUpdateAttribute("android:rating", it) }
                                )
                            }
                        }
                    }

                    // 8. Raw XML Attributes + Custom Attribute Adder
                    AttributeSectionCard(title = "All XML Attributes & Custom Attribute") {
                        for ((k, v) in attrs) {
                            if (k.startsWith("xmlns:")) continue
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(DarkGrayDeepCanvas, RoundedCornerShape(6.dp))
                                    .border(1.dp, DarkGrayBorder, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = k,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = FlatPurpleBright
                                        )
                                    )
                                    Text(
                                        text = "\"$v\"",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = FlatGreenBright
                                        )
                                    )
                                }
                                if (k != "android:layout_width" && k != "android:layout_height") {
                                    IconButton(
                                        onClick = { onUpdateAttribute(k, null) },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Remove Attribute",
                                            tint = FlatRedError,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Add or Override Custom XML Attribute:",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMediumContrast)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = customAttrName,
                                onValueChange = { customAttrName = it },
                                placeholder = { Text("Name (e.g. android:elevation)", fontSize = 10.sp) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = TextHighContrast
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = DarkGrayDeepCanvas,
                                    unfocusedContainerColor = DarkGrayDeepCanvas,
                                    focusedBorderColor = FlatPurple,
                                    unfocusedBorderColor = DarkGrayBorder
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = customAttrValue,
                                onValueChange = { customAttrValue = it },
                                placeholder = { Text("Value (e.g. 6dp)", fontSize = 10.sp) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = TextHighContrast
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = DarkGrayDeepCanvas,
                                    unfocusedContainerColor = DarkGrayDeepCanvas,
                                    focusedBorderColor = FlatPurple,
                                    unfocusedBorderColor = DarkGrayBorder
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val key = customAttrName.trim()
                                    val value = customAttrValue.trim()
                                    if (key.isNotEmpty() && value.isNotEmpty()) {
                                        onUpdateAttribute(key, value)
                                        customAttrName = ""
                                        customAttrValue = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FlatPurple,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                shape = RoundedCornerShape(DevBinDimensions.PanelCorner)
                            ) {
                                Text("Set", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// ON-SCREEN MENU 2: SECONDARY COMPONENT PICKER MENU (ALL ANDROID COMPONENTS)
// ============================================================================

@Composable
private fun AddComponentPickerDialog(
    targetNode: XmlViewNode,
    placement: InsertionPlacement,
    onDismiss: () -> Unit,
    onSelectComponentSpec: (AndroidWidgetSpec) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(AndroidWidgetCategory.ALL) }

    val filteredSpecs = remember(searchQuery, selectedCategory) {
        AndroidWidgetCatalog.allSpecs.filter { spec ->
            val matchesCategory = selectedCategory == AndroidWidgetCategory.ALL || spec.category == selectedCategory
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                spec.displayName.contains(q, ignoreCase = true) ||
                spec.subtitle.contains(q, ignoreCase = true) ||
                spec.tagName.contains(q, ignoreCase = true)
            matchesCategory && matchesQuery
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = DarkGraySurface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, DarkGrayBorder),
            shadowElevation = 18.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f)
                .testTag("add_component_picker_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DarkGraySurfaceElevated)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back to Component Menu",
                                tint = TextHighContrast,
                                modifier = Modifier.size(DevBinDimensions.IconSmall)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = "Select Android Component",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = TextHighContrast
                                )
                            )
                            Text(
                                text = "${placement.label} • Target: <${targetNode.shortTagName}>",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = FlatGreenBright
                                )
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close Picker",
                            tint = TextHighContrast,
                            modifier = Modifier.size(DevBinDimensions.IconSmall)
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                text = "Search components (Button, TextView, RecyclerView, CardView...)",
                                fontSize = 11.sp,
                                color = TextLowContrast
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = TextMediumContrast,
                                modifier = Modifier.size(DevBinDimensions.IconSmall)
                            )
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = TextHighContrast,
                            fontSize = 12.sp
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = DarkGrayDeepCanvas,
                            unfocusedContainerColor = DarkGrayDeepCanvas,
                            focusedBorderColor = FlatPurple,
                            unfocusedBorderColor = DarkGrayBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("palette_search_input")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(AndroidWidgetCategory.entries) { category ->
                            val isSelected = selectedCategory == category
                            Surface(
                                color = if (isSelected) FlatBlueSurface else DarkGrayDeepCanvas,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, if (isSelected) FlatBlue else DarkGrayBorder),
                                modifier = Modifier.clickable { selectedCategory = category }
                            ) {
                                Text(
                                    text = category.title,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) FlatBlueBright else TextMediumContrast
                                    ),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filteredSpecs, key = { it.specId }) { spec ->
                            Surface(
                                color = DarkGraySurfaceElevated,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, DarkGrayBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectComponentSpec(spec) }
                                    .testTag("palette_item_${spec.specId}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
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
                                                .background(if (spec.isContainer) FlatBlueSurface else FlatPurpleSurface)
                                                .border(
                                                    1.dp,
                                                    if (spec.isContainer) FlatBlue.copy(alpha = 0.6f) else FlatPurple.copy(alpha = 0.6f),
                                                    RoundedCornerShape(DevBinDimensions.PanelCorner)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (spec.isContainer) Icons.Outlined.Layers else Icons.Outlined.Widgets,
                                                contentDescription = null,
                                                tint = if (spec.isContainer) FlatBlueBright else FlatPurpleBright,
                                                modifier = Modifier.size(DevBinDimensions.IconSmall)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = spec.displayName,
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 13.sp,
                                                        color = TextHighContrast
                                                    )
                                                )
                                                if (spec.isContainer) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "ViewGroup",
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontSize = 9.sp,
                                                            color = FlatBlueBright
                                                        ),
                                                        modifier = Modifier
                                                            .background(FlatBlueSurface, RoundedCornerShape(DevBinDimensions.Corner))
                                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "${spec.subtitle}  •  <${spec.tagName}>",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 11.sp,
                                                    color = TextMediumContrast
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Surface(
                                        color = FlatGreenSurface,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, FlatGreen.copy(alpha = 0.65f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Add,
                                                contentDescription = null,
                                                tint = FlatGreenBright,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = "Insert",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = FlatGreenBright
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
        }
    }
}

// ============================================================================
// RIGHT SLIDE-OUT DRAWER: COMPONENT HIERARCHY TREE
// ============================================================================

@Composable
private fun RightSlidingHierarchyDrawer(
    rootNode: XmlViewNode,
    selectedNodeId: String,
    onSelectNode: (String) -> Unit,
    onOpenNodeMenu: (String) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onCloseDrawer: () -> Unit
) {
    val flattened = remember(rootNode) {
        XmlLayoutParserSerializer.flattenTreeWithDepth(rootNode)
    }

    Surface(
        color = DarkGraySurface,
        shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
        border = BorderStroke(1.dp, DarkGrayBorder),
        shadowElevation = 16.dp,
        modifier = Modifier
            .fillMaxHeight()
            .width(310.dp)
            .testTag("right_hierarchy_tree_drawer")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Drawer Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkGraySurfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.AccountTree,
                        contentDescription = null,
                        tint = FlatPurpleBright,
                        modifier = Modifier.size(DevBinDimensions.IconSmall)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Component Tree",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = TextHighContrast
                            )
                        )
                        Text(
                            text = "${flattened.size} view(s) in hierarchy",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                color = TextMediumContrast
                            )
                        )
                    }
                }

                IconButton(
                    onClick = onCloseDrawer,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close Component Tree Drawer",
                        tint = TextHighContrast,
                        modifier = Modifier.size(DevBinDimensions.IconSmall)
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(flattened, key = { it.first.id }) { (node, depth) ->
                    val isSelected = node.id == selectedNodeId
                    val isRoot = depth == 0
                    Surface(
                        color = if (isSelected) FlatPurpleSurface else DarkGraySurfaceElevated,
                        shape = RoundedCornerShape(DevBinDimensions.PanelCorner),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) FlatPurple else DarkGrayBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (depth * 12).coerceAtMost(72).dp)
                            .clickable {
                                onSelectNode(node.id)
                                onOpenNodeMenu(node.id)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (node.isContainer) Icons.Outlined.Layers else Icons.Outlined.Widgets,
                                    contentDescription = null,
                                    tint = if (node.isContainer) FlatBlueBright else FlatPurpleBright,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = node.shortTagName,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                color = TextHighContrast
                                            )
                                        )
                                        if (node.androidId.isNotEmpty()) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "#${node.androidId}",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 9.sp,
                                                    color = FlatGreenBright
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${node.layoutWidth} × ${node.layoutHeight}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = TextMediumContrast
                                        )
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                SmallIconAction(
                                    icon = Icons.Outlined.Tune,
                                    contentDescription = "Edit / Add",
                                    tint = FlatPurpleBright,
                                    onClick = { onOpenNodeMenu(node.id) }
                                )
                                if (!isRoot) {
                                    SmallIconAction(
                                        icon = Icons.Outlined.ArrowUpward,
                                        contentDescription = "Move Up",
                                        tint = TextHighContrast,
                                        onClick = { onMoveUp(node.id) }
                                    )
                                    SmallIconAction(
                                        icon = Icons.Outlined.ArrowDownward,
                                        contentDescription = "Move Down",
                                        tint = TextHighContrast,
                                        onClick = { onMoveDown(node.id) }
                                    )
                                    SmallIconAction(
                                        icon = Icons.Outlined.ContentCopy,
                                        contentDescription = "Duplicate",
                                        tint = FlatBlueBright,
                                        onClick = { onDuplicate(node.id) }
                                    )
                                    SmallIconAction(
                                        icon = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete",
                                        tint = FlatRedError,
                                        onClick = { onDelete(node.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttributeSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = DarkGraySurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, DarkGrayBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = FlatPurpleBright,
                    fontSize = 12.sp
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun QuickValueChipRow(
    options: List<String>,
    displayLabels: Map<String, String> = emptyMap(),
    currentValue: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (opt in options) {
            val isSelected = currentValue == opt
            val label = displayLabels[opt] ?: opt
            Surface(
                color = if (isSelected) FlatPurpleSurface else DarkGrayDeepCanvas,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, if (isSelected) FlatPurple else DarkGrayBorder),
                modifier = Modifier.clickable { onSelect(opt) }
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) FlatPurpleBright else TextMediumContrast
                    ),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun ColorPaletteSwatchesRow(
    currentHex: String,
    onSelectHex: (String?) -> Unit
) {
    val swatches = listOf(
        null to "Clear",
        "#FFFFFF" to "White",
        "#F8FAFC" to "Light",
        "#E2E8F0" to "Gray",
        "#212121" to "Dark",
        "#000000" to "Black",
        "#3B82F6" to "Blue",
        "#8B5CF6" to "Purple",
        "#10B981" to "Green",
        "#F59E0B" to "Amber",
        "#EF4444" to "Red",
        "#EC4899" to "Pink"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for ((hex, label) in swatches) {
            val isSelected = (hex == null && currentHex.isEmpty()) ||
                (hex != null && currentHex.equals(hex, ignoreCase = true))
            if (hex == null) {
                Surface(
                    color = DarkGrayDeepCanvas,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (isSelected) FlatPurple else DarkGrayBorder),
                    modifier = Modifier.clickable { onSelectHex(null) }
                ) {
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        color = TextMediumContrast,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            } else {
                val colorObj = parseXmlColor(hex, Color.White)
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(colorObj)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) FlatPurpleBright else Color(0xFF64748B),
                            shape = CircleShape
                        )
                        .clickable { onSelectHex(hex) },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = if (hex == "#FFFFFF" || hex == "#F8FAFC" || hex == "#E2E8F0") Color.Black else Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}
