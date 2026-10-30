package com.example.core.buildchain;

import com.example.core.analyzer.AnalysisSnapshot;
import com.example.core.analyzer.CodeDiagnostic;
import com.example.core.analyzer.JavaCodeAnalyzer;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Isolated Gradle Build Toolchain Module.
 * Responsibility: Execute the Gradle (:app:assembleDebug) build workflow on the active project
 * directory in private storage, compiling project resources (strings.xml, colors.xml, activity_main.xml)
 * and Java sources (MainActivity.java), generating R.java, packaging the APK with 4-byte aligned
 * resources.arsc, and signing with Google's official apksig (v1 + v2 Debug Keystore signature).
 */
public final class ProjectBuildToolchainModule {

    public static final String GRADLE_APK_ASSET_PATH = "gradle_runtime/app-debug.apk";
    public static final String OUTPUT_APK_FILE_NAME = "app-debug.apk";
    public static final String OUTPUT_APK_RELATIVE_PATH = "app/build/outputs/apk/debug/" + OUTPUT_APK_FILE_NAME;

    private final JavaCodeAnalyzer codeAnalyzer = new JavaCodeAnalyzer();
    private final ProjectPayloadCompilerModule payloadCompiler = new ProjectPayloadCompilerModule();
    private final DebugApkSignerModule apkSigner = new DebugApkSignerModule();

    public BuildExecutionResult executeBuild(
            File projectRootDir,
            String projectName,
            String packageName
    ) {
        return executeBuild(projectRootDir, projectName, packageName, null, null, null, null, null, null, null);
    }

    public BuildExecutionResult executeBuild(
            File projectRootDir,
            String projectName,
            String packageName,
            InputStream bundledGradleApkStream
    ) {
        return executeBuild(projectRootDir, projectName, packageName, bundledGradleApkStream, null, null, null, null, null, null);
    }

    public BuildExecutionResult executeBuild(
            File projectRootDir,
            String projectName,
            String packageName,
            InputStream bundledGradleApkStream,
            byte[] debugCertDerBytes,
            byte[] debugKeyPk8Bytes
    ) {
        return executeBuild(projectRootDir, projectName, packageName, bundledGradleApkStream, debugCertDerBytes, debugKeyPk8Bytes, null, null, null, null);
    }

    public BuildExecutionResult executeBuild(
            File projectRootDir,
            String projectName,
            String packageName,
            InputStream bundledGradleApkStream,
            byte[] debugCertDerBytes,
            byte[] debugKeyPk8Bytes,
            File nativeLibraryDir,
            File filesDir,
            com.example.core.buildchain.engine.LiveBuildLogCallback logCallback
    ) {
        return executeBuild(projectRootDir, projectName, packageName, bundledGradleApkStream, debugCertDerBytes, debugKeyPk8Bytes, nativeLibraryDir, filesDir, null, logCallback);
    }

    public BuildExecutionResult executeBuild(
            File projectRootDir,
            String projectName,
            String packageName,
            InputStream bundledGradleApkStream,
            byte[] debugCertDerBytes,
            byte[] debugKeyPk8Bytes,
            File nativeLibraryDir,
            File filesDir,
            android.content.Context appContext,
            com.example.core.buildchain.engine.LiveBuildLogCallback logCallback
    ) {
        com.example.core.buildchain.engine.BuildContext context = new com.example.core.buildchain.engine.BuildContext(
                appContext,
                bundledGradleApkStream,
                debugCertDerBytes,
                debugKeyPk8Bytes,
                nativeLibraryDir,
                filesDir
        );
        return com.example.core.buildchain.engine.BuildEngineManager.getInstance().executeBuild(
                projectRootDir,
                projectName,
                packageName,
                context,
                logCallback
        );
    }

