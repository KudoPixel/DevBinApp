package com.example.core.dependencies;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Isolated Maven Repository Catalog & Query Module.
 * Responsibility: Query official remote repository indexes (Google Maven master-index.xml /
 * group-index.xml & Maven Central / Gradle Portal REST APIs) with zero hardcoded libraries.
 */
public final class MavenRepositoryCatalogModule {

    private static final Pattern GOOGLE_MASTER_GROUP_PATTERN =
            Pattern.compile("<([a-zA-Z0-9._-]+)\\s*/>");
    private static final Pattern GOOGLE_GROUP_ARTIFACT_PATTERN =
            Pattern.compile("<([a-zA-Z0-9._-]+)\\s+versions=\"([^\"]+)\"");
    private static final Pattern MAVEN_CENTRAL_DOC_PATTERN = Pattern.compile(
            "\"g\"\\s*:\\s*\"([^\"]+)\"[^}]*?\"a\"\\s*:\\s*\"([^\"]+)\"[^}]*?\"latestVersion\"\\s*:\\s*\"([^\"]+)\""
    );

    private final Map<MavenRepositorySource, List<DependencyArtifactItem>> cachedRepoItems =
            new ConcurrentHashMap<>();
    private volatile List<String> cachedGoogleMasterGroups = null;

    public MavenRepositoryCatalogModule() {
    }

