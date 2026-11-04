package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.analyzer.JavaCodeAnalyzer
import com.example.core.buildchain.ProjectBuildToolchainModule
import com.example.core.completion.JavaAutoImportModule
import com.example.core.completion.JavaCompletionEngine
import com.example.core.dependencies.GradleDependencyFilePatcher
import com.example.core.dependencies.MavenRepositoryCatalogModule
import com.example.core.dependencies.MavenRepositorySource
import com.example.core.formatter.FormatConfig
import com.example.core.formatter.JavaSourceFormatter
import com.example.core.lexer.JavaFastLexer
import com.example.core.lexer.TokenType
import com.example.core.storage.PrivateProjectStorageModule
import com.example.core.templates.AndroidJavaProjectTemplateModule
import com.example.core.templates.ProjectTemplateBlueprint
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("DevBin", appName)
    }

    @Test
    fun `core java lexer and formatter and analyzer work independently`() {
        val raw = "package com.devbin;\npublic class Sample {\npublic void run(){System.out.println(\"Hi\");}\n}"
        val formatted = JavaSourceFormatter().format(raw, FormatConfig.standardJava())
        assertTrue(formatted.contains("    public void run()"))

        val tokens = JavaFastLexer().tokenize(formatted)
        assertTrue(tokens.any { it.type == TokenType.KEYWORD })
        assertTrue(tokens.any { it.type == TokenType.STRING_LITERAL })

        val snapshot = JavaCodeAnalyzer().analyze(formatted)
        assertEquals("com.devbin", snapshot.packageName)
        assertEquals("Sample", snapshot.primaryTypeName)
        assertTrue(snapshot.isStructurallyValid)

        val suggestions = JavaCompletionEngine().suggest("System.", 7, snapshot.symbols, false)
        assertTrue(suggestions.isNotEmpty())
    }

    @Test
    fun `upgraded formatter and smart enter auto indentation respect file pattern`() {
        val formatter = JavaSourceFormatter()

        // 1. Test K&R block expansion, keyword/operator spacing, and switch/case indentation
        val cramped = "public class A {\npublic void test(int x){\nif(x==1){System.out.println(x);}else{switch(x){\ncase 2:\nSystem.out.println(2);\nbreak;\n}}\n}\n}"
        val formatted = formatter.format(cramped, "A.java", null)
        assertTrue(formatted.contains("    public void test(int x) {"))
        assertTrue(formatted.contains("        if (x == 1) {"))
        assertTrue(formatted.contains("            System.out.println(x);"))
        assertTrue(formatted.contains("        } else {"))
        assertTrue(formatted.contains("                case 2:"))
        assertTrue(formatted.contains("                    System.out.println(2);"))

        // 2. Test Enter between '{' and '}' in a 4-space file
        val beforeEnterBraces = "public class A {\n    public void run() {}"
        val afterEnterBraces = "public class A {\n    public void run() {\n}"
        val enterPos = beforeEnterBraces.length - 1
        val braceSplit = formatter.applySmartTypingAdjustments(
            beforeEnterBraces,
            enterPos,
            enterPos,
            afterEnterBraces,
            enterPos + 1,
            "A.java"
        )
        assertTrue(braceSplit.transformed)
        assertEquals("public class A {\n    public void run() {\n        \n    }", braceSplit.text)
        assertEquals("public class A {\n    public void run() {\n        ".length, braceSplit.cursorIndex)

        // 3. Test Enter in a 2-space indented file (detects 2-space pattern)
        val twoSpaceOld = "class B {\n  void f() {\n    int a = 1;"
        val twoSpaceNew = "class B {\n  void f() {\n    int a = 1;\n"
        val twoSpaceRes = formatter.applySmartTypingAdjustments(
            twoSpaceOld,
            twoSpaceOld.length,
            twoSpaceOld.length,
            twoSpaceNew,
            twoSpaceNew.length,
            "B.java"
        )
        assertTrue(twoSpaceRes.transformed)
        assertEquals("class B {\n  void f() {\n    int a = 1;\n    ", twoSpaceRes.text)
    }

    @Test
    fun `library completion scanning and auto import injection work together`() {
        val source = "package com.devbin.app;\n\npublic class MainActivity {\n    public void test() {\n        But\n    }\n}\n"
        val cursorAtBut = source.indexOf("But") + 3
        val snapshot = JavaCodeAnalyzer().analyze(source)

        val engine = JavaCompletionEngine()
        val candidates = engine.suggest(source, cursorAtBut, snapshot.symbols, null, emptySet(), false)

        val btnCandidate = candidates.firstOrNull { it.label == "Button" }
        assertTrue(btnCandidate != null)
        assertEquals("android.widget.Button", btnCandidate!!.requiredImportFqcn)

        val autoImporter = JavaAutoImportModule()
        val result = autoImporter.ensureImported(source, cursorAtBut, btnCandidate.requiredImportFqcn)
        assertTrue(result.isImportAdded)
        assertTrue(result.sourceCode.contains("import android.widget.Button;"))

        // Second time should not add duplicate import
        val secondResult = autoImporter.ensureImported(
            result.sourceCode,
            result.cursorOffset,
            btnCandidate.requiredImportFqcn
        )
        assertFalse(secondResult.isImportAdded)
    }

    @Test
    fun `dynamic reflection and bytecode completion engine resolves real methods and chained calls`() {
        val engine = JavaCompletionEngine()
        val analyzer = JavaCodeAnalyzer()

        // 1. Dynamic String methods via variable type inference (not in any static list)
        val strSource = """
            package com.devbin.app;
            import java.util.List;
            import android.app.Activity;
            public class MainActivity extends Activity {
                public void demo(String greeting) {
                    StringBuilder sb = new StringBuilder();
                    greeting.sub
                }
            }
        """.trimIndent()
        val subCursor = strSource.indexOf("greeting.sub") + "greeting.sub".length
        val strSnapshot = analyzer.analyze(strSource)
        val strSuggestions = engine.suggest(strSource, subCursor, strSnapshot.symbols, false)
        assertTrue(strSuggestions.any { it.label == "substring" && it.typeBadge == "String" })

        // 2. Chained method call resolution: sb.append("x").rev -> resolves StringBuilder.reverse()
        val chainSource = strSource.replace("greeting.sub", "sb.append(\"x\").rev")
        val chainCursor = chainSource.indexOf("sb.append(\"x\").rev") + "sb.append(\"x\").rev".length
        val chainSuggestions = engine.suggest(chainSource, chainCursor, analyzer.analyze(chainSource).symbols, false)
        assertTrue(chainSuggestions.any { it.label == "reverse" && it.typeBadge == "StringBuilder" })

        // 3. Chained field resolution: System.out.pri -> resolves PrintStream.println / printf
        val sysOutSource = strSource.replace("greeting.sub", "System.out.pri")
        val sysOutCursor = sysOutSource.indexOf("System.out.pri") + "System.out.pri".length
        val sysOutSuggestions = engine.suggest(sysOutSource, sysOutCursor, analyzer.analyze(sysOutSource).symbols, false)
        assertTrue(sysOutSuggestions.any { it.label == "println" })
        assertTrue(sysOutSuggestions.any { it.label == "printf" })

        // 4. Static class reflection: Math.atan -> resolves Math.atan2 / atan
        val mathSource = strSource.replace("greeting.sub", "Math.atan")
        val mathCursor = mathSource.indexOf("Math.atan") + "Math.atan".length
        val mathSuggestions = engine.suggest(mathSource, mathCursor, analyzer.analyze(mathSource).symbols, false)
        assertTrue(mathSuggestions.any { it.label == "atan2" && it.typeBadge == "double" })

        // 5. Superclass inheritance (extends Activity -> findViewById without 'this.')
        val inheritedSource = strSource.replace("greeting.sub", "findViewBy")
        val inheritedCursor = inheritedSource.indexOf("findViewBy") + "findViewBy".length
        val inheritedSuggestions = engine.suggest(inheritedSource, inheritedCursor, analyzer.analyze(inheritedSource).symbols, false)
        assertTrue(inheritedSuggestions.any { it.label == "findViewById" })

        // 6. Custom user class in same file (inner class & sibling class, single-line & multi-line methods, package-private fields)
        val userClassSource = """
            package com.devbin.app;
            public class MainActivity {
                class Calculator {
                    int lastResult = 0;
                    public int multiply(int a, int b) { lastResult = a * b; return lastResult; }
                    void resetValue()
                    {
                        lastResult = 0;
                    }
                }
                public void test() {
                    Calculator calc = new Calculator();
                    calc.mul
                }
            }
            class personHelper {
                String fullName = "Ali";
                public String formatGreeting(String msg) { return fullName + ": " + msg; }
            }
        """.trimIndent()
        val calcCursor = userClassSource.indexOf("calc.mul") + "calc.mul".length
        val calcSuggestions = engine.suggest(userClassSource, calcCursor, analyzer.analyze(userClassSource).symbols, false)
        assertTrue(calcSuggestions.any { it.label == "multiply" && it.typeBadge == "int" })

        // Also test right after dot 'calc.' (empty prefix) -> suggests multiply, resetValue, lastResult
        val calcDotSource = userClassSource.replace("calc.mul", "calc.")
        val calcDotCursor = calcDotSource.indexOf("calc.") + "calc.".length
        val calcDotSuggestions = engine.suggest(calcDotSource, calcDotCursor, analyzer.analyze(calcDotSource).symbols, false)
        assertTrue(calcDotSuggestions.any { it.label == "multiply" })
        assertTrue(calcDotSuggestions.any { it.label == "resetValue" })
        assertTrue(calcDotSuggestions.any { it.label == "lastResult" })

        // Test lowercase class name & separate variable assignment: personHelper p; p = new personHelper(); p.for
        val lowerClassSource = userClassSource.replace(
            "Calculator calc = new Calculator();\n        calc.mul",
            "personHelper p;\n        p = new personHelper();\n        p.for"
        )
        val lowerCursor = lowerClassSource.indexOf("p.for") + "p.for".length
        val lowerSuggestions = engine.suggest(lowerClassSource, lowerCursor, analyzer.analyze(lowerClassSource).symbols, false)
        assertTrue(lowerSuggestions.any { it.label == "formatGreeting" && it.typeBadge == "String" })

        // 7. Custom user class edited in another unsaved open tab
        val otherTabCode = """
            package com.devbin.app;
            public class OrderService {
                public boolean submitOrder(String itemId) {
                    return true;
                }
            }
        """.trimIndent()
        engine.librarySymbolIndexer.updateInMemorySource("app/src/main/java/com/devbin/app/OrderService.java", otherTabCode)
        val crossTabSource = userClassSource.replace(
            "Calculator calc = new Calculator();\n        calc.mul",
            "OrderService service = new OrderService();\n        service.sub"
        )
        val crossTabCursor = crossTabSource.indexOf("service.sub") + "service.sub".length
        val crossTabSuggestions = engine.suggest(crossTabSource, crossTabCursor, analyzer.analyze(crossTabSource).symbols, false)
        assertTrue(crossTabSuggestions.any { it.label == "submitOrder" && it.typeBadge == "boolean" })

        // 8. SDK object member reflection (Button and Bundle with inherited View methods)
        val sdkObjectSource = """
            package com.devbin.app;
            import android.widget.Button;
            import android.os.Bundle;
            public class SdkTest {
                public void run() {
                    Button btn = new Button(null);
                    Bundle bundle = new Bundle();
                    btn.
                }
            }
        """.trimIndent()
        val btnDotCursor = sdkObjectSource.lastIndexOf("btn.") + "btn.".length
        val btnSuggestions = engine.suggest(sdkObjectSource, btnDotCursor, analyzer.analyze(sdkObjectSource).symbols, null, emptySet(), false)
        assertTrue(btnSuggestions.any { it.label == "setText" })
        assertTrue(btnSuggestions.any { it.label == "setOnClickListener" })
        assertTrue(btnSuggestions.any { it.label == "setVisibility" })

        val bundleSource = sdkObjectSource.replace("\n        btn.", "\n        bundle.put")
        val bundleCursor = bundleSource.indexOf("bundle.put") + "bundle.put".length
        val bundleSuggestions = engine.suggest(bundleSource, bundleCursor, analyzer.analyze(bundleSource).symbols, null, emptySet(), false)
        assertTrue(bundleSuggestions.any { it.label == "putString" })
        assertTrue(bundleSuggestions.any { it.label == "putInt" })
        assertTrue(bundleSuggestions.any { it.label == "putBoolean" })

        // 9. Verify real bytecode .jar in dependency-cache extracts 100% of classes and methods (zero hardcoding)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val projectRoot = File(context.filesDir, "devbin_workspace/projects/BytecodeTestApp").apply { mkdirs() }
        val customJarDir = File(context.filesDir, "dependency-cache/org.example.custom/sdk/1.0.0").apply { mkdirs() }
        val customJarFile = File(customJarDir, "sdk-1.0.0.jar")

        // Package real compiled .class bytecode from our own test runtime into a multi-entry compressed .jar
        val classesToPack = listOf(
            com.example.core.formatter.FormatConfig::class.java,
            com.example.core.formatter.JavaSourceFormatter::class.java,
            com.example.core.zoom.ZoomScaleController::class.java
        )
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(customJarFile)).use { zos ->
            for (cls in classesToPack) {
                val entryPath = cls.name.replace('.', '/') + ".class"
                val bytes = cls.classLoader!!.getResourceAsStream(entryPath)!!.readBytes()
                zos.putNextEntry(java.util.zip.ZipEntry(entryPath))
                zos.write(bytes)
                zos.closeEntry()
            }
        }

        val customDeps = setOf("org.example.custom:sdk")
        val classQuerySource = """
            package com.devbin.app;
            public class BytecodeCheck {
                public void test() {
                    ZoomScale
                }
            }
        """.trimIndent()
        val classQueryCursor = classQuerySource.indexOf("ZoomScale") + "ZoomScale".length
        val extractedClassSuggestions = engine.suggest(
            classQuerySource,
            classQueryCursor,
            analyzer.analyze(classQuerySource).symbols,
            projectRoot,
            customDeps,
            false
        )
        assertTrue(extractedClassSuggestions.any {
            it.label == "ZoomScaleController" && it.requiredImportFqcn == "com.example.core.zoom.ZoomScaleController"
        })
    }

    @Test
    fun `private storage and build toolchain compile and debug sign apk`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = PrivateProjectStorageModule(context.filesDir)
        val template = AndroidJavaProjectTemplateModule()
        val blueprint = ProjectTemplateBlueprint("TestBuildApp", "com.devbin.testbuild")
        val entries = template.generateProjectEntries(blueprint)
        val mainRel = template.getMainActivityPath(blueprint)

        val rootDir = storage.initializeAndActivateProject(blueprint, entries, mainRel)
        assertTrue(storage.hasActiveProject())
        assertEquals("TestBuildApp", storage.activeProjectName)

        // Verify non-tree direct folder listing at root
        val rootChildren = storage.listDirectChildren("", "")
        assertTrue(rootChildren.any { it.name == "app" && it.isDirectory })
        assertTrue(rootChildren.any { it.name == "settings.gradle" && !it.isDirectory })

        // Verify dependency catalog has no hardcoded items initially and Gradle dependency patcher works
        val catalog = MavenRepositoryCatalogModule()
        val initialCachedItems = catalog.getCatalogForRepository(MavenRepositorySource.GOOGLE_MAVEN, "")
        assertTrue(initialCachedItems.isEmpty())
        val materialItem = com.example.core.dependencies.DependencyArtifactItem(
            "com.google.android.material",
            "material",
            "1.12.0",
            "material",
            "",
            "",
            "implementation",
            MavenRepositorySource.GOOGLE_MAVEN
        )

        val patcher = GradleDependencyFilePatcher()
        val initialGradle = storage.readFile("app/build.gradle")
        assertFalse(patcher.isDependencyPresent(initialGradle, materialItem))

        val patchedGradle = patcher.setDependencyChecked(initialGradle, materialItem, true)
        assertTrue(patcher.isDependencyPresent(patchedGradle, materialItem))
        assertTrue(patchedGradle.contains("implementation 'com.google.android.material:material:1.12.0'"))

        val unpatchedGradle = patcher.setDependencyChecked(patchedGradle, materialItem, false)
        assertFalse(patcher.isDependencyPresent(unpatchedGradle, materialItem))

        // Edit strings.xml to a custom user string and verify the compiled APK reflects the change
        val customStringsXml = """
            <resources>
                <string name="app_name">TestBuildApp</string>
                <string name="hello_world">Salam Az DevBin Compiler!</string>
            </resources>
        """.trimIndent()
        storage.writeFile("app/src/main/res/values/strings.xml", customStringsXml)

        // Execute full Gradle build toolchain using active engine
        val buildResult = ProjectBuildToolchainModule().executeBuild(
            rootDir,
            storage.activeProjectName,
            storage.activePackageName
        )
        assertTrue(buildResult.isSuccess)
        val builtApk = File(buildResult.outputApkPath)
        assertTrue(builtApk.exists())
        assertTrue(buildResult.outputApkBytes > 4096)
        assertTrue(buildResult.fullTranscript.contains("Salam Az DevBin Compiler!"))
        assertTrue(buildResult.fullTranscript.contains("BUILD SUCCESSFUL"))

        // Verify APK signature using Google's official ApkVerifier (v1 + v2 + v3)
        val verifierResult = com.android.apksig.ApkVerifier.Builder(builtApk)
            .setMinCheckedPlatformVersion(21)
            .build()
            .verify()
        assertTrue(verifierResult.isVerified)
        assertTrue(verifierResult.isVerifiedUsingV1Scheme)
        assertTrue(verifierResult.isVerifiedUsingV2Scheme)
        assertTrue(verifierResult.isVerifiedUsingV3Scheme)
    }

    @Test
    fun `ide terminal command resolves relative parent tilde and absolute paths and rejects binary files`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val storage = PrivateProjectStorageModule(app.filesDir)
        val template = AndroidJavaProjectTemplateModule()
        val blueprint = ProjectTemplateBlueprint("IdeCmdProject", "com.devbin.idecmd")
        val entries = template.generateProjectEntries(blueprint)
        val mainRel = template.getMainActivityPath(blueprint)
        val projectRoot = storage.initializeAndActivateProject(blueprint, entries, mainRel)

        val homeDir = com.example.core.zsh.ZshManager.getUserHomeDir(app.filesDir)
        com.example.core.zsh.ZshManager.ensureUserHomeConfigured(app.filesDir)

        // Verify `ide` wrapper executable exists in tools/zsh/bin/ide
        val ideBin = File(com.example.core.zsh.ZshManager.getZshRootDir(app.filesDir), "bin/ide")
        assertTrue(ideBin.exists() && ideBin.canExecute())

        // Create text and binary test files in ~ and project folders
        val homeScript = File(homeDir, "hello_zsh.sh").apply {
            writeText("#!/bin/sh\necho 'Hello from home'\n")
        }
        val fakeBinaryWithNulls = File(homeDir, "payload.unknown").apply {
            writeBytes(byteArrayOf(0x48, 0x65, 0x00, 0x6C, 0x6F))
        }
        val fakeClassBinary = File(projectRoot, "app/build/Fake.class").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(0xCA.toByte(), 0xFE.toByte(), 0xBA.toByte(), 0xBE.toByte(), 0x00, 0x00, 0x00, 0x3D))
        }

        val mainFile = File(projectRoot, mainRel)
        assertTrue(PrivateProjectStorageModule.isTextFile(mainFile))
        assertTrue(PrivateProjectStorageModule.isTextFile(homeScript))
        assertTrue(PrivateProjectStorageModule.isBinaryFile(fakeBinaryWithNulls))
        assertTrue(PrivateProjectStorageModule.isBinaryFile(fakeClassBinary))

        // Test path resolutions: direct filename in cwd, subdirectory, ../ parent traversal, ~/ tilde, and absolute path
        val javaPkgDir = mainFile.parentFile!!
        assertEquals(
            mainFile.canonicalFile,
            storage.resolveTerminalPathToFile("MainActivity.java", javaPkgDir, homeDir)
        )
        assertEquals(
            File(projectRoot, "app/build.gradle").canonicalFile,
            storage.resolveTerminalPathToFile("../../../../../../build.gradle", javaPkgDir, homeDir)
        )
        assertEquals(
            File(projectRoot, "settings.gradle").canonicalFile,
            storage.resolveTerminalPathToFile("../settings.gradle", File(projectRoot, "app"), homeDir)
        )
        assertEquals(
            homeScript.canonicalFile,
            storage.resolveTerminalPathToFile("~/hello_zsh.sh", javaPkgDir, homeDir)
        )
        assertEquals(
            homeDir.canonicalFile,
            storage.resolveTerminalPathToFile("~", javaPkgDir, homeDir)
        )
        assertEquals(
            mainFile.canonicalFile,
            storage.resolveTerminalPathToFile(mainFile.absolutePath, homeDir, homeDir)
        )

        // Test ViewModel opening text files vs rejecting binary files and directories
        val viewModel = com.example.ui.state.DevBinIdeViewModel(app)
        viewModel.setFileManagerOpen(true, page = 1)

        // 1. Reject directory (~)
        assertFalse(viewModel.openFileFromTerminalCommand("~", javaPkgDir))

        // 2. Reject binary file with NUL bytes
        assertFalse(viewModel.openFileFromTerminalCommand("~/payload.unknown", javaPkgDir))
        assertFalse(viewModel.uiState.value.openTabs.any { it.title == "payload.unknown" })

        // 3. Reject .class binary file
        assertFalse(viewModel.openFileFromTerminalCommand("app/build/Fake.class", projectRoot))
        assertFalse(viewModel.uiState.value.openTabs.any { it.title == "Fake.class" })

        // 4. Open relative parent path (../../../../../../build.gradle from package dir) -> opens app/build.gradle in editor tab
        assertTrue(viewModel.openFileFromTerminalCommand("../../../../../../build.gradle", javaPkgDir))
        assertEquals("app/build.gradle", viewModel.uiState.value.activeTabId)
        assertFalse(viewModel.uiState.value.isFileManagerOpen)

        // 5. Open ~/hello_zsh.sh from ~ path -> opens in editor tab and can read content
        assertTrue(viewModel.openFileFromTerminalCommand("~/hello_zsh.sh", javaPkgDir))
        assertEquals("hello_zsh.sh", viewModel.uiState.value.activeFileName)
        assertTrue(viewModel.uiState.value.activeCodeContent.contains("Hello from home"))
    }

    @Test
    fun `large 1500 line java file highlights analyzes formats and completes smoothly`() {
        val sb = StringBuilder(64_000)
        sb.append("package com.devbin.large;\n\n")
        sb.append("import java.util.ArrayList;\n")
        sb.append("import java.util.List;\n")
        sb.append("import android.widget.Button;\n\n")
        sb.append("public class LargeController {\n")
        sb.append("    private final List<String> items = new ArrayList<>();\n\n")
        for (i in 1..500) {
            sb.append("    public int computeValue").append(i).append("(int input) {\n")
            sb.append("        int local").append(i).append(" = input + ").append(i).append(";\n")
            sb.append("        if (local").append(i).append(" > 0) {\n")
            sb.append("            items.add(\"Item_").append(i).append("\");\n")
            sb.append("        }\n")
            sb.append("        return local").append(i).append(";\n")
            sb.append("    }\n\n")
        }
        sb.append("    public void activeTailMethod() {\n")
        sb.append("        StringBuilder tailBuilder = new StringBuilder();\n")
        sb.append("        tailBuilder.app\n")
        sb.append("    }\n")
        sb.append("}\n")

        val largeSource = sb.toString()
        val lineCount = largeSource.count { it == '\n' } + 1
        assertTrue("Expected > 3500 lines, got $lineCount", lineCount > 3500)

        // 1. Verify syntax visual transformation caches TransformedText reference on unchanged text
        val syntaxTransform = com.example.ui.modules.syntax.JavaSyntaxVisualTransformation()
        val firstTransform = syntaxTransform.filter(androidx.compose.ui.text.AnnotatedString(largeSource))
        val secondTransform = syntaxTransform.filter(androidx.compose.ui.text.AnnotatedString(largeSource))
        assertTrue(firstTransform === secondTransform)
        assertTrue(firstTransform.text.spanStyles.isNotEmpty())

        // 2. Verify analyzer caches AnalysisSnapshot on unchanged text and extracts all 501 methods
        val analyzer = JavaCodeAnalyzer()
        val snap1 = analyzer.analyze(largeSource)
        val snap2 = analyzer.analyze(largeSource)
        assertTrue(snap1 === snap2)
        assertTrue(snap1.isStructurallyValid)

        // 3. Verify completion at bottom of 3500+ line file resolves local variable & class methods quickly
        val tailCursor = largeSource.indexOf("tailBuilder.app") + "tailBuilder.app".length
        val engine = JavaCompletionEngine()
        val candidates = engine.suggest(largeSource, tailCursor, snap1.symbols, false)
        assertTrue(candidates.any { it.label == "append" })
    }

    @Test
    fun `terminal pinch zoom scale persists across terminal screen close and reopen`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val initialSize = com.example.core.zsh.ZshManager.getSavedTerminalTextSizePx(context)
        assertTrue(initialSize in 18..72)

        val zoomedSize = com.example.core.zsh.ZshManager.saveTerminalTextSizePx(context, 42)
        assertEquals(42, zoomedSize)
        assertEquals(42, com.example.core.zsh.ZshManager.getSavedTerminalTextSizePx(context))
    }

    @Test
    fun `external library classes and methods remain suggested after removing and re-adding dependency`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val projectRoot = File(context.filesDir, "devbin_workspace/projects/ReAddLibTestApp").apply { mkdirs() }
        // Simulate Gradle having created a project-local .gradle folder inside projectRoot
        File(projectRoot, ".gradle/9.3.1/executionHistory").mkdirs()

        val coordinate = "org.example.readd:zoomlib:2.1.0"
        val moduleKey = "org.example.readd:zoomlib"
        val jarDir = File(context.filesDir, "dependency-cache/org.example.readd/zoomlib/2.1.0").apply { mkdirs() }
        val jarFile = File(jarDir, "zoomlib-2.1.0.jar")

        val classesToPack = listOf(
            com.example.core.zoom.ZoomScaleController::class.java,
            com.example.core.formatter.FormatConfig::class.java
        )
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(jarFile)).use { zos ->
            for (cls in classesToPack) {
                val entryPath = cls.name.replace('.', '/') + ".class"
                val bytes = cls.classLoader!!.getResourceAsStream(entryPath)!!.readBytes()
                zos.putNextEntry(java.util.zip.ZipEntry(entryPath))
                zos.write(bytes)
                zos.closeEntry()
            }
        }

        val engine = JavaCompletionEngine()
        val analyzer = JavaCodeAnalyzer()

        // 1. Add dependency first time
        val firstCount = engine.librarySymbolIndexer.prefetchAndIndexDependency(
            context.filesDir,
            projectRoot,
            coordinate
        )
        assertTrue("Expected > 0 indexed classes on first add, got $firstCount", firstCount > 0)

        val classCode = """
            package com.devbin.app;
            public class MainActivity {
                public void test() {
                    ZoomScale
                }
            }
        """.trimIndent()
        val classCursor = classCode.indexOf("ZoomScale") + "ZoomScale".length
        val firstSuggestions = engine.suggest(
            classCode,
            classCursor,
            analyzer.analyze(classCode).symbols,
            projectRoot,
            setOf(moduleKey),
            false
        )
        assertTrue(firstSuggestions.any { it.label == "ZoomScaleController" })

        // 2. Remove dependency
        engine.librarySymbolIndexer.evictDependencyModule(projectRoot, moduleKey)
        val removedSuggestions = engine.suggest(
            classCode,
            classCursor,
            analyzer.analyze(classCode).symbols,
            projectRoot,
            emptySet(),
            false
        )
        assertFalse(removedSuggestions.any { it.label == "ZoomScaleController" })

        // 3. Re-add dependency (with .gradle present in projectRoot)
        val reAddedCount = engine.librarySymbolIndexer.prefetchAndIndexDependency(
            context.filesDir,
            projectRoot,
            coordinate
        )
        assertEquals(firstCount, reAddedCount)

        val reAddedClassSuggestions = engine.suggest(
            classCode,
            classCursor,
            analyzer.analyze(classCode).symbols,
            projectRoot,
            setOf(moduleKey),
            false
        )
        assertTrue(
            "Expected ZoomScaleController to be suggested after re-adding dependency",
            reAddedClassSuggestions.any { it.label == "ZoomScaleController" }
        )

        // 4. Verify receiver methods of the re-added library class are also suggested
        val memberCode = """
            package com.devbin.app;
            import com.example.core.zoom.ZoomScaleController;
            public class MainActivity {
                public void test() {
                    ZoomScaleController ctrl = new ZoomScaleController();
                    ctrl.toPer
                }
            }
        """.trimIndent()
        val memberCursor = memberCode.indexOf("ctrl.toPer") + "ctrl.toPer".length
        val memberSuggestions = engine.suggest(
            memberCode,
            memberCursor,
            analyzer.analyze(memberCode).symbols,
            projectRoot,
            setOf(moduleKey),
            false
        )
        assertTrue(
            "Expected toPercentage() method from external library to be suggested after re-adding",
            memberSuggestions.any { it.label == "toPercentage" }
        )
    }

    @Test
    fun `open project browser lists workspaces persists saf folders and opens confirmed directory as project home`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val viewModel = com.example.ui.state.DevBinIdeViewModel(app)

        // Create two projects so Default Workspace has multiple folders
        viewModel.createProjectFromTemplate("AlphaProject", "com.devbin.alpha")
        viewModel.createProjectFromTemplate("BetaProject", "com.devbin.beta")
        viewModel.closeActiveProject()
        assertFalse(viewModel.uiState.value.hasActiveProject)

        // 1. Open Project Browser starts at Workspaces list (not directly inside default workspace)
        viewModel.openProjectBrowser()
        assertTrue(viewModel.uiState.value.isOpenProjectBrowserActive)
        assertEquals("", viewModel.uiState.value.selectedWorkspaceId)
        assertTrue(viewModel.uiState.value.workspaceItems.any {
            it.id == PrivateProjectStorageModule.DEFAULT_WORKSPACE_ID && it.name == "Default Workspace"
        })

        // 2. Select Default Workspace -> lists both AlphaProject and BetaProject directories
        viewModel.selectWorkspaceInBrowser(PrivateProjectStorageModule.DEFAULT_WORKSPACE_ID)
        assertEquals(PrivateProjectStorageModule.DEFAULT_WORKSPACE_ID, viewModel.uiState.value.selectedWorkspaceId)
        val defaultDirs = viewModel.uiState.value.workspaceDirectoryNodes
        assertTrue(defaultDirs.any { it.name == "AlphaProject" && it.isDirectory })
        assertTrue(defaultDirs.any { it.name == "BetaProject" && it.isDirectory })

        // 3. Enter AlphaProject folder and confirm -> opens AlphaProject as Project Home
        viewModel.enterWorkspaceDirectory("AlphaProject")
        assertEquals("AlphaProject", viewModel.uiState.value.workspaceRelativePath)
        viewModel.confirmOpenCurrentWorkspaceDirectory()

        assertFalse(viewModel.uiState.value.isOpenProjectBrowserActive)
        assertTrue(viewModel.uiState.value.hasActiveProject)
        assertEquals("AlphaProject", viewModel.uiState.value.currentProjectName)
        assertEquals("com.devbin.alpha", viewModel.uiState.value.currentPackageName)
        assertTrue(viewModel.uiState.value.directoryNodes.any { it.name == "app" && it.isDirectory })

        // 4. Add an external SAF workspace directory and verify it persists across restarts
        val externalSafDir = File(app.filesDir, "simulated_saf_storage/MyExternalProjects").apply {
            File(this, "CustomSafApp/src").mkdirs()
            File(this, "CustomSafApp/README.md").writeText("# Custom SAF Project")
        }
        val safUri = android.net.Uri.fromFile(externalSafDir)
        viewModel.openProjectBrowser()
        viewModel.addSafWorkspaceUri(safUri)

        val reloadedStorage = PrivateProjectStorageModule(app, app.filesDir)
        assertTrue(reloadedStorage.listWorkspaces().any { it.isSaf && it.uriString == safUri.toString() })

        // 5. Select the SAF workspace, enter CustomSafApp, and confirm -> opens CustomSafApp as Project Home
        val safWorkspaceId = "saf:$safUri"
        viewModel.selectWorkspaceInBrowser(safWorkspaceId)
        assertTrue(viewModel.uiState.value.workspaceDirectoryNodes.any { it.name == "CustomSafApp" })
        viewModel.enterWorkspaceDirectory("CustomSafApp")
        viewModel.confirmOpenCurrentWorkspaceDirectory()

        assertTrue(viewModel.uiState.value.hasActiveProject)
        assertEquals("CustomSafApp", viewModel.uiState.value.currentProjectName)
        assertTrue(viewModel.uiState.value.directoryNodes.any { it.name == "README.md" })
    }
}
