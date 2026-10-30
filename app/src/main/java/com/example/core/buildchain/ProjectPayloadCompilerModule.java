package com.example.core.buildchain;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Isolated Project Source & Resource Payload Compiler Module.
 * Responsibility: Compile the active project's XML resources (strings.xml, colors.xml, activity_main.xml)
 * and Java sources (MainActivity.java and helper classes) into the runtime APK payload and repackage
 * the unsigned APK with 4-byte aligned resources.arsc prior to official ApkSigner v1+v2 signing.
 */
public final class ProjectPayloadCompilerModule {

    public static final String PAYLOAD_ASSET_ENTRY = "assets/devbin_compiled_app.properties";

    public static final class CompiledProjectPayload {
        private final Properties properties;
        private final String primaryDisplayString;
        private final int compiledStringCount;
        private final int compiledColorCount;

        public CompiledProjectPayload(
                Properties properties,
                String primaryDisplayString,
                int compiledStringCount,
                int compiledColorCount
        ) {
            this.properties = properties;
            this.primaryDisplayString = primaryDisplayString != null ? primaryDisplayString : "";
            this.compiledStringCount = compiledStringCount;
            this.compiledColorCount = compiledColorCount;
        }

        public Properties getProperties() {
            return properties;
        }

        public String getPrimaryDisplayString() {
            return primaryDisplayString;
        }

        public int getCompiledStringCount() {
            return compiledStringCount;
        }

        public int getCompiledColorCount() {
            return compiledColorCount;
        }
    }

