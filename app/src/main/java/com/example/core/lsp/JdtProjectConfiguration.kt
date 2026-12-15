package com.example.core.lsp

import com.example.core.toolchain.RuntimeTempManager
import com.example.core.toolchain.ToolchainProcessBuilder
import com.example.core.toolchain.gradle.GradleToolchainManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Properties

/** Supplies JDT LS with the same Android SDK and Gradle environment as the build engine. */
internal object JdtProjectConfiguration {
    private val compileSdkPattern = Regex("""\bcompileSdk(?:Version)?\s*(?:=\s*|\(\s*)?["']?(?:android-)?(\d+)\b""")

    fun androidJar(files: File, project: File): File? {
        val modules = listOf(project, File(project, "app")) +
            (project.listFiles()?.filter { it.isDirectory && File(it, "src/main/AndroidManifest.xml").isFile }.orEmpty())
        val scripts = modules.distinct().flatMap { listOf(File(it, "build.gradle"), File(it, "build.gradle.kts")) }
        val androidProject = modules.any { File(it, "src/main/AndroidManifest.xml").isFile } ||
            scripts.any { it.isFile && runCatching { it.readText().contains("com.android.") }.getOrDefault(false) }
        if (!androidProject) return null
        val sdk = runCatching {
            val properties = Properties()
            File(project, "local.properties").inputStream().use(properties::load)
            properties.getProperty("sdk.dir")?.let { File(it) }
        }.getOrNull()?.takeIf { it.isDirectory } ?: File(files, "tools/android-sdk")
        val versions = scripts.filter { it.isFile }.mapNotNull {
            runCatching { compileSdkPattern.find(it.readText())?.groupValues?.get(1) }.getOrNull()
        }.distinct()
        if (versions.size == 1) return File(sdk, "platforms/android-" + versions.single() + "/android.jar").takeIf { it.isFile }
        if (versions.size > 1) return null
        return File(sdk, "platforms").listFiles().orEmpty()
            .filter { it.name.removePrefix("android-").toIntOrNull() != null && File(it, "android.jar").isFile }
            .maxByOrNull { it.name.removePrefix("android-").toInt() }?.let { File(it, "android.jar") }
    }

    fun settings(files: File, project: File): JSONObject {
        val gradleManager = GradleToolchainManager.getInstance()
        val home = RuntimeTempManager.ensureProcessHome(files)
        val temp = RuntimeTempManager.ensureRuntimeTempDir(files)
        val gradleUserHome = gradleManager.getGradleUserHome(files)
        val javaHome = ToolchainProcessBuilder.resolveJavaHomeDir(files)
        val gradle = listOf(File(ToolchainProcessBuilder.luminaRoot(files), "lib/gradle"),
            gradleManager.getGradleHome(files)).firstOrNull { File(it, "bin/gradle").isFile }
        val arguments = JSONArray().put("--no-configuration-cache")
        val aapt2 = File(ToolchainProcessBuilder.resolveAapt2Dir(files), "aapt2")
        if (aapt2.isFile) arguments.put("-Pandroid.aapt2FromMavenOverride=" + aapt2.absolutePath)
        val gradleSettings = json(
            "enabled" to true,
            "java" to json("home" to javaHome.absolutePath),
            "user" to json("home" to gradleUserHome.absolutePath),
            "arguments" to arguments,
            "jvmArguments" to JSONArray(listOf("-Duser.home=" + home.absolutePath,
                "-Djava.io.tmpdir=" + temp.absolutePath, "-Dfile.encoding=UTF-8"))
        )
        if (gradle != null) {
            gradleManager.setupGradleUserHome(gradleUserHome)
            gradleSettings.put("home", gradle.absolutePath)
            gradleSettings.put("wrapper", json("enabled" to false))
        }
        val libraries = JSONArray().put("lib/**/*.jar").put("app/libs/**/*.jar")
        androidJar(files, project)?.let { libraries.put(it.absolutePath) }
        return json("java" to json(
            "import" to json("gradle" to gradleSettings),
            "configuration" to json("updateBuildConfiguration" to "automatic"),
            "project" to json("referencedLibraries" to libraries),
            "jdt" to json("ls" to json("androidSupport" to json("enabled" to true))),
            "completion" to json("enabled" to true),
            "signatureHelp" to json("enabled" to true)
        ))
    }
}
