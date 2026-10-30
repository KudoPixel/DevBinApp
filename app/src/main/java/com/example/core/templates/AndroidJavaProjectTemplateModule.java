package com.example.core.templates;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Structured Android Java "Hello World" Project Template Generator module.
 * Responsibility: Given a {@link ProjectTemplateBlueprint}, generate the complete directory
 * and file hierarchy of a standard Android Java project (Gradle, ProGuard, Manifest, Java, XMLs, Icons).
 * Zero knowledge of UI components, modals, or virtual file store implementation.
 */
public final class AndroidJavaProjectTemplateModule {

    public List<TemplateFileEntry> generateProjectEntries(ProjectTemplateBlueprint blueprint) {
        ProjectTemplateBlueprint spec = blueprint != null
                ? blueprint
                : new ProjectTemplateBlueprint("HelloWorldApp", "com.devbin.helloworld");

        String pkg = spec.getPackageName();
        String pkgDir = spec.getPackageDirectoryPath();
        String appName = spec.getProjectName();
        int minSdk = spec.getMinSdk();
        int targetSdk = spec.getTargetSdk();

        List<TemplateFileEntry> entries = new ArrayList<>();

        // 1. Required Directory Structure
        entries.add(TemplateFileEntry.directory("gradle/wrapper"));
        entries.add(TemplateFileEntry.directory("app/libs"));
        entries.add(TemplateFileEntry.directory("app/src/main/java/" + pkgDir));
        entries.add(TemplateFileEntry.directory("app/src/main/res/drawable"));
        entries.add(TemplateFileEntry.directory("app/src/main/res/layout"));
        entries.add(TemplateFileEntry.directory("app/src/main/res/mipmap-anydpi-v26"));
        entries.add(TemplateFileEntry.directory("app/src/main/res/values"));
        entries.add(TemplateFileEntry.directory("app/src/main/res/xml"));

        // 2. Root settings.gradle
        entries.add(TemplateFileEntry.file(
                "settings.gradle",
                "pluginManagement {\n"
                + "    repositories {\n"
                + "        google()\n"
                + "        mavenCentral()\n"
                + "        gradlePluginPortal()\n"
                + "    }\n"
                + "}\n"
                + "dependencyResolutionManagement {\n"
                + "    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)\n"
                + "    repositories {\n"
                + "        google()\n"
                + "        mavenCentral()\n"
                + "    }\n"
                + "}\n\n"
                + "rootProject.name = \"" + appName + "\"\n"
                + "include ':app'\n"
        ));

        // 3. Root build.gradle
        entries.add(TemplateFileEntry.file(
                "build.gradle",
                "// Top-level build file for " + appName + "\n"
                + "plugins {\n"
                + "    id 'com.android.application' version '9.1.1' apply false\n"
                + "}\n"
        ));

        // 4. gradle.properties
        entries.add(TemplateFileEntry.file(
                "gradle.properties",
                "org.gradle.daemon=false\n"
                + "org.gradle.parallel=false\n"
                + "org.gradle.jvmargs=-Xmx512m -Xms64m -XX:MaxMetaspaceSize=256m -Dfile.encoding=UTF-8\n"
                + "android.useAndroidX=true\n"
                + "android.nonTransitiveRClass=true\n"
        ));

        // 5. gradle/wrapper/gradle-wrapper.properties
        entries.add(TemplateFileEntry.file(
                "gradle/wrapper/gradle-wrapper.properties",
                "distributionBase=GRADLE_USER_HOME\n"
                + "distributionPath=wrapper/dists\n"
                + "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.3.1-bin.zip\n"
                + "zipStoreBase=GRADLE_USER_HOME\n"
                + "zipStorePath=wrapper/dists\n"
        ));

        // 6. .gitignore
        entries.add(TemplateFileEntry.file(
                ".gitignore",
                "*.iml\n"
                + ".gradle\n"
                + "/local.properties\n"
                + "/.idea/\n"
                + ".DS_Store\n"
                + "/build\n"
                + "/captures\n"
                + ".externalNativeBuild\n"
                + ".cxx\n"
        ));

        // 7. app/build.gradle
        entries.add(TemplateFileEntry.file(
                "app/build.gradle",
                "plugins {\n"
                + "    id 'com.android.application'\n"
                + "}\n\n"
                + "android {\n"
                + "    namespace '" + pkg + "'\n"
                + "    compileSdk " + targetSdk + "\n\n"
                + "    defaultConfig {\n"
                + "        applicationId \"" + pkg + "\"\n"
                + "        minSdk " + minSdk + "\n"
                + "        targetSdk " + targetSdk + "\n"
                + "        versionCode 1\n"
                + "        versionName \"1.0\"\n"
                + "    }\n\n"
                + "    buildTypes {\n"
                + "        debug {\n"
                + "            debuggable true\n"
                + "        }\n"
                + "        release {\n"
                + "            minifyEnabled false\n"
                + "            proguardFiles getDefaultProguardFile('proguard-android-optimize.txt'), 'proguard-rules.pro'\n"
                + "        }\n"
                + "    }\n\n"
                + "    compileOptions {\n"
                + "        sourceCompatibility JavaVersion.VERSION_11\n"
                + "        targetCompatibility JavaVersion.VERSION_11\n"
                + "    }\n"
                + "}\n\n"
                + "dependencies {\n"
                + "    implementation fileTree(dir: 'libs', include: ['*.jar'])\n"
                + "}\n"
        ));

        // 8. app/proguard-rules.pro
        entries.add(TemplateFileEntry.file(
                "app/proguard-rules.pro",
                "# Add project specific ProGuard rules here.\n"
                + "# Keep MainActivity entry point:\n"
                + "-keep public class " + pkg + ".MainActivity {\n"
                + "    public protected *;\n"
                + "}\n"
        ));

        // 9. app/src/main/AndroidManifest.xml
        entries.add(TemplateFileEntry.file(
                "app/src/main/AndroidManifest.xml",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n\n"
                + "    <application\n"
                + "        android:allowBackup=\"true\"\n"
                + "        android:icon=\"@mipmap/ic_launcher\"\n"
                + "        android:roundIcon=\"@mipmap/ic_launcher_round\"\n"
                + "        android:label=\"@string/app_name\"\n"
                + "        android:supportsRtl=\"true\"\n"
                + "        android:theme=\"@style/AppTheme\">\n\n"
                + "        <activity\n"
                + "            android:name=\".MainActivity\"\n"
                + "            android:exported=\"true\">\n"
                + "            <intent-filter>\n"
                + "                <action android:name=\"android.intent.action.MAIN\" />\n"
                + "                <category android:name=\"android.intent.category.LAUNCHER\" />\n"
                + "            </intent-filter>\n"
                + "        </activity>\n"
                + "    </application>\n\n"
                + "</manifest>\n"
        ));

        // 10. app/src/main/java/<package>/MainActivity.java (Hello World Java Activity)
        entries.add(TemplateFileEntry.file(
                "app/src/main/java/" + pkgDir + "/MainActivity.java",
                "package " + pkg + ";\n\n"
                + "import android.app.Activity;\n"
                + "import android.os.Bundle;\n"
                + "import android.widget.TextView;\n\n"
                + "public class MainActivity extends Activity {\n\n"
                + "    @Override\n"
                + "    protected void onCreate(Bundle savedInstanceState) {\n"
                + "        super.onCreate(savedInstanceState);\n"
                + "        setContentView(R.layout.activity_main);\n\n"
                + "        TextView greetingText = findViewById(R.id.greeting_text);\n"
                + "        if (greetingText != null) {\n"
                + "            greetingText.setText(getGreetingMessage());\n"
                + "        }\n"
                + "    }\n\n"
                + "    private String getGreetingMessage() {\n"
                + "        return \"Hello, World from " + appName + "!\";\n"
                + "    }\n"
                + "}\n"
        ));

        // 11. app/src/main/res/layout/activity_main.xml
        entries.add(TemplateFileEntry.file(
                "app/src/main/res/layout/activity_main.xml",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\"\n"
                + "    android:layout_width=\"match_parent\"\n"
                + "    android:layout_height=\"match_parent\"\n"
                + "    android:gravity=\"center\"\n"
                + "    android:orientation=\"vertical\"\n"
                + "    android:padding=\"24dp\"\n"
                + "    android:background=\"@color/bg_dark\">\n\n"
                + "    <TextView\n"
                + "        android:id=\"@+id/greeting_text\"\n"
                + "        android:layout_width=\"wrap_content\"\n"
                + "        android:layout_height=\"wrap_content\"\n"
                + "        android:text=\"@string/hello_world\"\n"
                + "        android:textColor=\"@color/text_primary\"\n"
                + "        android:textSize=\"20sp\" />\n\n"
                + "</LinearLayout>\n"
        ));

        // 12. app/src/main/res/values/strings.xml
        entries.add(TemplateFileEntry.file(
                "app/src/main/res/values/strings.xml",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<resources>\n"
                + "    <string name=\"app_name\">" + appName + "</string>\n"
                + "    <string name=\"hello_world\">Hello, World!</string>\n"
                + "</resources>\n"
        ));

        // 13. app/src/main/res/values/colors.xml
        entries.add(TemplateFileEntry.file(
                "app/src/main/res/values/colors.xml",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<resources>\n"
                + "    <color name=\"primary_purple\">#8B5CF6</color>\n"
                + "    <color name=\"primary_blue\">#3B82F6</color>\n"
                + "    <color name=\"accent_green\">#10B981</color>\n"
                + "    <color name=\"bg_dark\">#181A20</color>\n"
                + "    <color name=\"text_primary\">#ECEFF4</color>\n"
                + "</resources>\n"
        ));

        // 14. app/src/main/res/values/styles.xml
        entries.add(TemplateFileEntry.file(
                "app/src/main/res/values/styles.xml",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<resources>\n"
                + "    <style name=\"AppTheme\" parent=\"android:Theme.DeviceDefault.NoActionBar\">\n"
                + "        <item name=\"android:statusBarColor\">@color/bg_dark</item>\n"
                + "        <item name=\"android:windowBackground\">@color/bg_dark</item>\n"
                + "    </style>\n"
                + "</resources>\n"
        ));

        // 15. Default App Icon Vector Drawables & Adaptive Mipmap XMLs
        entries.add(TemplateFileEntry.file(
                "app/src/main/res/drawable/ic_launcher_background.xml",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\"\n"
                + "    android:width=\"108dp\"\n"
                + "    android:height=\"108dp\"\n"
                + "    android:viewportWidth=\"108\"\n"
                + "    android:viewportHeight=\"108\">\n"
                + "    <path\n"
                + "        android:fillColor=\"#181A20\"\n"
                + "        android:pathData=\"M0,0h108v108h-108z\" />\n"
                + "</vector>\n"
        ));

        entries.add(TemplateFileEntry.file(
                "app/src/main/res/drawable/ic_launcher_foreground.xml",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\"\n"
                + "    android:width=\"108dp\"\n"
                + "    android:height=\"108dp\"\n"
                + "    android:viewportWidth=\"108\"\n"
                + "    android:viewportHeight=\"108\">\n"
                + "    <path\n"
                + "        android:fillColor=\"#00000000\"\n"
                + "        android:strokeColor=\"#8B5CF6\"\n"
                + "        android:strokeWidth=\"4\"\n"
                + "        android:pathData=\"M36,34 L72,34 L72,74 L36,74 Z\" />\n"
                + "    <path\n"
                + "        android:fillColor=\"#10B981\"\n"
                + "        android:pathData=\"M48,46 L64,54 L48,62 Z\" />\n"
                + "</vector>\n"
        ));

        entries.add(TemplateFileEntry.file(
                "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<adaptive-icon xmlns:android=\"http://schemas.android.com/apk/res/android\">\n"
                + "    <background android:drawable=\"@drawable/ic_launcher_background\" />\n"
                + "    <foreground android:drawable=\"@drawable/ic_launcher_foreground\" />\n"
                + "</adaptive-icon>\n"
        ));

        entries.add(TemplateFileEntry.file(
                "app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                + "<adaptive-icon xmlns:android=\"http://schemas.android.com/apk/res/android\">\n"
                + "    <background android:drawable=\"@drawable/ic_launcher_background\" />\n"
                + "    <foreground android:drawable=\"@drawable/ic_launcher_foreground\" />\n"
                + "</adaptive-icon>\n"
        ));

        return Collections.unmodifiableList(entries);
    }

    public String getMainActivityPath(ProjectTemplateBlueprint blueprint) {
        return "app/src/main/java/" + blueprint.getPackageDirectoryPath() + "/MainActivity.java";
    }
}
