package com.example.ui.modules.layoutdesigner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.FlatAmberWarning
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatBlueBright
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.FlatPurpleBright

enum class DesignerPreviewMode {
    DESIGN,
    BLUEPRINT,
    SPLIT
}

/**
 * Renders a live interactive Android smartphone emulator frame (standard 9:19 phone aspect ratio)
 * for the [XmlViewNode] hierarchy. Tapping any view invokes [onTapNode] to open the component's
 * placement & attribute menu.
 */
@Composable
fun XmlLiveDevicePreview(
    rootNode: XmlViewNode,
    selectedNodeId: String,
    previewMode: DesignerPreviewMode,
    showLayoutBounds: Boolean,
    isDarkPreviewDevice: Boolean,
    onTapNode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isBlueprint = previewMode == DesignerPreviewMode.BLUEPRINT
    val deviceSurfaceColor = when {
        isBlueprint -> Color(0xFF0E2238)
        isDarkPreviewDevice -> Color(0xFF14161B)
        else -> Color(0xFFFAFAFA)
    }
    val deviceStatusBarColor = when {
        isBlueprint -> Color(0xFF0A192B)
        isDarkPreviewDevice -> Color(0xFF0E1014)
        else -> Color(0xFFE2E8F0)
    }
    val statusBarTextColor = when {
        isBlueprint -> Color(0xFF38BDF8)
        isDarkPreviewDevice -> Color(0xFFE2E8F0)
        else -> Color(0xFF334155)
    }
    val outerChassisColor = if (isBlueprint) Color(0xFF071320) else Color(0xFF1E222B)
    val outerBezelBorder = if (isBlueprint) Color(0xFF0284C7) else Color(0xFF3B4252)

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // Outer Smartphone Chassis with standard 9:19 phone aspect ratio
        Surface(
            color = outerChassisColor,
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(2.5.dp, outerBezelBorder),
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(9f / 19f, matchHeightConstraintsFirst = true)
                .testTag("xml_live_device_frame")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(deviceSurfaceColor)
            ) {
                // Simulated Android Device Status Bar + Front Camera Punch-Hole
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .background(deviceStatusBarColor)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "9:41",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = statusBarTextColor
                        )
                    )
                    // Front punch-hole camera dot
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0B0D12))
                            .border(0.5.dp, statusBarTextColor.copy(alpha = 0.35f), CircleShape)
                    )
                    Text(
                        text = "5G 100%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = statusBarTextColor
                        )
                    )
                }

                // Main Activity Content Viewport (with exact viewport height for root match_parent)
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val screenViewportHeight = maxHeight
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        RenderXmlNodeItem(
                            node = rootNode,
                            isRootNode = true,
                            screenViewportHeight = screenViewportHeight,
                            selectedNodeId = selectedNodeId,
                            isBlueprint = isBlueprint,
                            showLayoutBounds = showLayoutBounds,
                            isDarkPreviewDevice = isDarkPreviewDevice,
                            onTapNode = onTapNode,
                            parentModifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Simulated Gesture Navigation Bar at bottom of phone screen
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .background(deviceStatusBarColor),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(72.dp)
                            .height(3.5.dp)
                            .clip(CircleShape)
                            .background(statusBarTextColor.copy(alpha = 0.45f))
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderXmlNodeItem(
    node: XmlViewNode,
    isRootNode: Boolean = false,
    screenViewportHeight: Dp = 480.dp,
    selectedNodeId: String,
    isBlueprint: Boolean,
    showLayoutBounds: Boolean,
    isDarkPreviewDevice: Boolean,
    onTapNode: (String) -> Unit,
    parentModifier: Modifier = Modifier
) {
    val visibility = node.attributes["android:visibility"] ?: "visible"
    if (visibility.equals("gone", ignoreCase = true)) {
        return
    }

    val isSelected = node.id == selectedNodeId
    val alphaVal = (node.attributes["android:alpha"]?.toFloatOrNull() ?: 1f).coerceIn(0.1f, 1f)
    val effectiveAlpha = if (visibility.equals("invisible", ignoreCase = true)) 0.25f else alphaVal

    val marginValues = parseMarginPadding(node.attributes, isMargin = true)
    val paddingValues = parseMarginPadding(node.attributes, isMargin = false)

    val rawWidth = node.layoutWidth
    val rawHeight = node.layoutHeight

    var sizeModifier: Modifier = parentModifier.padding(marginValues)
    sizeModifier = when {
        rawWidth.equals("match_parent", ignoreCase = true) ||
            rawWidth.equals("fill_parent", ignoreCase = true) -> sizeModifier.fillMaxWidth()
        rawWidth.equals("wrap_content", ignoreCase = true) || rawWidth == "0dp" -> sizeModifier
        else -> {
            val dpVal = parseDpValue(rawWidth, 0.dp)
            if (dpVal > 0.dp) sizeModifier.width(dpVal.coerceAtMost(360.dp)) else sizeModifier
        }
    }

    sizeModifier = when {
        rawHeight.equals("match_parent", ignoreCase = true) ||
            rawHeight.equals("fill_parent", ignoreCase = true) -> {
            if (isRootNode) {
                sizeModifier.heightIn(min = screenViewportHeight)
            } else {
                sizeModifier.heightIn(min = 120.dp)
            }
        }
        rawHeight.equals("wrap_content", ignoreCase = true) || rawHeight == "0dp" -> {
            if (isRootNode) {
                sizeModifier.heightIn(min = screenViewportHeight)
            } else {
                sizeModifier
            }
        }
        else -> {
            val dpVal = parseDpValue(rawHeight, 0.dp)
            if (dpVal > 0.dp) sizeModifier.height(dpVal.coerceAtMost(480.dp)) else sizeModifier
        }
    }

    val explicitBgColor = parseXmlColor(
        raw = node.attributes["android:background"] ?: node.attributes["app:cardBackgroundColor"],
        defaultColor = Color.Transparent
    )
    val bgColor = if (isBlueprint) {
        if (isSelected) Color(0xFF0284C7).copy(alpha = 0.22f) else Color(0xFF0F2942).copy(alpha = 0.45f)
    } else {
        explicitBgColor
    }

    val borderStrokeColor = when {
        isSelected -> if (isBlueprint) Color(0xFF38BDF8) else FlatPurple
        isBlueprint -> Color(0xFF0284C7).copy(alpha = 0.65f)
        showLayoutBounds -> if (node.isContainer) FlatBlue.copy(alpha = 0.42f) else Color(0xFF94A3B8).copy(alpha = 0.45f)
        else -> Color.Transparent
    }
    val borderWidth = if (isSelected) 2.dp else if (isBlueprint || showLayoutBounds) 1.dp else 0.dp

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = sizeModifier
            .alpha(effectiveAlpha)
            .background(bgColor, RoundedCornerShape(if (node.shortTagName.contains("CardView")) 12.dp else 2.dp))
            .then(
                if (borderWidth > 0.dp) {
                    Modifier.border(
                        width = borderWidth,
                        color = borderStrokeColor,
                        shape = RoundedCornerShape(if (node.shortTagName.contains("CardView")) 12.dp else 3.dp)
                    )
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                onTapNode(node.id)
            }
            .padding(paddingValues)
    ) {
        RenderWidgetContent(
            node = node,
            isRootNode = isRootNode,
            screenViewportHeight = screenViewportHeight,
            selectedNodeId = selectedNodeId,
            isBlueprint = isBlueprint,
            showLayoutBounds = showLayoutBounds,
            isDarkPreviewDevice = isDarkPreviewDevice,
            onTapNode = onTapNode
        )

        // Selection Badge Overlay
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(
                        color = if (isBlueprint) Color(0xFF0284C7) else FlatPurple,
                        shape = RoundedCornerShape(bottomStart = 6.dp, topEnd = 2.dp)
                    )
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                val label = if (node.androidId.isNotEmpty()) {
                    "${node.shortTagName} #${node.androidId}"
                } else {
                    node.shortTagName
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                )
            }
        }
    }
}