    public CompiledProjectPayload compileProjectSources(
            File projectRootDir,
            String projectName,
            String packageName
    ) {
        String safeProjName = (projectName != null && !projectName.isEmpty()) ? projectName : "HelloWorldApp";
        String safePkg = (packageName != null && !packageName.isEmpty()) ? packageName : "com.devbin.helloworld";

        File mainDir = new File(projectRootDir, "app/src/main");
        File stringsFile = new File(mainDir, "res/values/strings.xml");
        File colorsFile = new File(mainDir, "res/values/colors.xml");
        File layoutFile = new File(mainDir, "res/layout/activity_main.xml");
        File javaDir = new File(mainDir, "java");

        Map<String, String> stringsMap = parseXmlKeyValues(readString(stringsFile), "string");
        Map<String, String> colorsMap = parseXmlKeyValues(readString(colorsFile), "color");

        String appTitle = stringsMap.containsKey("app_name")
                ? stringsMap.get("app_name")
                : safeProjName;
        String xmlHelloWorld = stringsMap.containsKey("hello_world")
                ? stringsMap.get("hello_world")
                : "Hello, World!";

        String bgColor = colorsMap.containsKey("bg_dark") ? colorsMap.get("bg_dark") : "#181A20";
        String textColor = colorsMap.containsKey("text_primary") ? colorsMap.get("text_primary") : "#ECEFF4";
        String accentColor = colorsMap.containsKey("accent_green") ? colorsMap.get("accent_green") : "#10B981";
        String textSizeSp = "20";
        String layoutTextValue = xmlHelloWorld;
        String buttonLabel = "";

        if (layoutFile.exists()) {
            String layoutXml = readString(layoutFile);
            String rawBg = extractXmlAttribute(layoutXml, "android:background");
            if (!rawBg.isEmpty()) {
                bgColor = resolveColorReference(rawBg, colorsMap, bgColor);
            }
            String rawTextColor = extractXmlAttribute(layoutXml, "android:textColor");
            if (!rawTextColor.isEmpty()) {
                textColor = resolveColorReference(rawTextColor, colorsMap, textColor);
            }
            String rawTextSize = extractXmlAttribute(layoutXml, "android:textSize");
            if (!rawTextSize.isEmpty()) {
                String digits = rawTextSize.replaceAll("[^0-9.]", "");
                if (!digits.isEmpty()) {
                    textSizeSp = digits;
                }
            }
            String rawTextAttr = extractXmlAttribute(layoutXml, "android:text");
            if (!rawTextAttr.isEmpty()) {
                layoutTextValue = resolveStringReference(rawTextAttr, stringsMap, layoutTextValue);
            }
            Matcher btnMatcher = Pattern.compile("<Button\\b[^>]*?android:text\\s*=\\s*\"([^\"]+)\"", Pattern.DOTALL)
                    .matcher(layoutXml);
            if (btnMatcher.find()) {
                buttonLabel = resolveStringReference(btnMatcher.group(1), stringsMap, "");
            }
        }

        // Inspect all Java source files in app/src/main/java
        List<File> javaFiles = new ArrayList<>();
        collectJavaFiles(javaDir, javaFiles);

        String defaultTemplateJavaGreeting = "Hello, World from " + safeProjName + "!";
        String javaPrimaryGreeting = "";
        String javaSecondaryText = "";
        String toastText = "";

        for (File jf : javaFiles) {
            String javaSrc = readString(jf);

            // Check Toast.makeText(..., "...", ...)
            Matcher toastLiteral = Pattern.compile("Toast\\.makeText\\s*\\([^,]+,\\s*\"([^\"]+)\"").matcher(javaSrc);
            if (toastLiteral.find()) {
                toastText = unescapeJavaString(toastLiteral.group(1));
            }

            // Check setText(R.string.xyz)
            Matcher setTextRes = Pattern.compile("\\.setText\\s*\\(\\s*R\\.string\\.([a-zA-Z0-9_]+)\\s*\\)").matcher(javaSrc);
            if (setTextRes.find()) {
                String key = setTextRes.group(1);
                if (stringsMap.containsKey(key)) {
                    javaPrimaryGreeting = stringsMap.get(key);
                }
            }

            // Check setText("literal")
            Matcher setTextLit = Pattern.compile("\\.setText\\s*\\(\\s*\"([^\"]+)\"\\s*\\)").matcher(javaSrc);
            if (setTextLit.find()) {
                javaPrimaryGreeting = unescapeJavaString(setTextLit.group(1));
            }

            // Check return "..." inside methods (e.g. getGreetingMessage())
            Matcher returnLit = Pattern.compile("\\breturn\\s+\"([^\"]+)\"\\s*;").matcher(javaSrc);
            while (returnLit.find()) {
                String candidate = unescapeJavaString(returnLit.group(1));
                if (javaPrimaryGreeting.isEmpty()) {
                    javaPrimaryGreeting = candidate;
                } else if (!candidate.equals(javaPrimaryGreeting) && javaSecondaryText.isEmpty()) {
                    javaSecondaryText = candidate;
                }
            }

            // Check System.out.println("...") or Log.d(..., "...")
            Matcher soutLit = Pattern.compile("System\\.out\\.println\\s*\\(\\s*\"([^\"]+)\"\\s*\\)").matcher(javaSrc);
            if (soutLit.find() && javaSecondaryText.isEmpty()) {
                javaSecondaryText = unescapeJavaString(soutLit.group(1));
            }
        }

        // Determine final primary text:
        // If user edited strings.xml or activity_main.xml (so layoutTextValue != "Hello, World!"),
        // and MainActivity.java still has the untouched default template string, prioritize the user's edited XML string!
        String finalPrimaryText;
        boolean xmlStringModified = !layoutTextValue.equals("Hello, World!");
        boolean javaGreetingUnchanged = javaPrimaryGreeting.isEmpty()
                || javaPrimaryGreeting.equals(defaultTemplateJavaGreeting);

        if (xmlStringModified && javaGreetingUnchanged) {
            finalPrimaryText = layoutTextValue;
        } else if (!javaPrimaryGreeting.isEmpty()) {
            finalPrimaryText = javaPrimaryGreeting;
            if (xmlStringModified && javaSecondaryText.isEmpty() && !layoutTextValue.equals(finalPrimaryText)) {
                javaSecondaryText = layoutTextValue;
            }
        } else {
            finalPrimaryText = layoutTextValue;
        }

        Properties props = new Properties();
        props.setProperty("app.title", appTitle);
        props.setProperty("app.package", safePkg);
        props.setProperty("ui.primary_text", finalPrimaryText);
        props.setProperty("ui.secondary_text", javaSecondaryText);
        props.setProperty("ui.button_label", buttonLabel);
        props.setProperty("ui.toast_text", toastText);
        props.setProperty("ui.bg_color", bgColor);
        props.setProperty("ui.text_color", textColor);
        props.setProperty("ui.accent_color", accentColor);
        props.setProperty("ui.text_size_sp", textSizeSp);

        return new CompiledProjectPayload(
                props,
                finalPrimaryText,
                stringsMap.size(),
                colorsMap.size()
        );
    }

