package com.example.ui.modules.logcat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Process
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DarkGrayBackground
import com.example.ui.theme.DarkGraySurface
import com.example.ui.theme.TextHighContrast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Recent Android log entries belonging to the DevBin application process. */
@Composable
fun AppLogcatScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    var lines by remember { mutableStateOf(emptyList<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    BackHandler(onBack = onNavigateBack)
    LaunchedEffect(refresh) {
        while (true) {
            val snapshot = withContext(Dispatchers.IO) { runCatching { readAppLogcat() } }
            snapshot.onSuccess { lines = it; error = null }
                .onFailure { error = it.message ?: "Unable to read Logcat" }
            delay(2500)
        }
    }
    Column(Modifier.fillMaxSize().background(DarkGrayBackground)) {
        Row(Modifier.fillMaxWidth().background(DarkGraySurface).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = TextHighContrast)
            }
            Text("Logcat", Modifier.weight(1f), color = TextHighContrast,
                style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { refresh++ }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = TextHighContrast)
            }
            IconButton(enabled = lines.isNotEmpty(), onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("DevBin Logcat", lines.joinToString("\n")))
            }, modifier = Modifier.testTag("copy_logcat_button")) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy logs", tint = TextHighContrast)
            }
        }
        error?.let { Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error) }
        if (lines.isEmpty() && error == null) {
            Text("No log entries", Modifier.padding(12.dp), color = TextHighContrast)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
            items(lines) { line ->
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                    color = TextHighContrast, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp))
            }
        }
    }
}

private fun readAppLogcat(): List<String> {
    val process = ProcessBuilder("/system/bin/logcat", "-d", "-v", "threadtime",
        "-t", "1500", "--pid=${Process.myPid()}").redirectErrorStream(true).start()
    return try {
        val lines = process.inputStream.bufferedReader().use { it.readLines() }
        check(process.waitFor() == 0) { lines.joinToString("\n").take(1000).ifBlank { "Logcat failed" } }
        lines
    } finally {
        process.destroy()
    }
}