@Composable
private fun RenderWidgetContent(
    node: XmlViewNode,
    isRootNode: Boolean,
    screenViewportHeight: Dp,
    selectedNodeId: String,
    isBlueprint: Boolean,
    showLayoutBounds: Boolean,
    isDarkPreviewDevice: Boolean,
    onTapNode: (String) -> Unit
) {
    val shortTag = node.shortTagName
    val defaultContentTextColor = when {
        isBlueprint -> Color(0xFF7DD3FC)
        isDarkPreviewDevice -> Color(0xFFF1F5F9)
        else -> Color(0xFF1E293B)
    }
    val containerMinHeight = if (isRootNode && node.layoutHeight.equals("match_parent", ignoreCase = true)) {
        (screenViewportHeight - 36.dp).coerceAtLeast(160.dp)
    } else {
        32.dp
    }

    when (shortTag) {
        "LinearLayout", "RadioGroup", "TableLayout", "AppBarLayout" -> {
            val orientation = node.attributes["android:orientation"] ?: "vertical"
            val gravity = node.attributes["android:gravity"] ?: ""
            if (orientation.equals("horizontal", ignoreCase = true)) {
                val verticalAlign = parseVerticalAlignment(gravity)
                val horizontalArrange = parseHorizontalArrangement(gravity)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = containerMinHeight),
                    verticalAlignment = verticalAlign,
                    horizontalArrangement = horizontalArrange
                ) {
                    if (node.children.isEmpty()) {
                        EmptyContainerPlaceholder(node, isBlueprint)
                    } else {
                        for (child in node.children) {
                            val childModifier = buildLinearRowChildModifier(child)
                            RenderXmlNodeItem(
                                node = child,
                                selectedNodeId = selectedNodeId,
                                isBlueprint = isBlueprint,
                                showLayoutBounds = showLayoutBounds,
                                isDarkPreviewDevice = isDarkPreviewDevice,
                                onTapNode = onTapNode,
                                parentModifier = childModifier
                            )
                        }
                    }
                }
            } else {
                val horizontalAlign = parseHorizontalAlignment(gravity)
                val verticalArrange = parseVerticalArrangement(gravity)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = containerMinHeight),
                    horizontalAlignment = horizontalAlign,
                    verticalArrangement = verticalArrange
                ) {
                    if (node.children.isEmpty()) {
                        EmptyContainerPlaceholder(node, isBlueprint)
                    } else {
                        for (child in node.children) {
                            val childModifier = buildLinearColumnChildModifier(child)
                            RenderXmlNodeItem(
                                node = child,
                                selectedNodeId = selectedNodeId,
                                isBlueprint = isBlueprint,
                                showLayoutBounds = showLayoutBounds,
                                isDarkPreviewDevice = isDarkPreviewDevice,
                                onTapNode = onTapNode,
                                parentModifier = childModifier
                            )
                        }
                    }
                }
            }
        }

        "TableRow" -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (node.children.isEmpty()) {
                    EmptyContainerPlaceholder(node, isBlueprint)
                } else {
                    for (child in node.children) {
                        RenderXmlNodeItem(
                            node = child,
                            selectedNodeId = selectedNodeId,
                            isBlueprint = isBlueprint,
                            showLayoutBounds = showLayoutBounds,
                            isDarkPreviewDevice = isDarkPreviewDevice,
                            onTapNode = onTapNode,
                            parentModifier = buildLinearRowChildModifier(child)
                        )
                    }
                }
            }
        }

        "GridLayout" -> {
            val colCount = (node.attributes["android:columnCount"]?.toIntOrNull() ?: 2).coerceIn(1, 6)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = containerMinHeight),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (node.children.isEmpty()) {
                    EmptyContainerPlaceholder(node, isBlueprint)
                } else {
                    val rows = node.children.chunked(colCount)
                    for (rowItems in rows) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (child in rowItems) {
                                Box(modifier = Modifier.weight(1f)) {
                                    RenderXmlNodeItem(
                                        node = child,
                                        selectedNodeId = selectedNodeId,
                                        isBlueprint = isBlueprint,
                                        showLayoutBounds = showLayoutBounds,
                                        isDarkPreviewDevice = isDarkPreviewDevice,
                                        onTapNode = onTapNode
                                    )
                                }
                            }
                            repeat((colCount - rowItems.size).coerceAtLeast(0)) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        "FrameLayout", "RelativeLayout", "ConstraintLayout", "CoordinatorLayout",
        "CardView", "MaterialCardView", "ScrollView", "NestedScrollView",
        "HorizontalScrollView", "SwipeRefreshLayout", "DrawerLayout" -> {
            val isCard = shortTag.contains("CardView")
            val cardRadius = parseDpValue(node.attributes["app:cardCornerRadius"], if (isCard) 12.dp else 0.dp)
            val cardElevation = parseDpValue(node.attributes["app:cardElevation"], if (isCard) 3.dp else 0.dp)
            val cardBg = parseXmlColor(
                node.attributes["app:cardBackgroundColor"] ?: node.attributes["android:background"],
                if (isBlueprint) Color(0xFF153454) else if (isCard) (if (isDarkPreviewDevice) Color(0xFF1F242D) else Color.White) else Color.Transparent
            )

            val contentComposable: @Composable () -> Unit = {
                if (node.children.isEmpty()) {
                    EmptyContainerPlaceholder(node, isBlueprint)
                } else if (shortTag == "RelativeLayout" || shortTag == "ConstraintLayout" || shortTag == "FrameLayout") {
                    val hasExplicitPositioning = node.children.any { ch ->
                        ch.attributes.keys.any { k ->
                            k.startsWith("android:layout_align") ||
                                k.startsWith("android:layout_center") ||
                                k.startsWith("app:layout_constraint") ||
                                k == "android:layout_gravity"
                        }
                    }
                    if (hasExplicitPositioning) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = containerMinHeight.coerceAtLeast(84.dp))
                        ) {
                            for (child in node.children) {
                                val align = resolveBoxAlignment(child)
                                Box(modifier = Modifier.align(align)) {
                                    RenderXmlNodeItem(
                                        node = child,
                                        selectedNodeId = selectedNodeId,
                                        isBlueprint = isBlueprint,
                                        showLayoutBounds = showLayoutBounds,
                                        isDarkPreviewDevice = isDarkPreviewDevice,
                                        onTapNode = onTapNode
                                    )
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = containerMinHeight),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (child in node.children) {
                                RenderXmlNodeItem(
                                    node = child,
                                    selectedNodeId = selectedNodeId,
                                    isBlueprint = isBlueprint,
                                    showLayoutBounds = showLayoutBounds,
                                    isDarkPreviewDevice = isDarkPreviewDevice,
                                    onTapNode = onTapNode
                                )
                            }
                        }
                    }
                } else if (shortTag == "HorizontalScrollView") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (child in node.children) {
                            RenderXmlNodeItem(
                                node = child,
                                selectedNodeId = selectedNodeId,
                                isBlueprint = isBlueprint,
                                showLayoutBounds = showLayoutBounds,
                                isDarkPreviewDevice = isDarkPreviewDevice,
                                onTapNode = onTapNode
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = containerMinHeight),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (child in node.children) {
                            RenderXmlNodeItem(
                                node = child,
                                selectedNodeId = selectedNodeId,
                                isBlueprint = isBlueprint,
                                showLayoutBounds = showLayoutBounds,
                                isDarkPreviewDevice = isDarkPreviewDevice,
                                onTapNode = onTapNode
                            )
                        }
                    }
                }
            }

            if (isCard && !isBlueprint) {
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(cardRadius),
                    shadowElevation = cardElevation,
                    border = BorderStroke(0.5.dp, Color(0xFFCBD5E1).copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.padding(8.dp)) {
                        contentComposable()
                    }
                }
            } else {
                contentComposable()
            }
        }

        "Toolbar" -> {
            val title = resolveDisplayText(
                node.attributes["android:title"] ?: node.attributes["app:title"],
                "App Title"
            )
            val titleColor = parseXmlColor(
                node.attributes["android:titleTextColor"] ?: node.attributes["app:titleTextColor"],
                if (isBlueprint) Color(0xFF7DD3FC) else Color.White
            )
            val barBg = parseXmlColor(
                node.attributes["android:background"],
                if (isBlueprint) Color(0xFF153454) else Color(0xFF1F2229)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(barBg)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Menu,
                        contentDescription = null,
                        tint = titleColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = titleColor,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = null,
                    tint = titleColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        "TextView", "TextClock", "Chronometer" -> {
            val defaultLabel = when (shortTag) {
                "TextClock" -> "14:32:09"
                "Chronometer" -> "00:42"
                else -> "TextView"
            }
            val text = resolveDisplayText(node.attributes["android:text"], defaultLabel)
            val textSize = parseSpValue(node.attributes["android:textSize"], 15.sp)
            val textColor = parseXmlColor(node.attributes["android:textColor"], defaultContentTextColor)
            val textStyleAttr = node.attributes["android:textStyle"] ?: ""
            val isBold = textStyleAttr.contains("bold", ignoreCase = true)
            val isItalic = textStyleAttr.contains("italic", ignoreCase = true)
            val textAlign = parseTextAlign(node.attributes["android:gravity"] ?: node.attributes["android:textAlignment"] ?: "")

            Text(
                text = text,
                fontSize = textSize,
                color = if (isBlueprint) Color(0xFF7DD3FC) else textColor,
                fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal,
                textAlign = textAlign,
                modifier = if (node.layoutWidth == "match_parent") Modifier.fillMaxWidth() else Modifier
            )
        }

        "CheckedTextView" -> {
            val text = resolveDisplayText(node.attributes["android:text"], "Checked Option")
            val checked = (node.attributes["android:checked"] ?: "true").equals("true", ignoreCase = true)
            val textColor = parseXmlColor(node.attributes["android:textColor"], defaultContentTextColor)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = text,
                    color = if (isBlueprint) Color(0xFF7DD3FC) else textColor,
                    fontSize = parseSpValue(node.attributes["android:textSize"], 15.sp)
                )
                Icon(
                    imageVector = if (checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = if (isBlueprint) Color(0xFF38BDF8) else FlatBlue,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        "EditText", "AutoCompleteTextView", "MultiAutoCompleteTextView" -> {
            val rawText = node.attributes["android:text"].orEmpty()
            val rawHint = node.attributes["android:hint"] ?: "Enter text..."
            val inputType = node.attributes["android:inputType"] ?: "text"
            val isPassword = inputType.contains("Password", ignoreCase = true)
            val displayed = when {
                rawText.isNotEmpty() && isPassword -> "•".repeat(rawText.length.coerceAtMost(12))
                rawText.isNotEmpty() -> resolveDisplayText(rawText, rawText)
                else -> resolveDisplayText(rawHint, "Enter text...")
            }
            val isShowingHint = rawText.isEmpty()
            val textColor = if (isBlueprint) {
                Color(0xFF7DD3FC)
            } else if (isShowingHint) {
                Color(0xFF94A3B8)
            } else {
                parseXmlColor(node.attributes["android:textColor"], defaultContentTextColor)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = displayed,
                        fontSize = parseSpValue(node.attributes["android:textSize"], 15.sp),
                        color = textColor,
                        maxLines = if (inputType.contains("MultiLine", ignoreCase = true)) 4 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (shortTag.contains("AutoComplete")) {
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 1.5.dp,
                    color = if (isBlueprint) Color(0xFF38BDF8) else FlatBlue
                )
            }
        }

        "Button", "ToggleButton", "Chip" -> {
            val isToggle = shortTag == "ToggleButton"
            val isChip = shortTag == "Chip"
            val checked = (node.attributes["android:checked"] ?: "true").equals("true", ignoreCase = true)
            val defaultBtnLabel = when {
                isToggle -> if (checked) (node.attributes["android:textOn"] ?: "ON") else (node.attributes["android:textOff"] ?: "OFF")
                isChip -> "Chip"
                else -> "Button"
            }
            val text = resolveDisplayText(node.attributes["android:text"], defaultBtnLabel)
            val btnBg = parseXmlColor(
                node.attributes["android:background"],
                when {
                    isBlueprint -> Color(0xFF0284C7).copy(alpha = 0.35f)
                    isChip -> Color(0xFFE2E8F0)
                    isToggle -> if (checked) FlatBlue else Color(0xFF64748B)
                    else -> FlatBlue
                }
            )
            val btnTextColor = parseXmlColor(
                node.attributes["android:textColor"],
                if (isBlueprint) Color(0xFFE0F2FE) else if (isChip) Color(0xFF1E293B) else Color.White
            )
            Surface(
                color = btnBg,
                shape = RoundedCornerShape(if (isChip) 50.dp else 8.dp),
                border = if (isBlueprint) BorderStroke(1.dp, Color(0xFF38BDF8)) else null
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (isChip) 12.dp else 16.dp,
                        vertical = if (isChip) 6.dp else 10.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (isChip) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = btnTextColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = text,
                        fontSize = parseSpValue(node.attributes["android:textSize"], 14.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = btnTextColor
                    )
                }
            }
        }

        "ImageButton", "FloatingActionButton" -> {
            val isFab = shortTag == "FloatingActionButton"
            val bg = parseXmlColor(
                node.attributes["android:background"],
                if (isBlueprint) Color(0xFF0284C7).copy(alpha = 0.35f) else if (isFab) FlatPurple else Color(0xFFE2E8F0)
            )
            Surface(
                color = bg,
                shape = if (isFab) CircleShape else RoundedCornerShape(8.dp),
                shadowElevation = if (isFab && !isBlueprint) 4.dp else 0.dp,
                modifier = Modifier.size(if (isFab) 52.dp else 44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isFab) Icons.Filled.Add else Icons.Outlined.Send,
                        contentDescription = null,
                        tint = if (isBlueprint) Color(0xFF7DD3FC) else if (isFab) Color.White else Color(0xFF334155),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        "CheckBox" -> {
            val checked = (node.attributes["android:checked"] ?: "true").equals("true", ignoreCase = true)
            val text = resolveDisplayText(node.attributes["android:text"], "CheckBox")
            val textColor = parseXmlColor(node.attributes["android:textColor"], defaultContentTextColor)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                Icon(
                    imageVector = if (checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = if (isBlueprint) Color(0xFF38BDF8) else if (checked) FlatBlue else Color(0xFF64748B),
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = text,
                    color = if (isBlueprint) Color(0xFF7DD3FC) else textColor,
                    fontSize = parseSpValue(node.attributes["android:textSize"], 14.sp)
                )
            }
        }

        "RadioButton" -> {
            val checked = (node.attributes["android:checked"] ?: "false").equals("true", ignoreCase = true)
            val text = resolveDisplayText(node.attributes["android:text"], "RadioButton")
            val textColor = parseXmlColor(node.attributes["android:textColor"], defaultContentTextColor)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                Icon(
                    imageVector = if (checked) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (isBlueprint) Color(0xFF38BDF8) else if (checked) FlatBlue else Color(0xFF64748B),
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = text,
                    color = if (isBlueprint) Color(0xFF7DD3FC) else textColor,
                    fontSize = parseSpValue(node.attributes["android:textSize"], 14.sp)
                )
            }
        }

        "Switch", "SwitchCompat", "MaterialSwitch" -> {
            val checked = (node.attributes["android:checked"] ?: "true").equals("true", ignoreCase = true)
            val text = resolveDisplayText(node.attributes["android:text"], "Switch")
            val textColor = parseXmlColor(node.attributes["android:textColor"], defaultContentTextColor)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                if (text.isNotEmpty()) {
                    Text(
                        text = text,
                        color = if (isBlueprint) Color(0xFF7DD3FC) else textColor,
                        fontSize = parseSpValue(node.attributes["android:textSize"], 14.sp)
                    )
                }
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (isBlueprint) Color(0xFF0284C7).copy(alpha = 0.45f)
                            else if (checked) FlatGreen.copy(alpha = 0.85f)
                            else Color(0xFF94A3B8)
                        )
                        .padding(horizontal = 3.dp),
                    contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                }
            }
        }

        "ImageView" -> {
            val srcLabel = (node.attributes["android:src"] ?: "@mipmap/ic_launcher").substringAfterLast('/')
            Box(
                modifier = Modifier
                    .size(
                        width = parseDpValue(node.layoutWidth, 88.dp).coerceIn(36.dp, 240.dp),
                        height = parseDpValue(node.layoutHeight, 88.dp).coerceIn(36.dp, 240.dp)
                    )
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isBlueprint) Color(0xFF0284C7).copy(alpha = 0.2f)
                        else Color(0xFFE2E8F0)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isBlueprint) Color(0xFF38BDF8) else Color(0xFFCBD5E1),
                        shape = RoundedCornerShape(8.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.Image,
                        contentDescription = null,
                        tint = if (isBlueprint) Color(0xFF38BDF8) else FlatBlue,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = srcLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            color = if (isBlueprint) Color(0xFF7DD3FC) else Color(0xFF475569)
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        "ProgressBar" -> {
            val styleAttr = node.attributes["style"] ?: ""
            val isHorizontal = styleAttr.contains("Horizontal", ignoreCase = true) ||
                node.attributes.containsKey("android:progress")
            if (isHorizontal) {
                val maxVal = (node.attributes["android:max"]?.toFloatOrNull() ?: 100f).coerceAtLeast(1f)
                val progressVal = (node.attributes["android:progress"]?.toFloatOrNull() ?: 60f).coerceIn(0f, maxVal)
                LinearProgressIndicator(
                    progress = { progressVal / maxVal },
                    color = if (isBlueprint) Color(0xFF38BDF8) else FlatBlue,
                    trackColor = if (isBlueprint) Color(0xFF1E3A5F) else Color(0xFFCBD5E1),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                )
            } else {
                CircularProgressIndicator(
                    progress = { 0.7f },
                    color = if (isBlueprint) Color(0xFF38BDF8) else FlatBlue,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(36.dp)
                )
            }
        }

        "SeekBar" -> {
            val maxVal = (node.attributes["android:max"]?.toFloatOrNull() ?: 100f).coerceAtLeast(1f)
            val progressVal = (node.attributes["android:progress"]?.toFloatOrNull() ?: 50f).coerceIn(0f, maxVal)
            val fraction = (progressVal / maxVal).coerceIn(0f, 1f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(20.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = if (isBlueprint) Color(0xFF38BDF8) else FlatBlue,
                        trackColor = if (isBlueprint) Color(0xFF1E3A5F) else Color(0xFFCBD5E1),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape)
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        if (fraction > 0.01f) {
                            Spacer(modifier = Modifier.weight(fraction))
                        }
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(if (isBlueprint) Color(0xFF38BDF8) else FlatBlue)
                        )
                        if (1f - fraction > 0.01f) {
                            Spacer(modifier = Modifier.weight(1f - fraction))
                        }
                    }
                }
            }
        }

        "RatingBar" -> {
            val numStars = (node.attributes["android:numStars"]?.toIntOrNull() ?: 5).coerceIn(1, 10)
            val rating = (node.attributes["android:rating"]?.toFloatOrNull() ?: 4f).coerceIn(0f, numStars.toFloat())
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                for (i in 1..numStars) {
                    val filled = i <= rating.toInt()
                    Icon(
                        imageVector = if (filled) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = null,
                        tint = if (isBlueprint) Color(0xFF38BDF8) else if (filled) FlatAmberWarning else Color(0xFF94A3B8),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        "Spinner" -> {
            Surface(
                color = if (isBlueprint) Color(0xFF153454) else Color.White,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, if (isBlueprint) Color(0xFF38BDF8) else Color(0xFFCBD5E1)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = node.attributes["android:prompt"] ?: "Select item...",
                        fontSize = 13.sp,
                        color = defaultContentTextColor
                    )
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        tint = defaultContentTextColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        "SearchView" -> {
            val hint = node.attributes["android:queryHint"] ?: "Search..."
            Surface(
                color = if (isBlueprint) Color(0xFF153454) else Color(0xFFF1F5F9),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, if (isBlueprint) Color(0xFF38BDF8) else Color(0xFFCBD5E1)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = Color(0xFF64748B),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = hint,
                        fontSize = 13.sp,
                        color = Color(0xFF64748B)
                    )
                }
            }
        }

        "RecyclerView", "ListView" -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isBlueprint) Color(0xFF0E2944) else Color.Transparent,
                        RoundedCornerShape(6.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isBlueprint) Color(0xFF38BDF8) else Color(0xFFCBD5E1),
                        shape = RoundedCornerShape(6.dp)
                    )
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "$shortTag (Live Sample Preview)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (isBlueprint) Color(0xFF38BDF8) else FlatPurple
                    )
                )
                for (idx in 1..3) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isBlueprint) Color(0xFF153454)
                                else if (isDarkPreviewDevice) Color(0xFF1E293B)
                                else Color(0xFFF8FAFC),
                                RoundedCornerShape(4.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(FlatBlue.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$idx",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = FlatBlue
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "List Item #$idx",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = defaultContentTextColor
                            )
                            Text(
                                text = "Secondary item description",
                                fontSize = 10.sp,
                                color = defaultContentTextColor.copy(alpha = 0.65f)
                            )
                        }
                    }
                }
            }
        }

        "GridView" -> {
            val cols = (node.attributes["android:numColumns"]?.toIntOrNull() ?: 3).coerceIn(1, 5)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(6.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "GridView ($cols columns)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = FlatPurple
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (c in 1..cols) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .background(FlatBlue.copy(alpha = 0.12f), RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Grid $c",
                                fontSize = 11.sp,
                                color = defaultContentTextColor
                            )
                        }
                    }
                }
            }
        }

        "TabLayout" -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .background(if (isBlueprint) Color(0xFF153454) else Color(0xFFF1F5F9)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("TAB 1", "TAB 2", "TAB 3").forEachIndexed { index, title ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = title,
                            fontSize = 11.sp,
                            fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Medium,
                            color = if (index == 0) FlatBlue else Color(0xFF64748B)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(if (index == 0) FlatBlue else Color.Transparent)
                        )
                    }
                }
            }
        }

        "BottomNavigationView" -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .background(if (isBlueprint) Color(0xFF153454) else Color(0xFFF8FAFC))
                    .border(0.5.dp, Color(0xFFCBD5E1)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val items = listOf(
                    "Home" to Icons.Outlined.Home,
                    "Alerts" to Icons.Outlined.Notifications,
                    "Profile" to Icons.Outlined.AccountCircle
                )
                items.forEachIndexed { idx, (label, icon) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (idx == 0) FlatBlue else Color(0xFF64748B),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = label,
                            fontSize = 10.sp,
                            color = if (idx == 0) FlatBlue else Color(0xFF64748B)
                        )
                    }
                }
            }
        }

        "WebView", "VideoView", "CalendarView", "NumberPicker", "ViewPager2",
        "FragmentContainerView", "include" -> {
            val icon = when (shortTag) {
                "WebView" -> Icons.Outlined.Language
                "VideoView" -> Icons.Filled.PlayArrow
                "CalendarView" -> Icons.Outlined.CalendarMonth
                "ViewPager2" -> Icons.Outlined.ViewCarousel
                else -> Icons.Outlined.Widgets
            }
            val subText = when (shortTag) {
                "include" -> node.attributes["layout"] ?: "@layout/included"
                "WebView" -> "https://example.com"
                "VideoView" -> "1080p Media Surface"
                "CalendarView" -> "Interactive Month Calendar"
                "NumberPicker" -> "Value: 1 .. 100"
                else -> shortTag
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .background(
                        if (isBlueprint) Color(0xFF153454) else Color(0xFFE2E8F0).copy(alpha = 0.65f),
                        RoundedCornerShape(8.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isBlueprint) Color(0xFF38BDF8) else Color(0xFF94A3B8),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isBlueprint) Color(0xFF38BDF8) else FlatPurple,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = shortTag,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = defaultContentTextColor
                    )
                    Text(
                        text = subText,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = defaultContentTextColor.copy(alpha = 0.7f)
                    )
                }
            }
        }

        "Space" -> {
            val w = parseDpValue(node.layoutWidth, 16.dp)
            val h = parseDpValue(node.layoutHeight, 16.dp)
            Box(
                modifier = Modifier
                    .widthIn(min = w.coerceAtLeast(8.dp))
                    .height(h.coerceAtLeast(8.dp))
            )
        }

        "View" -> {
            val h = parseDpValue(node.layoutHeight, 2.dp)
            val bg = parseXmlColor(node.attributes["android:background"], Color(0xFFCBD5E1))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(h.coerceAtLeast(1.dp))
                    .background(bg)
            )
        }

        else -> {
            if (node.children.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (child in node.children) {
                        RenderXmlNodeItem(
                            node = child,
                            selectedNodeId = selectedNodeId,
                            isBlueprint = isBlueprint,
                            showLayoutBounds = showLayoutBounds,
                            isDarkPreviewDevice = isDarkPreviewDevice,
                            onTapNode = onTapNode
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "<${node.shortTagName}>",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = defaultContentTextColor
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyContainerPlaceholder(node: XmlViewNode, isBlueprint: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .border(
                width = 1.dp,
                color = if (isBlueprint) Color(0xFF38BDF8).copy(alpha = 0.4f) else Color(0xFF94A3B8).copy(alpha = 0.45f),
                shape = RoundedCornerShape(6.dp)
            )
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${node.shortTagName} (Empty — Tap to add child views)",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                color = if (isBlueprint) Color(0xFF7DD3FC) else Color(0xFF64748B)
            )
        )
    }
}

private fun RowScope.buildLinearRowChildModifier(child: XmlViewNode): Modifier {
    var mod: Modifier = Modifier
    val weightVal = child.attributes["android:layout_weight"]?.toFloatOrNull() ?: 0f
    if (weightVal > 0f) {
        mod = mod.weight(weightVal.coerceAtLeast(0.1f))
    }
    val lg = child.attributes["android:layout_gravity"] ?: ""
    if (lg.isNotEmpty()) {
        mod = mod.align(parseVerticalAlignment(lg))
    }
    return mod
}

private fun ColumnScope.buildLinearColumnChildModifier(child: XmlViewNode): Modifier {
    var mod: Modifier = Modifier
    val lg = child.attributes["android:layout_gravity"] ?: ""
    if (lg.isNotEmpty()) {
        mod = mod.align(parseHorizontalAlignment(lg))
    }
    return mod
}

private fun resolveBoxAlignment(child: XmlViewNode): Alignment {
    val attrs = child.attributes
    if (attrs["android:layout_centerInParent"] == "true") return Alignment.Center
    val lg = attrs["android:layout_gravity"] ?: ""
    if (lg.contains("bottom") && lg.contains("end") || lg.contains("bottom") && lg.contains("right")) return Alignment.BottomEnd
    if (lg.contains("bottom") && lg.contains("center")) return Alignment.BottomCenter
    if (lg.contains("bottom")) return Alignment.BottomStart
    if (lg.contains("center")) return Alignment.Center
    if (lg.contains("end") || lg.contains("right")) return Alignment.TopEnd
    if (attrs["android:layout_alignParentBottom"] == "true" && attrs["android:layout_alignParentEnd"] == "true") return Alignment.BottomEnd
    if (attrs["android:layout_alignParentBottom"] == "true" && attrs["android:layout_centerHorizontal"] == "true") return Alignment.BottomCenter
    if (attrs["android:layout_alignParentBottom"] == "true") return Alignment.BottomStart
    if (attrs["android:layout_alignParentEnd"] == "true" || attrs["android:layout_alignParentRight"] == "true") return Alignment.TopEnd
    if (attrs["android:layout_centerHorizontal"] == "true") return Alignment.TopCenter
    if (attrs["android:layout_centerVertical"] == "true") return Alignment.CenterStart
    return Alignment.TopStart
}

private fun parseHorizontalAlignment(gravity: String): Alignment.Horizontal {
    return when {
        gravity.contains("center_horizontal") || gravity == "center" || gravity.contains("|center") || gravity.contains("center|") ->
            Alignment.CenterHorizontally
        gravity.contains("end") || gravity.contains("right") -> Alignment.End
        else -> Alignment.Start
    }
}

private fun parseVerticalAlignment(gravity: String): Alignment.Vertical {
    return when {
        gravity.contains("center_vertical") || gravity == "center" || gravity.contains("|center") || gravity.contains("center|") ->
            Alignment.CenterVertically
        gravity.contains("bottom") -> Alignment.Bottom
        else -> Alignment.Top
    }
}

private fun parseHorizontalArrangement(gravity: String): Arrangement.Horizontal {
    return when {
        gravity.contains("center_horizontal") || gravity == "center" -> Arrangement.Center
        gravity.contains("end") || gravity.contains("right") -> Arrangement.End
        else -> Arrangement.Start
    }
}

private fun parseVerticalArrangement(gravity: String): Arrangement.Vertical {
    return when {
        gravity.contains("center_vertical") || gravity == "center" -> Arrangement.Center
        gravity.contains("bottom") -> Arrangement.Bottom
        else -> Arrangement.Top
    }
}

private fun parseTextAlign(gravity: String): TextAlign {
    return when {
        gravity.contains("center") -> TextAlign.Center
        gravity.contains("end") || gravity.contains("right") -> TextAlign.End
        else -> TextAlign.Start
    }
}

private fun resolveDisplayText(raw: String?, fallback: String): String {
    if (raw.isNullOrEmpty()) return fallback
    if (raw.startsWith("@string/")) {
        val key = raw.removePrefix("@string/")
        return key.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
    return raw
}

private fun parseMarginPadding(attrs: Map<String, String>, isMargin: Boolean): PaddingValues {
    val prefix = if (isMargin) "android:layout_margin" else "android:padding"
    val all = parseDpValue(attrs[prefix], 0.dp)
    val horiz = parseDpValue(attrs["${prefix}Horizontal"], all)
    val vert = parseDpValue(attrs["${prefix}Vertical"], all)
    val start = parseDpValue(attrs["${prefix}Start"] ?: attrs["${prefix}Left"], horiz)
    val end = parseDpValue(attrs["${prefix}End"] ?: attrs["${prefix}Right"], horiz)
    val top = parseDpValue(attrs["${prefix}Top"], vert)
    val bottom = parseDpValue(attrs["${prefix}Bottom"], vert)
    return PaddingValues(
        start = start.coerceIn(0.dp, 64.dp),
        top = top.coerceIn(0.dp, 64.dp),
        end = end.coerceIn(0.dp, 64.dp),
        bottom = bottom.coerceIn(0.dp, 64.dp)
    )
}

fun parseDpValue(raw: String?, defaultDp: Dp): Dp {
    if (raw.isNullOrBlank()) return defaultDp
    val cleaned = raw.trim()
        .removeSuffix("dp")
        .removeSuffix("dip")
        .removeSuffix("px")
        .removeSuffix("sp")
        .trim()
    val num = cleaned.toFloatOrNull() ?: return defaultDp
    return num.coerceAtLeast(0f).dp
}

fun parseSpValue(raw: String?, defaultSp: TextUnit): TextUnit {
    if (raw.isNullOrBlank()) return defaultSp
    val cleaned = raw.trim()
        .removeSuffix("sp")
        .removeSuffix("dp")
        .removeSuffix("px")
        .trim()
    val num = cleaned.toFloatOrNull() ?: return defaultSp
    return num.coerceIn(8f, 48f).sp
}

fun parseXmlColor(raw: String?, defaultColor: Color): Color {
    if (raw.isNullOrBlank()) return defaultColor
    val trimmed = raw.trim()
    if (trimmed.startsWith("#")) {
        val hex = trimmed.removePrefix("#")
        return try {
            when (hex.length) {
                3 -> {
                    val r = hex[0].digitToInt(16) * 17
                    val g = hex[1].digitToInt(16) * 17
                    val b = hex[2].digitToInt(16) * 17
                    Color(r, g, b)
                }
                6 -> {
                    val rgb = hex.toLong(16)
                    Color(0xFF000000L or rgb)
                }
                8 -> {
                    val argb = hex.toLong(16)
                    Color(argb)
                }
                else -> defaultColor
            }
        } catch (_: Exception) {
            defaultColor
        }
    }
    return when (trimmed) {
        "@android:color/white", "@color/white" -> Color.White
        "@android:color/black", "@color/black" -> Color.Black
        "@android:color/transparent" -> Color.Transparent
        "@android:color/darker_gray" -> Color(0xFFAAAAAA)
        "@android:color/holo_blue_light", "@android:color/holo_blue_bright" -> FlatBlueBright
        "@android:color/holo_blue_dark", "@color/purple_500", "@color/purple_700" -> FlatBlue
        "@android:color/holo_green_light", "@android:color/holo_green_dark", "@color/teal_200", "@color/teal_700" -> FlatGreen
        "@android:color/holo_red_light", "@android:color/holo_red_dark" -> Color(0xFFEF4444)
        "@android:color/holo_orange_light", "@android:color/holo_orange_dark" -> FlatAmberWarning
        "@android:color/holo_purple" -> FlatPurpleBright
        else -> defaultColor
    }
}
