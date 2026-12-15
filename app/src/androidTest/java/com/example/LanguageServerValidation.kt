package com.example

import com.example.core.analyzer.CodeDiagnostic
import com.example.core.lsp.LanguageServer
import com.example.core.lsp.LanguageService
import com.example.core.tabbuffer.TabBufferItem
import com.example.core.toolchain.packages.ToolchainPackageManager
import org.junit.Assert.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Exercises the published server launchers and the production LSP transport in the app process. */
object LanguageServerValidation {
    @JvmStatic fun verify(files: File, project: File, report: java.util.function.Consumer<String>) {
        val workspace = File(project, "lsp-validation").apply { mkdirs() }
        val manager = ToolchainPackageManager.getInstance()
        val fixtures = listOf(
            Triple(LanguageServer.XML, "sample.xml", "<root><child></root>"),
            Triple(LanguageServer.PYTHON, "sample.py", "value = 'hello'\nvalue.upper()\n"),
            Triple(LanguageServer.TYPESCRIPT, "sample.ts", "const value: string = 'hello';\nvalue.toUpperCase();\n"),
            Triple(LanguageServer.SHELL, "sample.sh", "#!/system/bin/sh\necho hello\n"),
            Triple(LanguageServer.JAVA, "Sample.java", "public class Sample { String value = \"hello\"; }\n")
        )
        for ((server, name, content) in fixtures) {
            report.accept("Install and initialize ${server.packageName}")
            manager.installPackage(files, server.packageName) { report.accept(it) }
            assertTrue("Missing ${server.executable}", server.installed(files))
            File(workspace, name).writeText(content)
            val tab = TabBufferItem(name, name, name.substringAfterLast('.'), content, content.length, false)
            val diagnostic = CountDownLatch(1)
            val errors = mutableListOf<String>()
            LanguageService(files, { _, path, text, issues ->
                if (path == name && text == content && issues.any { it.severity == CodeDiagnostic.Severity.ERROR })
                    diagnostic.countDown()
            }, { message -> errors.add(message); report.accept(message) }).use { client ->
                val result = client.query(workspace, tab, listOf(tab), false)
                assertNotNull("${server.title} initialization failed: $errors", result)
                if (server == LanguageServer.XML) {
                    assertTrue("Expected an XML syntax diagnostic", diagnostic.await(25, TimeUnit.SECONDS))
                    report.accept("LemMinX published a syntax diagnostic")
                }
            }
            report.accept("${server.title}: initialized and closed successfully")
        }
        workspace.deleteRecursively()
        verifyAndroidCompletion(files, project, report)
    }

    private fun verifyAndroidCompletion(files: File, project: File, report: java.util.function.Consumer<String>) {
        val main = File(project, "app/src/main/java").walkTopDown().first { it.name == "MainActivity.java" }
        val path = main.relativeTo(project).invariantSeparatorsPath
        val original = main.readText()
        val marker = "greetingText.setText(getGreetingMessage());"
        check(original.contains(marker))
        LanguageService(files, { _, _, _, _ -> }, { report.accept(it) }).use { client ->
            for ((expression, expected) in listOf("greetingText.setT" to "setText", "getGree" to "getGreetingMessage")) {
                val source = original.replace(marker, expression)
                val offset = source.indexOf(expression) + expression.length
                val tab = TabBufferItem(path, main.name, "java", source, offset, true)
                val deadline = android.os.SystemClock.elapsedRealtime() + 120_000
                var found = false
                do {
                    val result = client.query(project, tab, listOf(tab), true)
                    found = result?.candidates?.any { it.label.startsWith(expected) } == true
                    if (!found) Thread.sleep(2000)
                } while (!found && android.os.SystemClock.elapsedRealtime() < deadline)
                assertTrue("JDT LS did not suggest $expected in the Android template", found)
                report.accept("JDT LS completion verified: $expected")
            }
        }
    }
}
