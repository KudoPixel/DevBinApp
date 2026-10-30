package com.example.ui.modules.terminal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Terminal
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DarkGrayBorder
import com.example.ui.theme.DarkGrayDeepCanvas
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.FlatGreen
import com.example.ui.theme.TextHighContrast
import com.termux.terminal.TerminalSession

/**
 * Dedicated full-screen Terminal page running the interactive Zsh shell with the control keys bar.
 */
@Composable
fun DedicatedTerminalScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    var ctrlActive by remember { mutableStateOf(false) }
    var altActive by remember { mutableStateOf(false) }
    var activeZshSession by remember { mutableStateOf<TerminalSession?>(null) }

    val handleControlKey: (String) -> Unit = { key ->
        sendKeyToZshSession(activeZshSession, key, ctrlActive, altActive)
        ctrlActive = false
        altActive = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkGrayDeepCanvas)
            .imePadding()
            .navigationBarsPadding()
            .testTag("dedicated_terminal_screen")
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkGraySurface)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("terminal_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = TextHighContrast,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Outlined.Terminal,
                    contentDescription = null,
                    tint = FlatGreen,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Terminal",
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = TextHighContrast,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

        // Zsh Shell View
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            ZshTerminalPageView(
                ctrlActive = ctrlActive,
                altActive = altActive,
                onResetModifiers = {
                    ctrlActive = false
                    altActive = false
                },
                onSessionReady = { session ->
                    activeZshSession = session
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        HorizontalDivider(thickness = 1.dp, color = DarkGrayBorder)

        // Dedicated Terminal Control Keys Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkGraySurface)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            ControlKeysBar(
                ctrlActive = ctrlActive,
                altActive = altActive,
                onToggleCtrl = { ctrlActive = !ctrlActive },
                onToggleAlt = { altActive = !altActive },
                onKeyClick = handleControlKey
            )
        }
    }
}
