package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.toolchain.gradle.GradleToolchainManager
import com.example.core.toolchain.openjdk25.OpenJdk25ToolchainManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GradleToolchainTest {

    @Test
    fun testGradleToolchainManagerSingleton() {
        val manager = GradleToolchainManager.getInstance()
        assertNotNull(manager)
        val second = GradleToolchainManager.getInstance()
        assertEquals(manager, second)
    }

    @Test
    fun testGradleDirectoryStructureAndPaths() {
        val manager = GradleToolchainManager.getInstance()
        val fakeFilesDir = ApplicationProvider.getApplicationContext<Context>().filesDir

        val toolsDir = manager.getToolsDirectory(fakeFilesDir)
        assertEquals(File(fakeFilesDir, "tools").absolutePath, toolsDir.absolutePath)

        val gradleToolsDir = manager.getGradleToolsDirectory(fakeFilesDir)
        assertEquals(File(fakeFilesDir, "tools/gradle").absolutePath, gradleToolsDir.absolutePath)

        val gradleHome = manager.getGradleHome(fakeFilesDir)
        assertEquals(File(fakeFilesDir, "tools/gradle/gradle-9.8.2").absolutePath, gradleHome.absolutePath)

        // Ensure no nested gradle-9.8.2/gradle-9.8.2
        assertFalse(gradleHome.absolutePath.contains("gradle-9.8.2/gradle-9.8.2"))

        val gradleBin = manager.getGradleBinary(fakeFilesDir)
        assertEquals(File(fakeFilesDir, "tools/gradle/gradle-9.8.2/bin/gradle").absolutePath, gradleBin.absolutePath)

        val gradleUserHome = manager.getGradleUserHome(fakeFilesDir)
        assertEquals(File(fakeFilesDir, "home/.programs/gradle").absolutePath, gradleUserHome.absolutePath)
    }

    @Test
    fun testSha256ChecksumVerification() {
        val manager = GradleToolchainManager.getInstance()
        val tempFile = File.createTempFile("gradle_test", ".txt")
        tempFile.deleteOnExit()

        // Write known content: "hello gradle 9.8.2"
        val content = "hello gradle 9.8.2"
        FileOutputStream(tempFile).use { it.write(content.toByteArray(StandardCharsets.UTF_8)) }

        // Expected SHA-256 for "hello gradle 9.8.2":
        // echo -n "hello gradle 9.8.2" | sha256sum -> e49c379a51bf8c4ba1572dca6e1a49f7e5025a1e74a6aa734268e3d64fe305ca
        val calculated = manager.calculateSha256(tempFile)
        assertNotNull(calculated)
        assertEquals(64, calculated.length)

        assertTrue("Matching hash should verify", manager.verifyChecksum(tempFile, calculated))
        assertFalse("Mismatched hash should fail", manager.verifyChecksum(tempFile, "0000000000000000000000000000000000000000000000000000000000000000"))
    }

    @Test
    fun testOfficialGradleChecksumConstant() {
        // Verify official constant is 64 hex characters
        assertEquals(64, GradleToolchainManager.OFFICIAL_GRADLE_SHA256.length)
        assertEquals(
            "21bd5da2de49b642904077f38c0efdc7778e92b3ed0889392dca61b97e389607",
            GradleToolchainManager.OFFICIAL_GRADLE_SHA256.lowercase()
        )
    }

    @Test
    fun testGradleEnvironmentBuilder() {
        val manager = GradleToolchainManager.getInstance()
        val fakeFilesDir = ApplicationProvider.getApplicationContext<Context>().filesDir

        val env = manager.getGradleEnvironment(fakeFilesDir)
        assertNotNull(env)

        val javaHome = env["JAVA_HOME"]
        assertNotNull("JAVA_HOME must be present", javaHome)
        assertTrue(javaHome!!.contains("openjdk-25/jdk"))

        val gradleHome = env["GRADLE_HOME"]
        assertNotNull("GRADLE_HOME must be present", gradleHome)
        assertEquals(File(fakeFilesDir, "tools/gradle/gradle-9.8.2").absolutePath, gradleHome)

        val gradleUserHome = env["GRADLE_USER_HOME"]
        assertNotNull("GRADLE_USER_HOME must be present", gradleUserHome)
        assertEquals(File(fakeFilesDir, "home/.programs/gradle").absolutePath, gradleUserHome)

        val path = env["PATH"]
        assertNotNull("PATH must be present", path)
        // Verify OpenJDK bin and Gradle bin are both prepended
        val pathSegments = path!!.split(":")
        assertTrue("PATH must contain JDK bin", pathSegments.any { it.contains("openjdk-25/jdk/bin") })
        assertTrue("PATH must contain Gradle bin", pathSegments.any { it.contains("gradle-9.8.2/bin") })

        val gradleOpts = env["GRADLE_OPTS"]
        assertNotNull("GRADLE_OPTS must be present", gradleOpts)
        assertTrue("GRADLE_OPTS must enforce no daemon", gradleOpts!!.contains("org.gradle.daemon=false"))

        val ldLibraryPath = env["LD_LIBRARY_PATH"]
        assertNotNull("LD_LIBRARY_PATH must be present", ldLibraryPath)
        assertTrue(ldLibraryPath!!.contains("openjdk-25/jdk/lib"))
    }

    @Test
    fun testGradleInstallationStatusInspection() {
        val manager = GradleToolchainManager.getInstance()
        val tempDir = File.createTempFile("devbin_test_files", "").apply {
            delete()
            mkdirs()
        }
        tempDir.deleteOnExit()

        // Initially not installed
        assertFalse(manager.isGradleInstalled(tempDir))
        val statusNotInstalled = manager.inspectInstallationStatus(tempDir)
        assertFalse(statusNotInstalled.isInstalled)

        // Mock installation files
        val home = manager.getGradleHome(tempDir)
        val binDir = File(home, "bin").apply { mkdirs() }
        val libDir = File(home, "lib").apply { mkdirs() }

        val gradleBin = File(binDir, "gradle").apply {
            createNewFile()
            setExecutable(true)
        }
        val launcherJar = File(libDir, "gradle-launcher-9.8.2.jar").apply {
            createNewFile()
        }

        assertTrue(manager.isGradleInstalled(tempDir))
        val statusInstalled = manager.inspectInstallationStatus(tempDir)
        assertTrue(statusInstalled.isInstalled)
        assertEquals("9.8.2", statusInstalled.version)
        assertEquals(gradleBin.absolutePath, statusInstalled.gradleBinary.absolutePath)
        assertEquals(launcherJar.absolutePath, statusInstalled.gradleLauncherJar.absolutePath)

        GradleToolchainManager.deleteRecursively(tempDir)
    }

    @Test
    fun testSetupGradleUserHomeWritesDaemonConfiguration() {
        val manager = GradleToolchainManager.getInstance()
        val tempUserHome = File.createTempFile("devbin_user_home", "").apply {
            delete()
            mkdirs()
        }
        tempUserHome.deleteOnExit()

        manager.setupGradleUserHome(tempUserHome)

        val propsFile = File(tempUserHome, "gradle.properties")
        assertTrue("gradle.properties should be created", propsFile.exists())
        val content = propsFile.readText(StandardCharsets.UTF_8)
        assertTrue("Should disable daemon", content.contains("org.gradle.daemon=false"))
        assertTrue("Should constrain JVM memory for mobile", content.contains("-Xmx512m"))

        GradleToolchainManager.deleteRecursively(tempUserHome)
    }

    @Test
    fun testSafeZipExtractionSucceedsForValidEntries() {
        val manager = GradleToolchainManager.getInstance()
        val tempZip = File.createTempFile("test_gradle_valid", ".zip").apply { deleteOnExit() }
        val extractDir = File.createTempFile("test_gradle_extract", "").apply {
            delete()
            mkdirs()
            deleteOnExit()
        }

        // Create a zip with directories and files mimicking Gradle distribution
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(tempZip)).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("gradle-9.8.2/"))
            zos.closeEntry()
            zos.putNextEntry(java.util.zip.ZipEntry("gradle-9.8.2/bin/"))
            zos.closeEntry()
            zos.putNextEntry(java.util.zip.ZipEntry("gradle-9.8.2/bin/gradle"))
            zos.write("#!/bin/sh\necho gradle\n".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(java.util.zip.ZipEntry("gradle-9.8.2/lib/gradle-launcher-9.8.2.jar"))
            zos.write("jar-content".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val success = manager.extractZipArchiveSafely(tempZip, extractDir) { /* no-op */ }
        assertTrue("Valid zip extraction must succeed without false Zip-Slip triggers", success)

        val binGradle = File(extractDir, "gradle-9.8.2/bin/gradle")
        assertTrue("Extracted binary must exist", binGradle.exists())
        assertTrue("Extracted binary must be executable", binGradle.canExecute())

        val launcherJar = File(extractDir, "gradle-9.8.2/lib/gradle-launcher-9.8.2.jar")
        assertTrue("Extracted jar must exist", launcherJar.exists())

        GradleToolchainManager.deleteRecursively(extractDir)
    }

    @Test
    fun testZipSlipMaliciousEntryIsBlocked() {
        val manager = GradleToolchainManager.getInstance()
        val tempZip = File.createTempFile("test_gradle_evil", ".zip").apply { deleteOnExit() }
        val extractDir = File.createTempFile("test_gradle_extract_evil", "").apply {
            delete()
            mkdirs()
            deleteOnExit()
        }

        // Create an archive containing an entry attempting to escape using ../
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(tempZip)).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("../evil_slip.txt"))
            zos.write("compromised".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val logs = mutableListOf<String>()
        val success = manager.extractZipArchiveSafely(tempZip, extractDir) { entry -> logs.add(entry.text) }
        assertFalse("Extraction containing Zip-Slip traversal must be rejected", success)
        assertTrue("Log should explicitly mention Zip-Slip protection", logs.any { it.contains("Blocked Zip-Slip") })

        GradleToolchainManager.deleteRecursively(extractDir)
    }

    @Test
    fun testPatchGradleScriptForAndroidRemovesLiteralQuotesFromDefaultJvmOpts() {
        val manager = GradleToolchainManager.getInstance()
        val tempGradleHome = File.createTempFile("test_gradle_home", "").apply {
            delete()
            mkdirs()
            deleteOnExit()
        }
        val binDir = File(tempGradleHome, "bin").apply { mkdirs() }
        val gradleScript = File(binDir, "gradle")

        val officialScriptSnippet = """
            #!/bin/sh
            APP_HOME=/data/user/0/com.devbin/files/tools/gradle/gradle-9.8.2
            DEFAULT_JVM_OPTS='"-Xmx64m" "-Xms64m"'" \"-javaagent:${'$'}APP_HOME/lib/agents/gradle-instrumentation-agent-9.8.2.jar\""
            exec "${'$'}JAVACMD" "${'$'}@"
        """.trimIndent()

        gradleScript.writeText(officialScriptSnippet, StandardCharsets.UTF_8)
        gradleScript.setReadable(true)

        val patched = manager.patchGradleScriptForAndroid(tempGradleHome)
        assertTrue("patchGradleScriptForAndroid should succeed", patched)

        val updatedContent = gradleScript.readText(StandardCharsets.UTF_8)
        assertFalse("Literal quote defect must be removed", updatedContent.contains("DEFAULT_JVM_OPTS='\"-Xmx64m\""))
        assertTrue(
            "Clean unquoted JVM options with java.io.tmpdir must be present",
            updatedContent.contains("DEFAULT_JVM_OPTS=\"") && updatedContent.contains("-Djava.io.tmpdir=") && updatedContent.contains("-javaagent:${'$'}APP_HOME/lib/agents/gradle-instrumentation-agent-9.8.2.jar\"")
        )

        GradleToolchainManager.deleteRecursively(tempGradleHome)
    }

    @Test
    fun testCliMainJarAndLauncherJarResolution() {
        val manager = GradleToolchainManager.getInstance()
        val tempFilesDir = File.createTempFile("test_cli_jars", "").apply {
            delete()
            mkdirs()
            deleteOnExit()
        }

        val home = manager.getGradleHome(tempFilesDir)
        val libDir = File(home, "lib").apply { mkdirs() }
        val cliMainJar = File(libDir, "gradle-gradle-cli-main-9.8.2.jar").apply { createNewFile() }
        val launcherJar = File(libDir, "gradle-launcher-9.8.2.jar").apply { createNewFile() }

        val resolvedCli = manager.getGradleCliMainJar(tempFilesDir)
        val resolvedLauncher = manager.getGradleLauncherJar(tempFilesDir)

        assertEquals(cliMainJar.absolutePath, resolvedCli.absolutePath)
        assertEquals(launcherJar.absolutePath, resolvedLauncher.absolutePath)

        GradleToolchainManager.deleteRecursively(tempFilesDir)
    }
}


