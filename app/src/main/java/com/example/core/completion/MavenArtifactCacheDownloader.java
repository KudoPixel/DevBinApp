package com.example.core.completion;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Background Maven Artifact (.jar / .aar) & POM Transitive Downloader for Code Completion.
 *
 * Responsibility:
 * When the user adds a library in the Dependencies panel (or opens a project with dependencies in
 * app/build.gradle), download the library's binary archive (.jar / .aar, plus -jvm / -android
 * multiplatform artifacts and direct POM sub-artifacts) in the background into
 * <filesDir>/dependency-cache/<group>/<artifact>/<version>/ so that {@link BytecodeClassFileExtractor}
 * and {@link LibrarySymbolIndexModule} can immediately index 100% of the library's real classes,
 * methods, and fields without waiting for a Gradle build.
 */
public final class MavenArtifactCacheDownloader {

    private static final String GOOGLE_MAVEN_BASE = "https://dl.google.com/android/maven2";
    private static final String MAVEN_CENTRAL_BASE = "https://repo1.maven.org/maven2";
    private static final String GRADLE_PORTAL_BASE = "https://plugins.gradle.org/m2";

    private static final Pattern PACKAGING_PATTERN = Pattern.compile(
            "<packaging>\\s*([a-zA-Z0-9._-]+)\\s*</packaging>"
    );
    private static final Pattern DEP_MGMT_PATTERN = Pattern.compile(
            "(?s)<dependencyManagement>.*?</dependencyManagement>"
    );
    private static final Pattern DEPENDENCY_BLOCK_PATTERN = Pattern.compile(
            "(?s)<dependency>(.*?)</dependency>"
    );
    private static final Pattern GROUP_ID_PATTERN = Pattern.compile(
            "<groupId>\\s*([^<\\s]+)\\s*</groupId>"
    );
    private static final Pattern ARTIFACT_ID_PATTERN = Pattern.compile(
            "<artifactId>\\s*([^<\\s]+)\\s*</artifactId>"
    );
    private static final Pattern VERSION_PATTERN = Pattern.compile(
            "<version>\\s*([^<\\s]+)\\s*</version>"
    );
    private static final Pattern SCOPE_PATTERN = Pattern.compile(
            "<scope>\\s*([^<\\s]+)\\s*</scope>"
    );
    private static final Pattern OPTIONAL_PATTERN = Pattern.compile(
            "<optional>\\s*true\\s*</optional>"
    );

    private static final MavenArtifactCacheDownloader INSTANCE = new MavenArtifactCacheDownloader();
    private final Set<String> inFlightCoordinates = ConcurrentHashMap.newKeySet();

    public static MavenArtifactCacheDownloader getInstance() {
        return INSTANCE;
    }

    private MavenArtifactCacheDownloader() {
    }

    public static File getDependencyCacheRoot(File appFilesDir) {
        return new File(appFilesDir, "dependency-cache");
    }

    public static File getModuleCacheDir(File appFilesDir, String group, String artifact) {
        return new File(new File(getDependencyCacheRoot(appFilesDir), group), artifact);
    }

