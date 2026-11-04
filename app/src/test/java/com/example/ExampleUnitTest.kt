package com.example

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun buildEngineManager_togglesEnginesModularity() {
    val manager = com.example.core.buildchain.engine.BuildEngineManager.getInstance()
    assertNotNull(manager)

    manager.activeEngineKind = com.example.core.buildchain.engine.EngineKind.NATIVE_OPENJDK_JNI
    assertEquals(com.example.core.buildchain.engine.EngineKind.NATIVE_OPENJDK_JNI, manager.activeEngineKind)
    assertEquals("Native OpenJDK / Termux JNI Toolchain", manager.activeEngine.engineName)

    manager.activeEngineKind = com.example.core.buildchain.engine.EngineKind.IN_PROCESS_BYTECODE
    assertEquals(com.example.core.buildchain.engine.EngineKind.IN_PROCESS_BYTECODE, manager.activeEngineKind)
    assertEquals("In-Process Bytecode Toolchain", manager.activeEngine.engineName)
  }

  @Test
  fun zshBundleIntegration_configuresEnvironmentFpathLauncherAndIdempotency() {
    val tempRoot = java.nio.file.Files.createTempDirectory("devbin-zsh-test").toFile()
    try {
      val filesDir = java.io.File(tempRoot, "files").apply { mkdirs() }
      val cacheDir = java.io.File(tempRoot, "cache").apply { mkdirs() }
      com.example.core.toolchain.RuntimeTempManager.initAppDirs(filesDir, cacheDir)

      val zshRoot = java.io.File(filesDir, "tools/zsh").apply { mkdirs() }
      val zshBinDir = java.io.File(zshRoot, "bin").apply { mkdirs() }
      val zshLibDir = java.io.File(zshRoot, "lib").apply { mkdirs() }
      val zshConfigDir = java.io.File(zshRoot, "config").apply { mkdirs() }
      val zshFuncDir = java.io.File(zshRoot, "share/zsh/functions").apply { mkdirs() }
      java.io.File(zshRoot, "share/zsh/site-functions").mkdirs()
      java.io.File(zshFuncDir, "Completion").mkdirs()
      val terminfoDir = java.io.File(zshRoot, "share/terminfo/x").apply { mkdirs() }
      java.io.File(terminfoDir, "xterm-256color").writeBytes(ByteArray(64) { 1 })

      // Bundle's real launch-zsh
      val launchZsh = java.io.File(zshRoot, "launch-zsh")
      launchZsh.writeText(
        """#!/system/bin/sh
set -eu

ROOT="${'$'}(CDPATH= cd -- "${'$'}(dirname -- "${'$'}0")" && pwd)" || exit 1

export ZSH_BUNDLE_ROOT="${'$'}ROOT"
export ZSH_DATA_DIR="${'$'}ROOT/share/zsh"
export ZDOTDIR="${'$'}ROOT/config"
export LD_LIBRARY_PATH="${'$'}ROOT/lib"
export PATH="/system/bin:/system/xbin"
export HOME="${'$'}{HOME:-${'$'}ROOT}"
export TERM="${'$'}{TERM:-xterm-256color}"

exec "${'$'}ROOT/bin/zsh" "${'$'}@"
"""
      )

      // Bundle's real config/.zshenv and config/.zshrc
      java.io.File(zshConfigDir, ".zshenv").writeText(
        """: "${'$'}{ZSH_BUNDLE_ROOT:?ZSH_BUNDLE_ROOT is not set}"
: "${'$'}{ZSH_DATA_DIR:=${'$'}ZSH_BUNDLE_ROOT/share/zsh}"
export ZSH_DATA_DIR

typeset -U fpath
fpath=(
  "${'$'}ZSH_DATA_DIR/functions"
  "${'$'}ZSH_DATA_DIR/functions"/**/*(N/)
  "${'$'}ZSH_DATA_DIR/site-functions"
)
"""
      )
      java.io.File(zshConfigDir, ".zshrc").writeText(
        """autoload -Uz compinit
compinit -i
setopt INTERACTIVE_COMMENTS
PROMPT='%n@android %~ %# '
"""
      )

      // Stub bin/zsh to verify launcher execution & passed environment on POSIX sh
      val binZsh = java.io.File(zshBinDir, "zsh")
      binZsh.writeText(
        """#!/bin/sh
echo "ZSH_BUNDLE_ROOT=${'$'}ZSH_BUNDLE_ROOT"
echo "ZSH_DATA_DIR=${'$'}ZSH_DATA_DIR"
echo "ZDOTDIR=${'$'}ZDOTDIR"
echo "HOME=${'$'}HOME"
echo "PATH=${'$'}PATH"
echo "LD_LIBRARY_PATH=${'$'}LD_LIBRARY_PATH"
echo "ARGS=${'$'}*"
"""
      )
      binZsh.setExecutable(true, false)

      // Pre-populate user custom lines in $ZDOTDIR/.zshrc and legacy managed block in $HOME/.zshrc
      val zdotDir = com.example.core.toolchain.RuntimeTempManager.ensureZshProgramHome(filesDir)
      val userHomeDir = com.example.core.toolchain.RuntimeTempManager.ensureProcessHome(filesDir)
      java.io.File(zdotDir, ".zshrc").writeText("export MY_CUSTOM_VAR=\"keep_me\"\n")
      java.io.File(userHomeDir, ".zshrc").writeText(
        """# >>> DEVBIN TOOLCHAIN ENV START >>>
export OLD_DUPLICATE="1"
# <<< DEVBIN TOOLCHAIN ENV END <<<
"""
      )

      // Run ensureUserHomeConfigured twice to verify idempotency
      com.example.core.zsh.ZshManager.ensureUserHomeConfigured(filesDir)
      val zshenvFirst = java.io.File(zdotDir, ".zshenv").readText()
      val zshrcFirst = java.io.File(zdotDir, ".zshrc").readText()
      val launchFirst = launchZsh.readText()

      com.example.core.zsh.ZshManager.ensureUserHomeConfigured(filesDir)
      val zshenvSecond = java.io.File(zdotDir, ".zshenv").readText()
      val zshrcSecond = java.io.File(zdotDir, ".zshrc").readText()
      val launchSecond = launchZsh.readText()

      assertEquals("ensureUserHomeConfigured must be idempotent for .zshenv", zshenvFirst, zshenvSecond)
      assertEquals("ensureUserHomeConfigured must be idempotent for .zshrc", zshrcFirst, zshrcSecond)
      assertEquals("ensureUserHomeConfigured must be idempotent for launch-zsh", launchFirst, launchSecond)

      // Legacy empty duplicate $HOME/.zshrc should be cleaned up
      assertFalse(java.io.File(userHomeDir, ".zshrc").exists())
      // User custom line in $ZDOTDIR/.zshrc must be preserved outside the managed block
      assertTrue(zshrcSecond.contains("export MY_CUSTOM_VAR=\"keep_me\""))
      assertEquals(1, Regex("# >>> DEVBIN TOOLCHAIN ENV START >>>").findAll(zshenvSecond).count())
      assertEquals(1, Regex("# >>> DEVBIN TOOLCHAIN ENV START >>>").findAll(zshrcSecond).count())

      // Verify ZSH_BUNDLE_ROOT and ZSH_DATA_DIR are set before sourcing $ZSH_BUNDLE_ROOT/config/.zshenv
      val bundleRootIdx = zshenvSecond.indexOf("export ZSH_BUNDLE_ROOT=\"${zshRoot.absolutePath}\"")
      val dataDirIdx = zshenvSecond.indexOf("export ZSH_DATA_DIR=\"\$ZSH_BUNDLE_ROOT/share/zsh\"")
      val sourceBundleZshenvIdx = zshenvSecond.indexOf("source \"\$ZSH_BUNDLE_ROOT/config/.zshenv\"")
      assertTrue(bundleRootIdx >= 0)
      assertTrue(dataDirIdx > bundleRootIdx)
      assertTrue(sourceBundleZshenvIdx > dataDirIdx)
      assertTrue(zshenvSecond.contains("fpath=(\${fpath:#/data/data/com.termux*})"))

      // Verify central environment has no duplicate PATH or LD_LIBRARY_PATH entries
      val env = com.example.core.toolchain.ToolchainProcessBuilder.buildCentralEnvironment(filesDir)
      assertEquals(zshRoot.absolutePath, env["ZSH_BUNDLE_ROOT"])
      assertEquals(java.io.File(zshRoot, "share/zsh").absolutePath, env["ZSH_DATA_DIR"])
      assertEquals(
        com.example.core.toolchain.RuntimeTempManager.ensureAndroidUserHome(filesDir).absolutePath,
        env["ANDROID_USER_HOME"]
      )
      assertNull("ANDROID_PREFS_ROOT must not be set alongside ANDROID_USER_HOME", env["ANDROID_PREFS_ROOT"])
      assertNull("ANDROID_SDK_HOME must not be set alongside ANDROID_USER_HOME", env["ANDROID_SDK_HOME"])
      val pathParts = env["PATH"]!!.split(":")
      assertEquals("PATH must not contain duplicate entries", pathParts.distinct(), pathParts)
      val ldParts = env["LD_LIBRARY_PATH"]!!.split(":")
      assertEquals("LD_LIBRARY_PATH must not contain duplicate entries", ldParts.distinct(), ldParts)

      // Verify launch-zsh execution via /bin/sh preserves DevBin env, avoids duplication, and forwards "$@"
      val shBin = if (java.io.File("/bin/sh").exists()) "/bin/sh" else "/system/bin/sh"
      val pb = com.example.core.toolchain.ToolchainProcessBuilder.create(
        userHomeDir,
        shBin,
        launchZsh.absolutePath,
        "-c",
        "echo hello"
      )
      // Replace /system/bin/sh shebang in stubbed test if running on host Linux without /system/bin/sh
      val proc = pb.start()
      val out = proc.inputStream.bufferedReader().readText()
      val exit = proc.waitFor()
      assertEquals(0, exit)
      assertTrue(out.contains("ZSH_BUNDLE_ROOT=${zshRoot.absolutePath}"))
      assertTrue(out.contains("ZSH_DATA_DIR=${java.io.File(zshRoot, "share/zsh").absolutePath}"))
      assertTrue(out.contains("ZDOTDIR=${zdotDir.absolutePath}"))
      assertTrue(out.contains("HOME=${userHomeDir.absolutePath}"))
      assertTrue(out.contains("ARGS=-c echo hello"))
      val launchedLd = out.lines().first { it.startsWith("LD_LIBRARY_PATH=") }.removePrefix("LD_LIBRARY_PATH=").split(":")
      assertEquals("Launcher must not duplicate LD_LIBRARY_PATH entries", launchedLd.distinct(), launchedLd)
      val launchedPath = out.lines().first { it.startsWith("PATH=") }.removePrefix("PATH=").split(":")
      assertEquals("Launcher must not duplicate PATH entries", launchedPath.distinct(), launchedPath)
    } finally {
      tempRoot.deleteRecursively()
    }
  }

  @Test
  fun xmlLayoutDesigner_parsesAddsEditsAndSerializesLayoutXml() {
    val sampleXml = """<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical"
    android:padding="24dp">

    <TextView
        android:id="@+id/greeting_text"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="Hello, World!"
        android:textSize="18sp" />

</LinearLayout>
"""
    assertTrue(
      com.example.ui.modules.layoutdesigner.XmlLayoutParserSerializer.isXmlLayoutFile(
        "app/src/main/res/layout/activity_main.xml",
        sampleXml
      )
    )
    assertFalse(
      com.example.ui.modules.layoutdesigner.XmlLayoutParserSerializer.isXmlLayoutFile(
        "app/src/main/AndroidManifest.xml",
        "<manifest />"
      )
    )

    val root = com.example.ui.modules.layoutdesigner.XmlLayoutParserSerializer.parseXmlToTree(sampleXml)
    assertEquals("LinearLayout", root.tag)
    assertEquals(1, root.children.size)
    assertEquals("greeting_text", root.children[0].androidId)

    val buttonSpec = com.example.ui.modules.layoutdesigner.AndroidWidgetCatalog.allSpecs.first { it.specId == "button" }
    val newBtnNode = com.example.ui.modules.layoutdesigner.AndroidWidgetCatalog.createNodeFromSpec(buttonSpec, root)
    val treeWithBtn = com.example.ui.modules.layoutdesigner.XmlLayoutParserSerializer.addChildToContainerOrParent(
      root = root,
      selectedNodeId = root.id,
      newChild = newBtnNode
    )
    assertEquals(2, treeWithBtn.children.size)

    val editedTree = com.example.ui.modules.layoutdesigner.XmlLayoutParserSerializer.updateNodeAttribute(
      root = treeWithBtn,
      targetId = newBtnNode.id,
      attrName = "android:text",
      attrValue = "Submit Now"
    )
    val serialized = com.example.ui.modules.layoutdesigner.XmlLayoutParserSerializer.serializeToXml(editedTree)
    assertTrue(serialized.contains("<Button"))
    assertTrue(serialized.contains("android:text=\"Submit Now\""))
  }
}
