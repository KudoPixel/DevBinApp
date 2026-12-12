package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.buildchain.engine.BuildEngineManager
import com.example.core.buildchain.engine.EngineKind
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenJdk25ToolchainTest {

    @Test
    fun testBuildEngineManagerRegistersOpenJdk25() {
        val manager = BuildEngineManager.getInstance()
        assertNotNull(manager)

        manager.activeEngineKind = EngineKind.OPENJDK_25_NATIVE
        assertEquals(EngineKind.OPENJDK_25_NATIVE, manager.activeEngineKind)
        assertTrue(manager.activeEngine.engineName.indexOf("OpenJDK 25") >= 0)
    }

    @Test
    fun testElfHeaderInspectionAarch64() {
        val tempFile = File.createTempFile("mock_java_arm64", ".bin")
        tempFile.deleteOnExit()

        val arm64Header = ByteArray(64)
        // ELF Magic: 0x7F, 'E', 'L', 'F'
        arm64Header[0] = 0x7F.toByte()
        arm64Header[1] = 'E'.code.toByte()
        arm64Header[2] = 'L'.code.toByte()
        arm64Header[3] = 'F'.code.toByte()
        // 64-bit
        arm64Header[4] = 2
        // Little Endian
        arm64Header[5] = 1
        // Version
        arm64Header[6] = 1
        // e_type = 2 (ET_EXEC) at offset 16
        arm64Header[16] = 2
        arm64Header[17] = 0
        // e_machine = 0x00B7 (183, EM_AARCH64) at offset 18
        arm64Header[18] = 0xB7.toByte()
        arm64Header[19] = 0x00

        FileOutputStream(tempFile).use { it.write(arm64Header) }

        val manager = OpenJdk25ToolchainManager.getInstance()
        val info = manager.inspectElfHeader(tempFile)

        assertTrue("Should be valid ELF", info.isValidElf)
        assertTrue("Should be 64-bit", info.is64Bit)
        assertTrue("Should be little endian", info.isLittleEndian)
        assertEquals(0xB7, info.machine)
        assertTrue("Should identify as AArch64 ELF", info.isAarch64Elf)
    }

    @Test
    fun testElfHeaderInspectionRejectsNonAarch64() {
        val tempFile = File.createTempFile("mock_java_x86_64", ".bin")
        tempFile.deleteOnExit()

        val x86Header = ByteArray(64)
        x86Header[0] = 0x7F.toByte()
        x86Header[1] = 'E'.code.toByte()
        x86Header[2] = 'L'.code.toByte()
        x86Header[3] = 'F'.code.toByte()
        x86Header[4] = 2
        x86Header[5] = 1
        // e_machine = 0x3E (AMD64)
        x86Header[18] = 0x3E.toByte()
        x86Header[19] = 0x00

        FileOutputStream(tempFile).use { it.write(x86Header) }

        val manager = OpenJdk25ToolchainManager.getInstance()
        val info = manager.inspectElfHeader(tempFile)

        assertTrue(info.isValidElf)
        assertTrue(info.is64Bit)
        assertFalse("x86_64 must NOT be accepted as AArch64", info.isAarch64Elf)
    }

    @Test
    fun testJdkDirectoryStructureAndPaths() {
        val manager = OpenJdk25ToolchainManager.getInstance()
        val fakeFilesDir = ApplicationProvider.getApplicationContext<Context>().filesDir

        val toolsDir = manager.getToolsDirectory(fakeFilesDir)
        assertEquals(File(fakeFilesDir, "tools").absolutePath, toolsDir.absolutePath)

        val openJdkDir = manager.getOpenJdk25Directory(fakeFilesDir)
        assertEquals(File(fakeFilesDir, "lumina/lib/jvm/java-25-openjdk").absolutePath, openJdkDir.absolutePath)

        val javaHome = manager.getJavaHome(fakeFilesDir)
        assertEquals(File(fakeFilesDir, "lumina/lib/jvm/java-25-openjdk").absolutePath, javaHome.absolutePath)

        assertEquals(File(fakeFilesDir, "lumina/lib/jvm/java-25-openjdk/bin/java").absolutePath, manager.getJavaBinary(fakeFilesDir).absolutePath)
        assertEquals(File(fakeFilesDir, "lumina/lib/jvm/java-25-openjdk/bin/javac").absolutePath, manager.getJavacBinary(fakeFilesDir).absolutePath)
        assertEquals(File(fakeFilesDir, "lumina/lib/jvm/java-25-openjdk/bin/jar").absolutePath, manager.getJarBinary(fakeFilesDir).absolutePath)
        assertEquals(File(fakeFilesDir, "lumina/lib/jvm/java-25-openjdk/bin/jshell").absolutePath, manager.getJshellBinary(fakeFilesDir).absolutePath)
        assertEquals(File(fakeFilesDir, "lumina/lib/jvm/java-25-openjdk/release").absolutePath, manager.getReleaseFile(fakeFilesDir).absolutePath)

        val env = manager.getJdkEnvironment(javaHome)
        assertEquals(File(fakeFilesDir, "lumina/lib/jvm/java-25-openjdk").absolutePath, env["JAVA_HOME"])
        assertFalse(env.containsKey("LD_LIBRARY_PATH"))
        assertTrue(env["PATH"]!!.split(":").contains(File(fakeFilesDir, "lumina/bin").absolutePath))
    }

    @Test
    fun testOpenJdk25InstallationCheckWithoutEcj() {
        val manager = OpenJdk25ToolchainManager.getInstance()
        val tempFilesDir = File(System.getProperty("java.io.tmpdir"), "test_jdk25_env_" + System.currentTimeMillis())
        tempFilesDir.mkdirs()
        tempFilesDir.deleteOnExit()

        val javaHome = manager.getJavaHome(tempFilesDir)
        val binDir = File(javaHome, "bin")
        val libDir = File(javaHome, "lib")
        val serverDir = File(libDir, "server")
        binDir.mkdirs()
        serverDir.mkdirs()

        val javaBin = File(binDir, "java")
        val javacBin = File(binDir, "javac")
        val jarBin = File(binDir, "jar")
        val libJvm = File(serverDir, "libjvm.so")
        val libModules = File(libDir, "modules")
        val releaseFile = File(javaHome, "release")

        javaBin.writeText("ELF")
        javaBin.setExecutable(true)
        javacBin.writeText("ELF")
        javacBin.setExecutable(true)
        jarBin.writeText("ELF")
        libJvm.writeText("ELF")
        releaseFile.writeText("JAVA_VERSION=\"25.0.5\"")

        // Without lib/modules (> 5MB), isJdkInstalled should be false
        assertFalse("Without complete lib/modules, JDK is not considered installed", manager.isJdkInstalled(tempFilesDir))

        // Create mock modules image > 5MB
        val dummyBytes = ByteArray(5 * 1024 * 1024 + 100)
        libModules.writeBytes(dummyBytes)

        assertFalse("Files alone do not establish package ownership", manager.isJdkInstalled(tempFilesDir))
        val db = File(tempFilesDir, "lumina/var/lib/pacman/local/openjdk-25-25.0.5.1-1").apply { mkdirs() }
        File(db, "desc").writeText("%NAME%\nopenjdk-25\n\n%VERSION%\n25.0.5.1-1\n")
        assertTrue("With full OpenJDK structure and no ECJ requirement, isJdkInstalled should return true", manager.isJdkInstalled(tempFilesDir))
    }
}