    public List<DependencyArtifactItem> getCatalogForRepository(
            MavenRepositorySource repository,
            String searchQuery
    ) {
        MavenRepositorySource repo = repository != null ? repository : MavenRepositorySource.GOOGLE_MAVEN;
        List<DependencyArtifactItem> cached = cachedRepoItems.get(repo);
        if (cached == null || cached.isEmpty()) {
            return Collections.emptyList();
        }
        String filter = searchQuery != null ? searchQuery.trim().toLowerCase(Locale.US) : "";
        if (filter.isEmpty()) {
            return cached;
        }
        List<DependencyArtifactItem> result = new ArrayList<>();
        for (DependencyArtifactItem item : cached) {
            if (item.getDisplayName().toLowerCase(Locale.US).contains(filter)
                    || item.getArtifactId().toLowerCase(Locale.US).contains(filter)
                    || item.getGroupId().toLowerCase(Locale.US).contains(filter)) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * Queries the official remote repository index (Google Maven master-index/group-index.xml
     * or Maven Central / Gradle Portal JSON search).
     */
    public List<DependencyArtifactItem> queryRepositoryWithRemoteIndex(
            MavenRepositorySource repository,
            String searchQuery
    ) {
        MavenRepositorySource repo = repository != null ? repository : MavenRepositorySource.GOOGLE_MAVEN;
        String q = searchQuery != null ? searchQuery.trim() : "";

        if (q.isEmpty()) {
            List<DependencyArtifactItem> existing = cachedRepoItems.get(repo);
            if (existing != null && !existing.isEmpty()) {
                return existing;
            }
        }

        List<DependencyArtifactItem> remoteItems;
        if (repo == MavenRepositorySource.GOOGLE_MAVEN) {
            remoteItems = fetchFromGoogleMaven(q);
        } else {
            remoteItems = fetchFromMavenCentralSearch(q, repo);
        }

        Map<String, DependencyArtifactItem> unique = new LinkedHashMap<>();
        for (DependencyArtifactItem item : remoteItems) {
            unique.put(item.getModuleKey(), item);
        }
        List<DependencyArtifactItem> result = Collections.unmodifiableList(new ArrayList<>(unique.values()));
        if (q.isEmpty() && !result.isEmpty()) {
            cachedRepoItems.put(repo, result);
        }
        return result;
    }

    private List<String> fetchGoogleMasterGroups() {
        List<String> current = cachedGoogleMasterGroups;
        if (current != null && !current.isEmpty()) {
            return current;
        }
        List<String> groups = new ArrayList<>();
        try {
            String xml = httpGet("https://dl.google.com/android/maven2/master-index.xml", 4500);
            if (xml != null && !xml.isEmpty()) {
                Matcher m = GOOGLE_MASTER_GROUP_PATTERN.matcher(xml);
                while (m.find()) {
                    String group = m.group(1);
                    if (group != null && !group.isEmpty() && !"metadata".equalsIgnoreCase(group)) {
                        groups.add(group.trim());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (!groups.isEmpty()) {
            cachedGoogleMasterGroups = Collections.unmodifiableList(groups);
        }
        return groups;
    }

    private List<DependencyArtifactItem> fetchFromGoogleMaven(String query) {
        List<DependencyArtifactItem> found = new ArrayList<>();
        String clean = query != null ? query.toLowerCase(Locale.US).trim() : "";
        List<String> allGroups = fetchGoogleMasterGroups();
        List<String> targetGroups = new ArrayList<>();

        if (clean.isEmpty()) {
            for (String g : allGroups) {
                if (g.startsWith("androidx.") || g.startsWith("com.google.android.")) {
                    targetGroups.add(g);
                    if (targetGroups.size() >= 6) {
                        break;
                    }
                }
            }
        } else {
            for (String g : allGroups) {
                if (g.toLowerCase(Locale.US).contains(clean)) {
                    targetGroups.add(g);
                    if (targetGroups.size() >= 6) {
                        break;
                    }
                }
            }
            if (targetGroups.isEmpty()) {
                String fallbackGroup = clean.startsWith("androidx.") || clean.startsWith("com.")
                        ? clean
                        : "androidx." + clean;
                targetGroups.add(fallbackGroup);
            }
        }

        for (String groupId : targetGroups) {
            List<DependencyArtifactItem> groupArtifacts = fetchGoogleGroupArtifacts(groupId, clean);
            found.addAll(groupArtifacts);
            if (found.size() >= 40) {
                break;
            }
        }
        return found;
    }

    private List<DependencyArtifactItem> fetchGoogleGroupArtifacts(String groupId, String filter) {
        List<DependencyArtifactItem> found = new ArrayList<>();
        String groupPath = groupId.replace('.', '/');
        String urlStr = "https://dl.google.com/android/maven2/" + groupPath + "/group-index.xml";

        try {
            String xml = httpGet(urlStr, 3500);
            if (xml != null && !xml.isEmpty()) {
                Matcher m = GOOGLE_GROUP_ARTIFACT_PATTERN.matcher(xml);
                while (m.find()) {
                    String artifactId = m.group(1);
                    String versionsCsv = m.group(2);
                    if (artifactId != null && versionsCsv != null && !artifactId.equals(groupId)) {
                        if (!filter.isEmpty()
                                && !artifactId.toLowerCase(Locale.US).contains(filter)
                                && !groupId.toLowerCase(Locale.US).contains(filter)) {
                            continue;
                        }
                        String[] versions = versionsCsv.split(",");
                        String latest = pickPreferredVersion(versions);
                        found.add(new DependencyArtifactItem(
                                groupId,
                                artifactId,
                                latest,
                                artifactId,
                                "",
                                "",
                                "implementation",
                                MavenRepositorySource.GOOGLE_MAVEN
                        ));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return found;
    }

    private static String pickPreferredVersion(String[] versions) {
        if (versions == null || versions.length == 0) {
            return "1.0.0";
        }
        for (int i = versions.length - 1; i >= 0; i--) {
            String v = versions[i].trim();
            if (!v.isEmpty() && !v.contains("-alpha") && !v.contains("-beta") && !v.contains("-rc") && !v.contains("-dev")) {
                return v;
            }
        }
        return versions[versions.length - 1].trim();
    }

    private List<DependencyArtifactItem> fetchFromMavenCentralSearch(
            String query,
            MavenRepositorySource sourceRepo
    ) {
        List<DependencyArtifactItem> found = new ArrayList<>();
        try {
            String effectiveQuery;
            if (sourceRepo == MavenRepositorySource.GRADLE_PORTAL) {
                effectiveQuery = (query == null || query.isEmpty())
                        ? "g:*gradle*"
                        : (query + " AND g:*gradle*");
            } else {
                effectiveQuery = (query == null || query.isEmpty())
                        ? "p:jar"
                        : query;
            }
            String encoded = URLEncoder.encode(effectiveQuery, "UTF-8");
            String urlStr = "https://search.maven.org/solrsearch/select?q=" + encoded + "&rows=30&wt=json";
            String json = httpGet(urlStr, 4000);
            if (json != null && !json.isEmpty()) {
                Matcher m = MAVEN_CENTRAL_DOC_PATTERN.matcher(json);
                while (m.find()) {
                    String g = m.group(1);
                    String a = m.group(2);
                    String v = m.group(3);
                    if (g != null && a != null && v != null) {
                        found.add(new DependencyArtifactItem(
                                g,
                                a,
                                v,
                                a,
                                "",
                                "",
                                "implementation",
                                sourceRepo
                        ));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return found;
    }

    private static String httpGet(String urlString, int timeoutMs) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlString);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("Accept", "application/json, application/xml, text/xml");
            if (conn.getResponseCode() != 200) {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