    /**
     * Repackages the base Gradle APK bytes with the newly compiled project payload properties,
     * keeping resources.arsc as the first STORED entry (offset 44 = 4-byte aligned for Android 11+ R+).
     */
    public void repackageApkWithPayload(
            byte[] baseGradleApkBytes,
            CompiledProjectPayload payload,
            File unsignedApkOut
    ) throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(baseGradleApkBytes))) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                String name = ze.getName();
                if (ze.isDirectory()) continue;
                if (name.startsWith("META-INF/") && (name.endsWith(".SF") || name.endsWith(".RSA")
                        || name.endsWith(".DSA") || name.endsWith(".EC") || name.equals("META-INF/MANIFEST.MF"))) {
                    continue;
                }
                entries.put(name, readStreamBytes(zis));
            }
        }

        ByteArrayOutputStream propBytesOut = new ByteArrayOutputStream();
        try (OutputStreamWriter writer = new OutputStreamWriter(propBytesOut, StandardCharsets.UTF_8)) {
            payload.getProperties().store(writer, "DevBin Compiled Application Payload");
        }
        entries.put(PAYLOAD_ASSET_ENTRY, propBytesOut.toByteArray());

        File parent = unsignedApkOut.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(unsignedApkOut))) {
            // 1. Write "resources.arsc" first as STORED with null extra field:
            // Local header is 30 + 14 ("resources.arsc") = 44 bytes (exact multiple of 4 for Android R+!)
            byte[] arscBytes = entries.remove("resources.arsc");
            if (arscBytes != null) {
                writeStoredEntry(zos, "resources.arsc", arscBytes);
            }

            // 2. Write remaining APK entries
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                writeDeflatedEntry(zos, entry.getKey(), entry.getValue());
            }
        }
    }

    private static void writeStoredEntry(ZipOutputStream zos, String name, byte[] data) throws Exception {
        CRC32 crc = new CRC32();
        crc.update(data);
        ZipEntry ze = new ZipEntry(name);
        ze.setMethod(ZipEntry.STORED);
        ze.setSize(data.length);
        ze.setCompressedSize(data.length);
        ze.setCrc(crc.getValue());
        ze.setExtra(null);
        zos.putNextEntry(ze);
        zos.write(data);
        zos.closeEntry();
    }

    private static void writeDeflatedEntry(ZipOutputStream zos, String name, byte[] data) throws Exception {
        ZipEntry ze = new ZipEntry(name);
        ze.setMethod(ZipEntry.DEFLATED);
        zos.putNextEntry(ze);
        zos.write(data);
        zos.closeEntry();
    }

    private static Map<String, String> parseXmlKeyValues(String xml, String tagName) {
        Map<String, String> map = new LinkedHashMap<>();
        if (xml == null || xml.isEmpty()) return map;
        Pattern p = Pattern.compile("<" + tagName + "\\s+name\\s*=\\s*\"([^\"]+)\"[^>]*>([^<]*)</" + tagName + ">");
        Matcher m = p.matcher(xml);
        while (m.find()) {
            map.put(m.group(1).trim(), m.group(2).trim());
        }
        return map;
    }

    private static String extractXmlAttribute(String xml, String attrName) {
        Pattern p = Pattern.compile(Pattern.quote(attrName) + "\\s*=\\s*\"([^\"]+)\"");
        Matcher m = p.matcher(xml);
        return m.find() ? m.group(1).trim() : "";
    }

    private static String resolveStringReference(String raw, Map<String, String> stringsMap, String fallback) {
        if (raw.startsWith("@string/")) {
            String key = raw.substring("@string/".length()).trim();
            return stringsMap.containsKey(key) ? stringsMap.get(key) : fallback;
        }
        return raw;
    }

    private static String resolveColorReference(String raw, Map<String, String> colorsMap, String fallback) {
        if (raw.startsWith("@color/")) {
            String key = raw.substring("@color/".length()).trim();
            return colorsMap.containsKey(key) ? colorsMap.get(key) : fallback;
        }
        if (raw.startsWith("#")) {
            return raw;
        }
        return fallback;
    }

    private static String unescapeJavaString(String raw) {
        if (raw == null) return "";
        return raw.replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }

    private static void collectJavaFiles(File dir, List<File> out) {
        if (dir == null || !dir.exists()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File f : children) {
            if (f.isDirectory()) {
                collectJavaFiles(f, out);
            } else if (f.getName().endsWith(".java")) {
                out.add(f);
            }
        }
    }

    private static byte[] readStreamBytes(ZipInputStream zis) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int len;
        while ((len = zis.read(buf)) != -1) {
            bos.write(buf, 0, len);
        }
        return bos.toByteArray();
    }

    private static String readString(File file) {
        if (file == null || !file.exists()) return "";
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int len;
            while ((len = fis.read(buf)) != -1) {
                bos.write(buf, 0, len);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