    /**
     * Ensures the binary .jar/.aar archive(s) for `group:artifact:version` are downloaded
     * into `<appFilesDir>/dependency-cache/<group>/<artifact>/<version>/`.
     * Returns the list of downloaded/cached archive files.
     */
    public List<File> ensureArtifactCached(File appFilesDir, String coordinate) {
        if (appFilesDir == null || coordinate == null || coordinate.isEmpty()) {
            return Collections.emptyList();
        }
        String[] parts = coordinate.trim().split(":");
        if (parts.length < 3) {
            return Collections.emptyList();
        }
        String group = parts[0].trim();
        String artifact = parts[1].trim();
        String version = parts[2].trim();
        if (group.isEmpty() || artifact.isEmpty() || version.isEmpty()) {
            return Collections.emptyList();
        }

        File versionDir = new File(getModuleCacheDir(appFilesDir, group, artifact), version);
        List<File> existing = listValidArchives(versionDir);
        if (!existing.isEmpty()) {
            return existing;
        }

        String lockKey = group + ":" + artifact + ":" + version;
        if (!inFlightCoordinates.add(lockKey)) {
            return existing;
        }

        try {
            if (!versionDir.exists()) {
                versionDir.mkdirs();
            }
            List<String> repoBases = getRepoSearchOrder(group);

            // 1. Fetch POM to inspect packaging and direct compile/runtime sub-dependencies
            String pomXml = fetchPomXml(repoBases, group, artifact, version);
            String packaging = parsePackaging(pomXml);

            // 2. Download primary artifact (.aar or .jar)
            File primaryArchive = downloadArchiveForArtifact(
                    repoBases,
                    group,
                    artifact,
                    version,
                    packaging,
                    versionDir
            );

            // 3. If primary archive is missing or is a tiny Kotlin Multiplatform stub (< 2 KB),
            //    probe <artifact>-jvm and <artifact>-android variants
            if (primaryArchive == null || primaryArchive.length() < 2048) {
                File jvmArchive = downloadArchiveForArtifact(
                        repoBases,
                        group,
                        artifact + "-jvm",
                        version,
                        "jar",
                        versionDir
                );
                if (jvmArchive == null) {
                    downloadArchiveForArtifact(
                            repoBases,
                            group,
                            artifact + "-android",
                            version,
                            "aar",
                            versionDir
                    );
                }
            }

            // 4. Parse direct POM dependencies (up to 4 important companion artifacts, e.g., okio, appcompat-resources, core)
            if (pomXml != null && !pomXml.isEmpty()) {
                List<String[]> directDeps = parseDirectPomDependencies(pomXml, group, version);
                int downloadedDeps = 0;
                for (String[] dep : directDeps) {
                    if (downloadedDeps >= 4) break;
                    String depGroup = dep[0];
                    String depArtifact = dep[1];
                    String depVersion = dep[2];
                    List<String> depRepos = getRepoSearchOrder(depGroup);
                    File depFile = downloadArchiveForArtifact(
                            depRepos,
                            depGroup,
                            depArtifact,
                            depVersion,
                            "",
                            versionDir
                    );
                    if (depFile != null && depFile.length() < 2048) {
                        File depJvm = downloadArchiveForArtifact(
                                depRepos,
                                depGroup,
                                depArtifact + "-jvm",
                                depVersion,
                                "jar",
                                versionDir
                        );
                        if (depJvm == null) {
                            downloadArchiveForArtifact(
                                    depRepos,
                                    depGroup,
                                    depArtifact + "-android",
                                    depVersion,
                                    "aar",
                                    versionDir
                            );
                        }
                    }
                    if (depFile != null) {
                        downloadedDeps++;
                    }
                }
            }

            return listValidArchives(versionDir);
        } finally {
            inFlightCoordinates.remove(lockKey);
        }
    }

    private static List<File> listValidArchives(File dir) {
        if (dir == null || !dir.isDirectory()) {
            return Collections.emptyList();
        }
        File[] children = dir.listFiles();
        if (children == null || children.length == 0) {
            return Collections.emptyList();
        }
        List<File> archives = new ArrayList<>();
        for (File f : children) {
            if (f.isFile() && f.length() >= 1024) {
                String lower = f.getName().toLowerCase();
                if (lower.endsWith(".jar") || lower.endsWith(".aar")) {
                    archives.add(f);
                }
            }
        }
        return archives;
    }

    private static List<String> getRepoSearchOrder(String group) {
        List<String> repos = new ArrayList<>(3);
        if (group.startsWith("androidx.")
                || group.startsWith("com.google.android.")
                || group.startsWith("com.android.")) {
            repos.add(GOOGLE_MAVEN_BASE);
            repos.add(MAVEN_CENTRAL_BASE);
        } else {
            repos.add(MAVEN_CENTRAL_BASE);
            repos.add(GOOGLE_MAVEN_BASE);
            repos.add(GRADLE_PORTAL_BASE);
        }
        return repos;
    }

    private static String fetchPomXml(List<String> repoBases, String group, String artifact, String version) {
        String groupPath = group.replace('.', '/');
        String relPath = groupPath + "/" + artifact + "/" + version + "/" + artifact + "-" + version + ".pom";
        for (String base : repoBases) {
            String url = base + "/" + relPath;
            byte[] bytes = downloadBytes(url, 6000, 512 * 1024);
            if (bytes != null && bytes.length > 0) {
                return new String(bytes, StandardCharsets.UTF_8);
            }
        }
        return "";
    }

    private static String parsePackaging(String pomXml) {
        if (pomXml == null || pomXml.isEmpty()) {
            return "";
        }
        // Strip <dependencyManagement> and <dependencies> before checking top-level <packaging>
        String headerSlice = pomXml;
        int depsIdx = headerSlice.indexOf("<dependencies>");
        if (depsIdx > 0) {
            headerSlice = headerSlice.substring(0, depsIdx);
        }
        Matcher m = PACKAGING_PATTERN.matcher(headerSlice);
        if (m.find()) {
            return m.group(1).trim().toLowerCase();
        }
        return "";
    }

