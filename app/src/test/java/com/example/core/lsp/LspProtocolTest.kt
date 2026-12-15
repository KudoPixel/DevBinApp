package com.example.core.lsp

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LspProtocolTest {
    @Test fun framingUsesUtf8ByteLengthAndReadsConsecutiveMessages() {
        val out = ByteArrayOutputStream()
        val first = json("text" to "سلام 😀")
        LspFraming.write(out, first)
        LspFraming.write(out, json("id" to 2))
        val input = ByteArrayInputStream(out.toByteArray())
        assertEquals(first.getString("text"), LspFraming.read(input).getString("text"))
        assertEquals(2, LspFraming.read(input).getInt("id"))
    }

    @Test fun positionsUseUtf16AndHandleCrLf() {
        val source = "😀x\r\nسلام"
        assertEquals(3, LspEdits.position(source, 3).getInt("character"))
        assertEquals(1, LspEdits.position(source, 5).getInt("line"))
        assertEquals(7, LspEdits.offset(source, json("line" to 1, "character" to 2)))
    }

    @Test fun completionAppliesAdditionalImportAndRejectsStaleRevision() {
        val source = "class A { But }"
        val item = json("label" to "Button", "insertText" to "Button",
            "textEdit" to json("range" to json("start" to LspEdits.position(source, 10),
                "end" to LspEdits.position(source, 13)), "newText" to "Button"),
            "additionalTextEdits" to JSONArray().put(json("range" to json("start" to LspEdits.position(source, 0),
                "end" to LspEdits.position(source, 0)), "newText" to "import android.widget.Button;\n")))
        val candidate = LspEdits.completion(source, 13, JSONArray().put(item)).single() as LspCompletionCandidate
        val changed = candidate.applyTo(source, 13)!!
        assertEquals("import android.widget.Button;\nclass A { Button }", changed.text)
        assertNull(candidate.applyTo(source + " ", 13))
        assertNull(candidate.applyTo(source, 12))
    }

    @Test fun snippetCompletionPreservesArgumentCaret() {
        val source = "greetingText.setT"
        val snippet = "setText(" + '$' + "{1:text})" + '$' + "0"
        val item = json("label" to "setText(CharSequence)", "kind" to 2,
            "insertTextFormat" to 2, "insertText" to snippet)
        val candidate = LspEdits.completion(source, source.length, JSONArray().put(item))
            .single() as LspCompletionCandidate
        val edited = candidate.applyTo(source, source.length)!!
        assertEquals("greetingText.setText(text)", edited.text)
        assertEquals("greetingText.setText(".length, edited.cursor)
    }

    @Test fun workspaceEditsAreAppliedInOriginalCoordinates() {
        assertEquals("AbC", LspEdits.applyAll("abc", listOf(LspEdit(0, 1, "A"), LspEdit(2, 3, "C"))))
        assertThrows(IllegalArgumentException::class.java) {
            LspEdits.applyAll("abc", listOf(LspEdit(0, 2, "A"), LspEdit(1, 3, "B")))
        }
    }

    @Test fun defaultSuggestionEngineIsLsp() {
        assertEquals(com.example.core.completion.CompletionEngineMode.LSP, com.example.core.completion.CompletionEngineMode.fromPreference(null))
    }

    @Test fun internalCompletionIgnoresStringAndCommentContents() {
        val engine = com.example.core.completion.JavaCompletionEngine()
        for (source in listOf("setText(\"Hi", "// Hi", "/* Hi", "'x")) {
            assertTrue(engine.suggest(source, source.length, emptyList(), true).isEmpty())
        }
        assertTrue(com.example.core.completion.JavaCompletionEngine.isCodePosition("setText(\"Hi\");", 14))
    }

    @Test fun allSupportedExtensionsMapToLuminaServers() {
        assertEquals(LanguageServer.JAVA, LanguageServer.forExtension("java"))
        assertEquals(LanguageServer.XML, LanguageServer.forExtension("xml"))
        assertEquals(LanguageServer.PYTHON, LanguageServer.forExtension("py"))
        assertEquals(LanguageServer.TYPESCRIPT, LanguageServer.forExtension("tsx"))
        assertEquals(LanguageServer.SHELL, LanguageServer.forExtension("sh"))
        assertNull(LanguageServer.forExtension("txt"))
    }
}
