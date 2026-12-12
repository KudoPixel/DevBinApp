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
  fun luminaEnvironmentUsesSharedHomeAndPreservesUserConfiguration() {
    val tempRoot = java.nio.file.Files.createTempDirectory("devbin-lumina-test").toFile()
    try {
      val files = java.io.File(tempRoot, "files").apply { mkdirs() }
      val home = java.io.File(files, "home").apply { mkdirs() }
      val rc = java.io.File(home, ".zshrc")
      rc.writeText("export MY_CUSTOM_VAR=keep_me\n")
      com.example.core.zsh.ZshManager.ensureUserHomeConfigured(files)
      val ide = java.io.File(files, "bin/ide")
      assertTrue(ide.isFile)
      val first = ide.readText()
      com.example.core.zsh.ZshManager.ensureUserHomeConfigured(files)
      assertEquals(first, ide.readText())
      assertEquals("export MY_CUSTOM_VAR=keep_me\n", rc.readText())
      assertFalse(java.io.File(home, ".programs").exists())
      assertFalse(java.io.File(files, "lumina").exists())
      val env = com.example.core.zsh.ZshManager.buildToolchainEnvironmentMap(files)
      assertEquals(home.absolutePath, env["HOME"])
      assertEquals(java.io.File(files, "lumina").absolutePath, env["LUMINA_ROOT"])
      assertEquals("xterm-256color", env["TERM"])
      assertEquals(java.io.File(files, "lumina/bin").absolutePath, env["PATH"]!!.split(":").first())
      for (name in listOf("LD_LIBRARY_PATH", "ZDOTDIR", "CURL_HOME", "GIT_HOME",
          "ZSH_ROOT", "ZSH_BUNDLE_ROOT", "GRADLE_HOME", "GRADLE_USER_HOME",
          "ANDROID_USER_HOME", "ANDROID_SDK_ROOT", "PREFIX")) {
        assertFalse("Unexpected variable: " + name, env.containsKey(name))
      }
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