    private static File downloadArchiveForArtifact(
            List<String> repoBases,
            String group,
            String artifact,
            String version,
            String packagingHint,
            File targetDir
    ) {
        String groupPath = group.replace('.', '/');
        String[] extensions;
        if ("aar".equals(packagingHint)) {
            extensions = new String[]{".aar", ".jar"};
        } else if ("jar".equals(packagingHint) || "bundle".equals(packagingHint)) {
            extensions = new String[]{".jar", ".aar"};
        } else if (group.startsWith("androidx.") || group.startsWith("com.google.android.")) {
            extensions = new String[]{".aar", ".jar"};
        } else {
            extensions = new String[]{".jar", ".aar"};
        }

        for (String ext : extensions) {
            String fileName = artifact + "-" + version + ext;
            File outFile = new File(targetDir, fileName);
            if (outFile.isFile() && outFile.length() > 512) {
                return outFile;
            }
            String relUrl = groupPath + "/" + artifact + "/" + version + "/" + fileName;
            for (String base : repoBases) {
                if (downloadToFile(base + "/" + relUrl, outFile, 12000)) {
                    return outFile;
                }
            }
        }
        return null;
    }

    private static List<String[]> parseDirectPomDependencies(
            String pomXml,
            String parentGroup,
            String parentVersion
    ) {
        String withoutMgmt = DEP_MGMT_PATTERN.matcher(pomXml).replaceAll("");
        List<String[]> results = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        Matcher blockMatcher = DEPENDENCY_BLOCK_PATTERN.matcher(withoutMgmt);
        while (blockMatcher.find()) {
            String block = blockMatcher.group(1);
            if (block == null) continue;
            if (OPTIONAL_PATTERN.matcher(block).find()) {
                continue;
            }
            String scope = extractFirstTag(SCOPE_PATTERN, block);
            if (!scope.isEmpty() && !"compile".equals(scope) && !"runtime".equals(scope)) {
                continue;
            }
            String g = extractFirstTag(GROUP_ID_PATTERN, block);
            String a = extractFirstTag(ARTIFACT_ID_PATTERN, block);
            String v = extractFirstTag(VERSION_PATTERN, block);
            if ("${project.groupId}".equals(g)) g = parentGroup;
            if ("${project.version}".equals(v)) v = parentVersion;
            if (v.startsWith("[") && v.endsWith("]")) {
                v = v.substring(1, v.length() - 1).split(",")[0].trim();
            }
            if (g.isEmpty() || a.isEmpty() || v.isEmpty() || v.contains("$")) {
                continue;
            }
            // Skip Kotlin stdlib / annotations metadata noise to keep indexing fast and focused on API classes
            if (g.equals("org.jetbrains.kotlin") || g.equals("org.jetbrains") || a.contains("annotations")) {
                continue;
            }
            String key = g + ":" + a;
            if (seen.add(key)) {
                results.add(new String[]{g, a, v});
            }
        }
        return results;
    }

    private static String extractFirstTag(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        return m.find() && m.group(1) != null ? m.group(1).trim() : "";
    }

    private static byte[] downloadBytes(String urlStr, int timeoutMs, int maxBytes) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            if (conn.getResponseCode() != 200) {
                return null;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream(4096);
            try (InputStream in = new BufferedInputStream(conn.getInputStream())) {
                byte[] buf = new byte[4096];
                int read;
                while ((read = in.read(buf)) != -1) {
                    if (bos.size() + read > maxBytes) {
                        break;
                    }
                    bos.write(buf, 0, read);
                }
            }
            return bos.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static boolean downloadToFile(String urlStr, File destFile, int timeoutMs) {
        HttpURLConnection conn = null;
        File tempFile = new File(destFile.getParentFile(), destFile.getName() + ".part");
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            if (conn.getResponseCode() != 200) {
                return false;
            }
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream fos = new FileOutputStream(tempFile)) {
                byte[] buf = new byte[8192];
                int read;
                while ((read = in.read(buf)) != -1) {
                    fos.write(buf, 0, read);
                }
                fos.flush();
            }
            if (tempFile.length() > 256) {
                if (destFile.exists()) {
                    destFile.delete();
                }
                return tempFile.renameTo(destFile);
            }
            tempFile.delete();
            return false;
        } catch (Exception e) {
            if (tempFile.exists()) {
                tempFile.delete();
            }
            return false;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
