package com.example.core.lsp

import com.example.core.toolchain.ToolchainProcessBuilder
import com.example.core.toolchain.packages.ToolchainPackageManager
import java.io.File
import java.security.MessageDigest

/** Available local language servers and their Lumina launch contracts. */
enum class LanguageServer(val packageName: String, val title: String, val description: String, val executable: String) {
    JAVA("jdtls", "Eclipse JDT LS", "Java language server", "jdtls"),
    XML("lemminx", "Eclipse LemMinX", "XML language server", "lemminx"),
    PYTHON("pyright", "Pyright", "Python language server", "pyright-langserver"),
    TYPESCRIPT("typescript-language-server", "TypeScript Language Server", "JavaScript and TypeScript language server", "typescript-language-server"),
    SHELL("bash-language-server", "Bash Language Server", "Shell script language server", "bash-language-server");

    fun installed(files: File): Boolean =
        ToolchainPackageManager.getInstance().isInstalled(files, packageName) &&
            File(ToolchainProcessBuilder.luminaRoot(files), "bin/$executable").isFile

    fun command(files: File, project: File): List<String> {
        val bin = File(ToolchainProcessBuilder.luminaRoot(files), "bin/$executable").absolutePath
        val args = when (this) {
            JAVA -> {
                val key = MessageDigest.getInstance("SHA-256").digest(project.canonicalPath.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it.toInt() and 255) }
                val data = File(files, "home/.cache/devbin/lsp/jdtls/v2/$key").apply { mkdirs() }
                listOf("-data", data.absolutePath, "--jvm-arg=-Xmx768m", "--jvm-arg=-Djava.lsp.joinOnCompletion=true")
            }
            PYTHON, TYPESCRIPT -> listOf("--stdio")
            SHELL -> listOf("start")
            XML -> emptyList()
        }
        return listOf("/system/bin/sh", bin) + args
    }

    companion object {
        fun languageId(extension: String): String? = when (extension.lowercase(java.util.Locale.ROOT)) {
            "java" -> "java"
            "xml", "xsd", "xsl", "xslt" -> "xml"
            "py", "pyi" -> "python"
            "js", "mjs", "cjs" -> "javascript"
            "jsx" -> "javascriptreact"
            "ts", "mts", "cts" -> "typescript"
            "tsx" -> "typescriptreact"
            "sh", "bash" -> "shellscript"
            else -> null
        }

        fun forExtension(extension: String): LanguageServer? = when (languageId(extension)) {
            "java" -> JAVA
            "xml" -> XML
            "python" -> PYTHON
            "javascript", "javascriptreact", "typescript", "typescriptreact" -> TYPESCRIPT
            "shellscript" -> SHELL
            else -> null
        }
    }
}
