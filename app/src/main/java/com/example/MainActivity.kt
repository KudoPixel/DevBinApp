package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.core.toolchain.ToolchainProcessBuilder
import com.example.ui.screen.DevBinWorkspaceScreen
import com.example.ui.theme. DevBinTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ToolchainProcessBuilder.initializeNativeLibraryDirectory(applicationInfo.nativeLibraryDir)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            DevBinTheme {
                DevBinWorkspaceScreen()
            }
        }
    }
}