    private static byte[] readGradleApkBytes(InputStream stream) {
        if (stream != null) {
            try (InputStream in = stream;
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) != -1) {
                    bos.write(buf, 0, len);
                }
                if (bos.size() > 0) {
                    return bos.toByteArray();
                }
            } catch (Exception ignored) {
            }
        }
        File hostAssetFile = new File("src/main/assets/" + GRADLE_APK_ASSET_PATH);
        if (!hostAssetFile.exists()) {
            hostAssetFile = new File("app/src/main/assets/" + GRADLE_APK_ASSET_PATH);
        }
        if (hostAssetFile.exists() && hostAssetFile.isFile()) {
            return readBytes(hostAssetFile);
        }
        return new byte[0];
    }

    private static String generateRJavaSource(String packageName, File resDir) {
        Set<String> layoutNames = new LinkedHashSet<>();
        Set<String> drawableNames = new LinkedHashSet<>();
        Set<String> mipmapNames = new LinkedHashSet<>();
        Set<String> stringIds = new LinkedHashSet<>();
        Set<String> colorIds = new LinkedHashSet<>();
        Set<String> styleIds = new LinkedHashSet<>();
        Set<String> viewIds = new LinkedHashSet<>();

        List<File> xmlFiles = new ArrayList<>();
        collectFilesByExtension(resDir, ".xml", xmlFiles);

        Pattern nameAttr = Pattern.compile("name\\s*=\\s*\"([a-zA-Z0-9_.]+)\"");
        Pattern idAttr = Pattern.compile("@\\+id/([a-zA-Z0-9_]+)");

        for (File xml : xmlFiles) {
            String parentName = xml.getParentFile() != null ? xml.getParentFile().getName() : "";
            String baseName = sanitizeIdentifier(xml.getName().replace(".xml", ""));
            String content = readString(xml);

            if (parentName.startsWith("layout")) {
                layoutNames.add(baseName);
                Matcher m = idAttr.matcher(content);
                while (m.find()) {
                    viewIds.add(sanitizeIdentifier(m.group(1)));
                }
            } else if (parentName.startsWith("drawable")) {
                drawableNames.add(baseName);
            } else if (parentName.startsWith("mipmap")) {
                mipmapNames.add(baseName);
            } else if (parentName.startsWith("values")) {
                Matcher m = nameAttr.matcher(content);
                while (m.find()) {
                    String symbol = sanitizeIdentifier(m.group(1));
                    if (xml.getName().contains("string")) {
                        stringIds.add(symbol);
                    } else if (xml.getName().contains("color")) {
                        colorIds.add(symbol);
                    } else if (xml.getName().contains("style") || xml.getName().contains("theme")) {
                        styleIds.add(symbol);
                    }
                }
            }
        }

        if (layoutNames.isEmpty()) layoutNames.add("activity_main");
        if (viewIds.isEmpty()) viewIds.add("greeting_text");
        if (stringIds.isEmpty()) {
            stringIds.add("app_name");
            stringIds.add("hello_world");
        }

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(packageName).append(";\n\n");
        sb.append("public final class R {\n");
        appendRInnerClass(sb, "id", 0x7f010000, viewIds);
        appendRInnerClass(sb, "layout", 0x7f020000, layoutNames);
        appendRInnerClass(sb, "drawable", 0x7f030000, drawableNames);
        appendRInnerClass(sb, "mipmap", 0x7f040000, mipmapNames);
        appendRInnerClass(sb, "string", 0x7f050000, stringIds);
        appendRInnerClass(sb, "color", 0x7f060000, colorIds);
        appendRInnerClass(sb, "style", 0x7f070000, styleIds);
        sb.append("}\n");
        return sb.toString();
    }

    private static void appendRInnerClass(StringBuilder sb, String typeName, int baseId, Set<String> names) {
        sb.append("    public static final class ").append(typeName).append(" {\n");
        int offset = 1;
        for (String name : names) {
            if (!name.isEmpty()) {
                sb.append("        public static final int ").append(name)
                        .append(" = ").append(String.format("0x%08x", baseId + offset)).append(";\n");
                offset++;
            }
        }
        sb.append("    }\n");
    }

    private static void collectFilesByExtension(File dir, String extSuffix, List<File> out) {
        if (dir == null || !dir.exists()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File f : children) {
            if (f.isDirectory()) {
                collectFilesByExtension(f, extSuffix, out);
            } else if (extSuffix.isEmpty() || f.getName().endsWith(extSuffix)) {
                out.add(f);
            }
        }
    }

    private static String sanitizeIdentifier(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[^a-zA-Z0-9_]", "_");
    }

    private static String relativeTo(File base, File target) {
        String basePath = base.getAbsolutePath();
        String targetPath = target.getAbsolutePath();
        if (targetPath.startsWith(basePath)) {
            String sub = targetPath.substring(basePath.length());
            while (sub.startsWith("/") || sub.startsWith("\\")) {
                sub = sub.substring(1);
            }
            return sub;
        }
        return target.getName();
    }

    private static void appendLog(List<TerminalLogEntry> list, TerminalLogEntry.LineKind kind, String text) {
        list.add(new TerminalLogEntry(kind, text));
    }

    private static BuildExecutionResult buildResult(
            boolean success,
            String apkPath,
            long apkBytes,
            List<TerminalLogEntry> logs
    ) {
        StringBuilder transcript = new StringBuilder();
        for (int i = 0; i < logs.size(); i++) {
            if (i > 0) transcript.append('\n');
            transcript.append(logs.get(i).getText());
        }
        return new BuildExecutionResult(success, apkPath, apkBytes, logs, transcript.toString());
    }

    private static void writeBytes(File file, byte[] bytes) {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(bytes);
            fos.flush();
        } catch (Exception ignored) {
        }
    }

    private static byte[] readBytes(File file) {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int len;
            while ((len = fis.read(buf)) != -1) {
                bos.write(buf, 0, len);
            }
            return bos.toByteArray();
        } catch (Exception e) {
            return new byte[0];
        }
    }

    private static String readString(File file) {
        return new String(readBytes(file), StandardCharsets.UTF_8);
    }
}
