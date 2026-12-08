package com.example.ui.modules.completion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.completion.CompletionCandidate
import com.example.core.completion.JavaSignatureHelpEngine
import com.example.core.completion.SuggestionKind
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatBlue
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.TextHighContrast
import com.example.ui.theme.TextMediumContrast

val DEFAULT_MAX_COMPLETION_POPUP_HEIGHT = 148.dp

/**
 * Isolated Code-Completion Suggestions Panel module.
 * Responsibility: Render ranked {@link CompletionCandidate} items in a compact height-constrained
 * floating panel and emit candidate selection events.
 */
@Composable
fun CompletionPopupOverlay(
    prefixLabel: String,
    candidates: List<CompletionCandidate>,
    onSelectCandidate: (CompletionCandidate) -> Unit,
    onDismiss: () -> Unit,
    maxPopupHeight: Dp = DEFAULT_MAX_COMPLETION_POPUP_HEIGHT,
    modifier: Modifier = Modifier,
    signatureHelp: JavaSignatureHelpEngine.Help? = null
) {
    if (candidates.isEmpty() && signatureHelp == null) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .heightIn(max = maxPopupHeight)
            .clip(RoundedCornerShape(7.dp))
            .background(DarkGraySurfaceElevated)
            .border(1.dp, FlatBlue.copy(alpha = 0.55f), RoundedCornerShape(7.dp))
            .testTag("completion_suggestions_panel")
    ) {
        if (signatureHelp != null) {
            SignatureHelpRow(signatureHelp, onDismiss)
            if (candidates.isNotEmpty()) HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)
        }

        if (candidates.isNotEmpty()) {
            // Compact Header strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkGraySurface)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(FlatBlue)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (prefixLabel.isNotEmpty()) {
                            "Suggestions • \"$prefixLabel\""
                        } else {
                            "Code Suggestions"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextMediumContrast,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            lineHeight = 12.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onDismiss)
                        .testTag("dismiss_completion_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss suggestions",
                        tint = TextMediumContrast,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                itemsIndexed(candidates) { index, candidate ->
                    CompletionCandidateRow(
                        candidate = candidate,
                        onClick = { onSelectCandidate(candidate) }
                    )
                    if (index < candidates.lastIndex) {
                        HorizontalDivider(thickness = 0.5.dp, color = DarkGrayBorder.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SignatureHelpRow(help: JavaSignatureHelpEngine.Help, onDismiss: () -> Unit) {
    val overloads = help.signatures
    if (overloads.isEmpty()) return
    val signatureKeys = overloads.map { it.methodLabel + it.parameters.joinToString() }
    var selected by remember(help.call.openOffset, help.call.name, signatureKeys, help.call.activeParameter) {
        mutableIntStateOf(help.preferredIndex)
    }
    val signature = overloads[selected.coerceIn(0, overloads.lastIndex)]
    val highlighted = signature.highlightedParameter(help.call.activeParameter)
    val activeStart = if (highlighted >= 0) signature.methodLabel.length + 1 +
        signature.parameters.take(highlighted).sumOf { it.length + 2 } else -1
    val scroll = rememberScrollState()
    var viewportWidth by remember { mutableIntStateOf(0) }
    var activeLeft by remember(activeStart, selected) { mutableIntStateOf(-1) }
    var activeRight by remember(activeStart, selected) { mutableIntStateOf(-1) }
    LaunchedEffect(activeStart, activeLeft, activeRight, viewportWidth) {
        if (activeLeft >= 0 && viewportWidth > 0) {
            if (activeLeft < scroll.value || activeRight > scroll.value + viewportWidth) {
                scroll.scrollTo(activeLeft.coerceIn(0, scroll.maxValue))
            }
        }
    }
    val annotated = buildAnnotatedString {
        append(signature.methodLabel)
        append("(")
        signature.parameters.forEachIndexed { index, parameter ->
            if (index > 0) append(", ")
            if (index == highlighted) {
                withStyle(SpanStyle(color = FlatBlue, background = FlatBlue.copy(alpha = 0.19f),
                    fontWeight = FontWeight.Bold)) { append(parameter) }
            } else {
                append(parameter)
            }
        }
        append(")")
        if (signature.returnType.isNotEmpty()) append(" : " + signature.returnType)
    }
    Row(
        modifier = Modifier.fillMaxWidth().background(DarkGraySurface)
            .padding(horizontal = 8.dp, vertical = 5.dp).testTag("signature_help_panel"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (overloads.size > 1) {
            Text(
                text = "‹",
                modifier = Modifier.clickable { selected = (selected - 1 + overloads.size) % overloads.size }
                    .padding(horizontal = 5.dp, vertical = 3.dp).testTag("signature_previous"),
                color = FlatBlue, fontSize = 15.sp
            )
            Text("${selected + 1}/${overloads.size}", color = TextMediumContrast, fontSize = 10.sp)
            Text(
                text = "›",
                modifier = Modifier.clickable { selected = (selected + 1) % overloads.size }
                    .padding(horizontal = 5.dp, vertical = 3.dp).testTag("signature_next"),
                color = FlatBlue, fontSize = 15.sp
            )
            Spacer(Modifier.width(5.dp))
        }
        Box(Modifier.weight(1f).onSizeChanged { viewportWidth = it.width }.horizontalScroll(scroll)) {
            Text(annotated, color = TextHighContrast, fontSize = 12.sp, maxLines = 1,
                softWrap = false, onTextLayout = { layout ->
                    if (activeStart in 0 until annotated.length && highlighted >= 0) {
                        activeLeft = layout.getBoundingBox(activeStart).left.toInt()
                        val last = (activeStart + signature.parameters[highlighted].length - 1)
                            .coerceIn(activeStart, annotated.length - 1)
                        activeRight = layout.getBoundingBox(last).right.toInt()
                    }
                }, modifier = Modifier.testTag("signature_help_text"))
        }
        Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Dismiss parameter help",
            tint = TextMediumContrast,
            modifier = Modifier.size(20.dp).clickable(onClick = onDismiss).padding(3.dp)
        )
    }
}

@Composable
private fun CompletionCandidateRow(
    candidate: CompletionCandidate,
    onClick: () -> Unit
) {
    val (badgeChar, badgeColor) = when (candidate.kind) {
        SuggestionKind.KEYWORD -> "K" to FlatPurple
        SuggestionKind.CLASS_TYPE -> "C" to FlatBlue
        SuggestionKind.METHOD -> "M" to FlatBlue
        SuggestionKind.FIELD -> "F" to FlatGreen
        SuggestionKind.SNIPPET -> "S" to FlatGreen
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("completion_item_${candidate.label}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(badgeColor.copy(alpha = 0.18f))
                    .border(1.dp, badgeColor.copy(alpha = 0.5f), RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeChar,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = badgeColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        lineHeight = 11.sp
                    )
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = candidate.label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = TextHighContrast,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        lineHeight = 13.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = candidate.detailSignature,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextMediumContrast,
                        fontSize = 9.5.sp,
                        lineHeight = 11.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(DarkGraySurface)
                .padding(horizontal = 5.dp, vertical = 1.dp)
        ) {
            Text(
                text = candidate.typeBadge,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = badgeColor,
                    fontSize = 9.5.sp,
                    lineHeight = 11.sp
                )
            )
        }
    }
}

