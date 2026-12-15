package com.example.core.completion

enum class CompletionEngineMode(val title: String, val description: String) {
    LSP("Language Server (LSP)", "Use the installed language server for suggestions and signature help"),
    INTERNAL("Internal engine", "Use DevBin's local Java and Android resource completion");

    companion object {
        fun fromPreference(value: String?): CompletionEngineMode =
            entries.firstOrNull { it.name == value } ?: LSP
    }
}
