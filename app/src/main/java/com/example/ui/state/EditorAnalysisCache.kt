package com.example.ui.state

import com.example.core.analyzer.AnalysisSnapshot
import com.example.core.analyzer.JavaCodeAnalyzer
import java.io.File

/** One bounded, coherent document revision cache, independent of cursor changes. */
internal class EditorAnalysisCache {
    private data class Entry(val project: File?, val tab: String, val content: String, val snapshot: AnalysisSnapshot)
    private var entry: Entry? = null

    @Synchronized
    fun analyze(project: File?, tab: String, content: String, analyzer: JavaCodeAnalyzer,
        updateIndex: () -> Unit): AnalysisSnapshot {
        entry?.let { if (it.project == project && it.tab == tab && it.content == content) return it.snapshot }
        updateIndex()
        return analyzer.analyze(content).also { entry = Entry(project, tab, content, it) }
    }

    companion object {
        fun continuedPrefix(previous: DevBinWorkspaceUiState, tab: String, text: String, cursor: Int,
            enabled: Boolean): String? {
            if (!enabled || previous.activeTabId != tab || previous.completionCandidates.isEmpty()) return null
            val old = previous.activeCodeContent
            val prefix = previous.completionPrefix
            val offset = previous.activeCursorIndex
            if (prefix.isEmpty() || offset < prefix.length || offset > old.length ||
                cursor != offset + 1 || text.length != old.length + 1 || cursor > text.length ||
                !old.regionMatches(offset - prefix.length, prefix, 0, prefix.length)) return null
            val ch = text[offset]
            if (!Character.isJavaIdentifierPart(ch) ||
                !text.regionMatches(0, old, 0, offset) ||
                !text.regionMatches(cursor, old, offset, old.length - offset)) return null
            return prefix + ch
        }
    }
}
