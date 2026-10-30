package com.example.ui.modules.terminal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DarkGraySurfaceElevated
import com.example.ui.theme.FlatPurple
import com.example.ui.theme.TextHighContrast

/**
 * Floating rounded-square button shown in the corner of the terminal viewport
 * when the user has scrolled away from the latest/live line beyond a standard UI distance threshold.
 * Tapping jumps to the bottom and re-enables auto-scroll.
 */
@Composable
fun TerminalScrollToBottomButton(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(180)) + scaleIn(initialScale = 0.82f, animationSpec = tween(180)),
        exit = fadeOut(animationSpec = tween(150)) + scaleOut(targetScale = 0.82f, animationSpec = tween(150)),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("terminal_scroll_to_bottom_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .shadow(elevation = 6.dp, shape = shape)
                    .clip(shape)
                    .background(DarkGraySurfaceElevated.copy(alpha = 0.95f))
                    .border(width = 1.dp, color = FlatPurple.copy(alpha = 0.85f), shape = shape)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.ArrowDownward,
                    contentDescription = "Scroll to bottom of terminal",
                    tint = TextHighContrast,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
