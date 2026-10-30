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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.completion.CompletionCandidate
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
    modifier: Modifier = Modifier
) {
    if (candidates.isEmpty()) return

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
