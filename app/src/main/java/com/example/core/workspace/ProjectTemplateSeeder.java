package com.example.core.workspace;

import com.example.core.vfs.VirtualFileStore;

/**
 * Pure workspace template provider.
 * Responsibility: Populate a {@link VirtualFileStore} with an initial Java Android project structure.
 */
public final class ProjectTemplateSeeder {

    public static final String DEFAULT_MAIN_JAVA_PATH =
            "app/src/main/java/com/devbin/app/MainActivity.java";
    public static final String DEFAULT_JNI_BRIDGE_PATH =
            "app/src/main/java/com/devbin/app/NativeBuildBridge.java";
    public static final String DEFAULT_MODEL_JAVA_PATH =
            "app/src/main/java/com/devbin/app/ModuleRegistry.java";
    public static final String DEFAULT_MANIFEST_PATH =
            "app/src/main/AndroidManifest.xml";
    public static final String DEFAULT_JNI_C_PATH =
            "app/src/main/jni/devbin_toolchain.c";

    public void seed(VirtualFileStore store) {
        if (store == null) {
            return;
        }
        store.registerDirectory("app/src/main/java/com/devbin/app");
        store.registerDirectory("app/src/main/jni");
        store.registerDirectory("app/src/main/res/layout");
        store.registerDirectory("app/src/main/res/values");

        store.putFile(DEFAULT_MAIN_JAVA_PATH,
                "package com.devbin.app;\n\n"
                + "import android.app.Activity;\n"
                + "import android.os.Bundle;\n"
                + "import android.util.Log;\n"
                + "import java.util.List;\n\n"
                + "/**\n"
                + " * Primary entry Activity for the offline Java APK target.\n"
                + " */\n"
                + "public class MainActivity extends Activity {\n\n"
                + "    private static final String TAG = \"DevBinRuntime\";\n"
                + "    private NativeBuildBridge buildBridge;\n"
                + "    private ModuleRegistry moduleRegistry;\n\n"
                + "    @Override\n"
                + "    protected void onCreate(Bundle savedInstanceState) {\n"
                + "        super.onCreate(savedInstanceState);\n"
                + "        this.buildBridge = new NativeBuildBridge();\n"
                + "        this.moduleRegistry = new ModuleRegistry();\n\n"
                + "        List<String> units = moduleRegistry.resolveCompileUnits();\n"
                + "        int status = buildBridge.verifyOfflineChain(units.size());\n"
                + "        Log.i(TAG, \"Offline JNI status code: \" + status);\n"
                + "    }\n\n"
                + "    public String formatBuildBanner(String projectName, int sdkVersion) {\n"
                + "        if (projectName == null || projectName.isEmpty()) {\n"
                + "            return \"DevBin :: Unnamed Target\";\n"
                + "        }\n"
                + "        return projectName + \" [API \" + sdkVersion + \"]\";\n"
                + "    }\n"
                + "}"
        );

        store.putFile(DEFAULT_JNI_BRIDGE_PATH,
                "package com.devbin.app;\n\n"
                + "import java.io.File;\n\n"
                + "/**\n"
                + " * Isolated JNI bridge module for offline APK compilation stages.\n"
                + " * Single Responsibility: Dispatch native toolchain invocations only.\n"
                + " */\n"
                + "public final class NativeBuildBridge {\n\n"
                + "    private static final String LIB_NAME = \"devbin_toolchain\";\n"
                + "    private boolean libraryLoaded = false;\n\n"
                + "    public int verifyOfflineChain(int sourceUnitCount) {\n"
                + "        if (sourceUnitCount <= 0) {\n"
                + "            return -1;\n"
                + "        }\n"
                + "        return sourceUnitCount * 100;\n"
                + "    }\n\n"
                + "    public boolean validateOutputDirectory(File buildDir) {\n"
                + "        return buildDir != null && (buildDir.exists() || buildDir.mkdirs());\n"
                + "    }\n\n"
                + "    public static native int invokeAapt2Compile(String resDirPath, String outFlataPath);\n\n"
                + "    public static native int invokeD8Dexer(String classJarPath, String outDexDir);\n"
                + "}"
        );

        store.putFile(DEFAULT_MODEL_JAVA_PATH,
                "package com.devbin.app;\n\n"
                + "import java.util.ArrayList;\n"
                + "import java.util.Collections;\n"
                + "import java.util.List;\n\n"
                + "/**\n"
                + " * Decoupled registry of isolated source compilation units.\n"
                + " */\n"
                + "public final class ModuleRegistry {\n\n"
                + "    private final List<String> registeredUnits = new ArrayList<>();\n\n"
                + "    public ModuleRegistry() {\n"
                + "        registeredUnits.add(\"core:lexer\");\n"
                + "        registeredUnits.add(\"core:analyzer\");\n"
                + "        registeredUnits.add(\"core:formatter\");\n"
                + "        registeredUnits.add(\"jni:aapt2-bridge\");\n"
                + "    }\n\n"
                + "    public List<String> resolveCompileUnits() {\n"
                + "        return Collections.unmodifiableList(registeredUnits);\n"
                + "    }\n"
                + "}"
        );

        store.putFile(DEFAULT_MANIFEST_PATH,
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\"\n"
                + "    package=\"com.devbin.app\">\n\n"
                + "    <application\n"
                + "        android:label=\"DevBinSample\"\n"
                + "        android:allowBackup=\"true\">\n"
                + "        <activity\n"
                + "            android:name=\".MainActivity\"\n"
                + "            android:exported=\"true\">\n"
                + "            <intent-filter>\n"
                + "                <action android:name=\"android.intent.action.MAIN\" />\n"
                + "                <category android:name=\"android.intent.category.LAUNCHER\" />\n"
                + "            </intent-filter>\n"
                + "        </activity>\n"
                + "    </application>\n"
                + "</manifest>"
        );

        store.putFile(DEFAULT_JNI_C_PATH,
                "#include <jni.h>\n\n"
                + "// Offline JNI entry points for AAPT2 + ECJ + D8 + ApkSig\n"
                + "JNIEXPORT jint JNICALL\n"
                + "Java_com_devbin_app_NativeBuildBridge_invokeAapt2Compile(\n"
                + "        JNIEnv *env, jclass clazz, jstring resPath, jstring outPath) {\n"
                + "    return 0;\n"
                + "}\n"
        );
    }
}
