package com.example.ui.modules.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.core.lsp.LanguageChoice
import com.example.core.lsp.LanguageLocation
import com.example.core.lsp.LanguagePanel

@Composable
internal fun RenameSymbolDialog(onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename symbol") },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("New name") }) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onRename(name.trim()) }) { Text("Review") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun LanguageActionDialog(panel: LanguagePanel, onDismiss: () -> Unit,
    onLocation: (LanguageLocation) -> Unit, onApply: (LanguageChoice) -> Unit) {
    var selected by remember(panel) { mutableStateOf<LanguageChoice?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(selected?.title ?: panel.title) },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                val choice = selected
                if (choice == null) {
                    Text(panel.message)
                    panel.locations.forEach { location ->
                        TextButton(onClick = { onLocation(location) }, modifier = Modifier.fillMaxWidth()) {
                            Text("${location.path}:${location.line + 1}:${location.column + 1}", fontFamily = FontFamily.Monospace)
                        }
                    }
                    panel.choices.forEach { item ->
                        TextButton(onClick = { selected = item }, modifier = Modifier.fillMaxWidth()) { Text(item.title) }
                    }
                } else {
                    choice.changes.forEach { change ->
                        Text(change.path, fontFamily = FontFamily.Monospace)
                        val oldLines = change.before.lines()
                        val newLines = change.after.lines()
                        val prefix = oldLines.zip(newLines).takeWhile { it.first == it.second }.size
                        val suffix = oldLines.drop(prefix).asReversed().zip(newLines.drop(prefix).asReversed())
                            .takeWhile { it.first == it.second }.size
                        Text("Before:\n" + oldLines.drop(prefix).dropLast(suffix).joinToString("\n").take(3000), fontFamily = FontFamily.Monospace)
                        Text("After:\n" + newLines.drop(prefix).dropLast(suffix).joinToString("\n").take(3000), fontFamily = FontFamily.Monospace)
                    }
                }
            }
        },
        confirmButton = {
            val choice = selected
            TextButton(onClick = { if (choice != null) onApply(choice) else onDismiss() }) {
                Text(if (choice != null) "Apply" else "Close")
            }
        },
        dismissButton = { if (selected != null) TextButton(onClick = { selected = null }) { Text("Back") } }
    )
}
