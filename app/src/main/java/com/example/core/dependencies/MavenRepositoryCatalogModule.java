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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Isolated Maven Repository Catalog & Query Module.
 * Responsibility: Provide indexed Android & Java libraries per MavenRepositorySource
 * and query remote repository indexes (Google Maven group-index.xml & Maven Central REST API)
 * when searching for additional packages.
 */
public final class MavenRepositoryCatalogModule {

    private final List<DependencyArtifactItem> catalogItems;

    public MavenRepositoryCatalogModule() {
        List<DependencyArtifactItem> list = new ArrayList<>();

        // --- GOOGLE MAVEN (maven.google.com) ---
        list.add(new DependencyArtifactItem(
                "androidx.appcompat",
                "appcompat",
                "1.7.0",
                "AndroidX AppCompat",
                "Backwards-compatible AppCompatActivity, ActionBar, and dark theme support.",
                "UI & Material",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "com.google.android.material",
                "material",
                "1.12.0",
                "Material Design Components",
                "Material Design 3 buttons, cards, bottom sheets, dialogs, and text fields.",
                "UI & Material",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.constraintlayout",
                "constraintlayout",
                "2.2.0",
                "ConstraintLayout",
                "Flexible flat-hierarchy responsive view positioning and chains for XML layouts.",
                "UI & Material",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.recyclerview",
                "recyclerview",
                "1.3.2",
                "RecyclerView",
                "High-performance recycled list and grid view adapter container.",
                "UI & Material",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.cardview",
                "cardview",
                "1.0.0",
                "CardView",
                "Elevated container with rounded corners and shadow support.",
                "UI & Material",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.swiperefreshlayout",
                "swiperefreshlayout",
                "1.1.0",
                "SwipeRefreshLayout",
                "Pull-to-refresh gesture container for vertical lists and scrollable views.",
                "UI & Material",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.viewpager2",
                "viewpager2",
                "1.1.0",
                "ViewPager2",
                "Swipeable horizontal and vertical page slider built on RecyclerView.",
                "UI & Material",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.core",
                "core",
                "1.15.0",
                "AndroidX Core (Java)",
                "Core Android platform compatibility helpers, FileProvider, NotificationCompat, and ContextCompat.",
                "Jetpack Core",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.activity",
                "activity",
                "1.9.3",
                "AndroidX Activity",
                "ComponentActivity, ActivityResultLauncher contracts, and OnBackPressedDispatcher.",
                "Jetpack Core",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.fragment",
                "fragment",
                "1.8.5",
                "AndroidX Fragment",
                "Modular UI lifecycle components and FragmentManager transactions.",
                "Jetpack Core",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.lifecycle",
                "lifecycle-viewmodel",
                "2.8.7",
                "Lifecycle ViewModel",
                "Configuration-survivable state holder for Activities and Fragments.",
                "Architecture",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.lifecycle",
                "lifecycle-livedata",
                "2.8.7",
                "Lifecycle LiveData",
                "Lifecycle-aware observable data holder class for Java UI updates.",
                "Architecture",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.room",
                "room-runtime",
                "2.6.1",
                "Room Database Runtime",
                "SQLite object mapping persistence layer with compile-time query verification.",
                "Data & Storage",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.work",
                "work-runtime",
                "2.10.0",
                "WorkManager Runtime",
                "Deferrable guaranteed background work scheduling with constraint checks.",
                "Background",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.webkit",
                "webkit",
                "1.12.1",
                "AndroidX WebKit",
                "Modern WebView APIs, dark mode control, and asset loader helpers.",
                "Web & Media",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.media3",
                "media3-exoplayer",
                "1.5.0",
                "Media3 ExoPlayer",
                "Extensible audio and video playback engine for Android applications.",
                "Web & Media",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.camera",
                "camera-core",
                "1.4.0",
                "CameraX Core",
                "Consistent camera preview, image capture, and analysis pipeline.",
                "Hardware",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));
        list.add(new DependencyArtifactItem(
                "androidx.biometric",
                "biometric",
                "1.1.0",
                "AndroidX Biometric",
                "Fingerprint and face authentication prompt dialog API.",
                "Security",
                "implementation",
                MavenRepositorySource.GOOGLE_MAVEN
        ));

        // --- MAVEN CENTRAL (repo.maven.apache.org/maven2) ---
        list.add(new DependencyArtifactItem(
                "com.google.code.gson",
                "gson",
                "2.11.0",
                "Google Gson",
                "Java serialization and deserialization library to convert Java Objects into JSON and back.",
                "JSON & Data",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "com.squareup.okhttp3",
                "okhttp",
                "4.12.0",
                "Square OkHttp",
                "HTTP & HTTP/2 client for Android and Java applications with connection pooling.",
                "Networking",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "com.squareup.retrofit2",
                "retrofit",
                "2.11.0",
                "Square Retrofit",
                "Type-safe REST HTTP client interface builder for Android and Java.",
                "Networking",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "com.squareup.retrofit2",
                "converter-gson",
                "2.11.0",
                "Retrofit Gson Converter",
                "Converter module using Gson for JSON body serialization in Retrofit.",
                "Networking",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "com.github.bumptech.glide",
                "glide",
                "4.16.0",
                "Glide Image Loader",
                "Fast and efficient media management and image loading framework for Android.",
                "Images",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "com.squareup.picasso",
                "picasso",
                "2.8",
                "Square Picasso",
                "Image downloading, transformation, and memory/disk caching library for Android.",
                "Images",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "io.reactivex.rxjava3",
                "rxjava",
                "3.1.9",
                "RxJava 3",
                "Reactive Extensions for the JVM for composing asynchronous and event-based programs.",
                "Concurrency",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "io.reactivex.rxjava3",
                "rxandroid",
                "3.0.2",
                "RxAndroid 3",
                "Android main thread schedulers and Looper bindings for RxJava 3.",
                "Concurrency",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "com.airbnb.android",
                "lottie",
                "6.6.0",
                "Airbnb Lottie",
                "Render After Effects vector animations natively on Android.",
                "UI & Animation",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "org.greenrobot",
                "eventbus",
                "3.3.1",
                "GreenRobot EventBus",
                "Publish/subscribe event bus for Android and Java decoupling components.",
                "Architecture",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "com.google.guava",
                "guava",
                "33.3.1-android",
                "Google Guava (Android)",
                "Google core Java libraries: immutable collections, caching, primitives, and I/O.",
                "Core Utilities",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "org.jsoup",
                "jsoup",
                "1.18.1",
                "jsoup HTML Parser",
                "Java HTML parser with DOM traversal, CSS selectors, and HTML sanitization.",
                "Parsing",
                "implementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));
        list.add(new DependencyArtifactItem(
                "junit",
                "junit",
                "4.13.2",
                "JUnit 4",
                "Standard unit testing framework for Java classes.",
                "Testing",
                "testImplementation",
                MavenRepositorySource.MAVEN_CENTRAL
        ));

        // --- GRADLE PORTAL (plugins.gradle.org/m2) ---
        list.add(new DependencyArtifactItem(
                "org.projectlombok",
                "lombok",
                "1.18.34",
                "Project Lombok",
                "Java annotation library eliminating boilerplate getters, setters, and builders.",
                "Code Gen",
                "compileOnly",
                MavenRepositorySource.GRADLE_PORTAL
        ));
        list.add(new DependencyArtifactItem(
                "com.diffplug.spotless",
                "spotless-lib",
                "3.0.0",
                "Spotless Code Formatter",
                "Automated Java code formatting and license header enforcement engine.",
                "Code Quality",
                "implementation",
                MavenRepositorySource.GRADLE_PORTAL
        ));
        list.add(new DependencyArtifactItem(
                "io.freefair.gradle",
                "lombok-plugin",
                "8.10.2",
                "Freefair Lombok Gradle",
                "Gradle plugin integration for Lombok annotation processing tasks.",
                "Build Tooling",
                "implementation",
                MavenRepositorySource.GRADLE_PORTAL
        ));
        list.add(new DependencyArtifactItem(
                "org.sonarsource.scanner.gradle",
                "sonarqube-gradle-plugin",
                "5.1.0.4882",
                "SonarQube Scanner",
                "Static code analysis and quality gate inspection library for Java builds.",
                "Code Quality",
                "implementation",
                MavenRepositorySource.GRADLE_PORTAL
        ));

        this.catalogItems = Collections.unmodifiableList(list);
    }

    public List<DependencyArtifactItem> getCatalogForRepository(
            MavenRepositorySource repository,
            String searchQuery
    ) {
        String filter = searchQuery != null ? searchQuery.trim().toLowerCase(Locale.US) : "";
        List<DependencyArtifactItem> result = new ArrayList<>();

        for (DependencyArtifactItem item : catalogItems) {
            if (repository != null && item.getRepository() != repository) {
                continue;
            }
            if (filter.isEmpty()
                    || item.getDisplayName().toLowerCase(Locale.US).contains(filter)
                    || item.getArtifactId().toLowerCase(Locale.US).contains(filter)
                    || item.getGroupId().toLowerCase(Locale.US).contains(filter)
                    || item.getCategory().toLowerCase(Locale.US).contains(filter)
                    || item.getDescription().toLowerCase(Locale.US).contains(filter)) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * Queries the remote repository index (Google Maven group-index.xml or Maven Central JSON search)
     * and merges discovered artifacts with the local repository catalog.
     */
    public List<DependencyArtifactItem> queryRepositoryWithRemoteIndex(
            MavenRepositorySource repository,
            String searchQuery
    ) {
        List<DependencyArtifactItem> base = getCatalogForRepository(repository, searchQuery);
        Map<String, DependencyArtifactItem> merged = new LinkedHashMap<>();
        for (DependencyArtifactItem item : base) {
            merged.put(item.getModuleKey(), item);
        }

        String q = searchQuery != null ? searchQuery.trim() : "";
        if (q.length() >= 2) {
            List<DependencyArtifactItem> remoteItems = (repository == MavenRepositorySource.GOOGLE_MAVEN)
                    ? fetchFromGoogleMavenGroupIndex(q)
                    : fetchFromMavenCentralSearch(q, repository);
            for (DependencyArtifactItem remote : remoteItems) {
                if (!merged.containsKey(remote.getModuleKey())) {
                    merged.put(remote.getModuleKey(), remote);
                }
            }
        }

        return new ArrayList<>(merged.values());
    }

    private List<DependencyArtifactItem> fetchFromGoogleMavenGroupIndex(String query) {
        List<DependencyArtifactItem> found = new ArrayList<>();
        String clean = query.toLowerCase(Locale.US).trim();
        String groupPath = clean.startsWith("androidx.")
                ? clean.replace('.', '/')
                : "androidx/" + clean.replace('.', '/');
        String urlStr = "https://dl.google.com/android/maven2/" + groupPath + "/group-index.xml";

        try {
            String xml = httpGet(urlStr, 3500);
            if (xml != null && !xml.isEmpty()) {
                String groupId = groupPath.replace('/', '.');
                Pattern tagPattern = Pattern.compile("<([a-zA-Z0-9._-]+)\\s+versions=\"([^\"]+)\"");
                Matcher m = tagPattern.matcher(xml);
                while (m.find()) {
                    String artifactId = m.group(1);
                    String versionsCsv = m.group(2);
                    if (artifactId != null && versionsCsv != null && !artifactId.equals(groupId)) {
                        String[] versions = versionsCsv.split(",");
                        String latest = versions[versions.length - 1].trim();
                        found.add(new DependencyArtifactItem(
                                groupId,
                                artifactId,
                                latest,
                                artifactId,
                                "Google Maven package from " + groupId,
                                "Google Maven",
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

    private List<DependencyArtifactItem> fetchFromMavenCentralSearch(
            String query,
            MavenRepositorySource sourceRepo
    ) {
        List<DependencyArtifactItem> found = new ArrayList<>();
        try {
            String encoded = URLEncoder.encode(query, "UTF-8");
            String urlStr = "https://search.maven.org/solrsearch/select?q=" + encoded + "&rows=12&wt=json";
            String json = httpGet(urlStr, 3500);
            if (json != null && !json.isEmpty()) {
                Pattern docPattern = Pattern.compile(
                        "\"g\"\\s*:\\s*\"([^\"]+)\"[^}]*?\"a\"\\s*:\\s*\"([^\"]+)\"[^}]*?\"latestVersion\"\\s*:\\s*\"([^\"]+)\""
                );
                Matcher m = docPattern.matcher(json);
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
                                "Maven artifact under group " + g,
                                sourceRepo.getDisplayName(),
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
