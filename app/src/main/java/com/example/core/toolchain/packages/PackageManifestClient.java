package com.example.core.toolchain.packages;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Client responsible for fetching and parsing the Lumina Packages Repository manifest.json
 * at download request time, following HTTP redirects and caching the latest valid manifest.
 */
public final class PackageManifestClient {

    public static final String DEFAULT_MANIFEST_URL =
            "https://raw.githubusercontent.com/KudoPixel/lumina-packages/main/android/aarch64/manifest.json";

    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 30000;
    private static final int MAX_REDIRECTS = 10;

    private final String manifestUrl;

    public PackageManifestClient() {
        this(DEFAULT_MANIFEST_URL);
    }

    public PackageManifestClient(String manifestUrl) {
        this.manifestUrl = (manifestUrl != null && !manifestUrl.trim().isEmpty())
                ? manifestUrl.trim()
                : DEFAULT_MANIFEST_URL;
    }

    public String getManifestUrl() {
        return manifestUrl;
    }

    /**
     * Fetches the latest manifest from the remote repository, caches it locally,
     * and parses it into a {@link PackageManifest}. Falls back to cached or built-in
     * v2 manifest if the remote endpoint is temporarily unreachable.
     */
    public PackageManifest fetchManifest(File filesDir) throws IOException {
        File cacheFile = getManifestCacheFile(filesDir);
        try {
            String rawJson = downloadManifestJsonWithRedirects(manifestUrl);
            PackageManifest parsed = parseManifestJson(rawJson);
            saveTextAtomically(cacheFile, rawJson);
            return parsed;
        } catch (Exception networkError) {
            if (cacheFile.exists() && cacheFile.length() > 0) {
                try {
                    String cachedJson = readTextFile(cacheFile);
                    return parseManifestJson(cachedJson);
                } catch (Exception ignored) {
                }
            }
            return createFallbackManifest();
        }
    }

    /**
     * Resolves a single tool specification by ID from the live manifest at download request time.
     */
    public ToolPackageSpec resolveToolSpec(File filesDir, String toolId) throws IOException {
        PackageManifest manifest = fetchManifest(filesDir);
        ToolPackageSpec spec = manifest.findToolById(toolId);
        if (spec == null) {
            spec = createFallbackManifest().findToolById(toolId);
        }
        if (spec == null) {
            throw new IOException("Tool package '" + toolId + "' not found in manifest (" + manifestUrl + ")");
        }
        return spec;
    }

    public PackageManifest parseManifestJson(String rawJson) throws IOException {
        try {
            JSONObject root = new JSONObject(rawJson);
            String schemaVersion = root.optString("schemaVersion", "1.0.0");
            int manifestVersion = root.optInt("manifestVersion", 1);
            String platform = root.optString("platform", "android");
            String architecture = root.optString("architecture", "aarch64");
            String updatedAt = root.optString("updatedAt", "");

            JSONArray toolsArray = root.getJSONArray("tools");
            List<ToolPackageSpec> specs = new ArrayList<>(toolsArray.length());
            for (int i = 0; i < toolsArray.length(); i++) {
                JSONObject item = toolsArray.getJSONObject(i);
                String id = item.getString("id");
                String name = item.optString("name", id);
                String version = item.optString("version", "1.0.0");
                String filename = item.getString("filename");
                String downloadUrl = item.getString("downloadUrl");
                specs.add(new ToolPackageSpec(id, name, version, filename, downloadUrl));
            }
            return new PackageManifest(
                    schemaVersion,
                    manifestVersion,
                    platform,
                    architecture,
                    updatedAt,
                    specs
            );
        } catch (Exception e) {
            throw new IOException("Invalid manifest JSON format: " + e.getMessage(), e);
        }
    }

    private String downloadManifestJsonWithRedirects(String startUrl) throws IOException {
        String currentUrl = startUrl;
        int redirects = 0;

        while (redirects < MAX_REDIRECTS) {
            URL url = new URL(currentUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent", "LuminaPackageManager/1.0 (Android; aarch64)");
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");

            int code = conn.getResponseCode();
            if (isRedirectCode(code)) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.trim().isEmpty()) {
                    throw new IOException("Redirect response missing Location header from " + currentUrl);
                }
                currentUrl = resolveRedirectUrl(url, location.trim());
                redirects++;
                continue;
            }

            if (code != HttpURLConnection.HTTP_OK) {
                conn.disconnect();
                throw new IOException("Failed to fetch manifest (HTTP " + code + ") from " + currentUrl);
            }

            try (InputStream in = conn.getInputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
                return sb.toString();
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("Exceeded maximum redirects (" + MAX_REDIRECTS + ") while fetching manifest");
    }

    private static boolean isRedirectCode(int code) {
        return code == HttpURLConnection.HTTP_MOVED_PERM
                || code == HttpURLConnection.HTTP_MOVED_TEMP
                || code == HttpURLConnection.HTTP_SEE_OTHER
                || code == 307
                || code == 308;
    }

    private static String resolveRedirectUrl(URL baseUrl, String location) throws IOException {
        return new URL(baseUrl, location).toExternalForm();
    }

    private File getManifestCacheFile(File filesDir) {
        File packagesDir = new File(new File(filesDir, "tools"), "packages");
        if (!packagesDir.exists()) {
            packagesDir.mkdirs();
        }
        return new File(packagesDir, "manifest_cache.json");
    }

    private static void saveTextAtomically(File targetFile, String content) {
        try {
            File parent = targetFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            File tmp = new File(parent, targetFile.getName() + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(content.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            if (targetFile.exists()) {
                targetFile.delete();
            }
            tmp.renameTo(targetFile);
        } catch (Exception ignored) {
        }
    }

    private static String readTextFile(File file) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (FileInputStream fis = new FileInputStream(file);
             BufferedReader reader = new BufferedReader(new InputStreamReader(fis, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static PackageManifest createFallbackManifest() {
        List<ToolPackageSpec> defaults = new ArrayList<>();
        defaults.add(new ToolPackageSpec(
                "git",
                "Git",
                "2.56.0",
                "git-2.56.0-aarch64.tar.gz",
                "https://github.com/KudoPixel/lumina-packages/releases/download/v1.0.0/git-2.56.0-aarch64.tar.gz"
        ));
        defaults.add(new ToolPackageSpec(
                "curl",
                "Curl",
                "8.23.0",
                "curl-8.23.0-aarch64.tar.gz",
                "https://github.com/KudoPixel/lumina-packages/releases/download/v1.0.0/curl-8.23.0-aarch64.tar.gz"
        ));
        defaults.add(new ToolPackageSpec(
                "openjdk",
                "OpenJDK",
                "25.0.5",
                "openjdk-25.0.5-aarch64.tar.gz",
                "https://github.com/KudoPixel/lumina-packages/releases/download/v1.0.0/openjdk-25.0.5-aarch64.tar.gz"
        ));
        defaults.add(new ToolPackageSpec(
                "zsh",
                "Zsh",
                "5.9.2",
                "zsh-5.9.2-aarch64.tar.gz",
                "https://github.com/KudoPixel/lumina-packages/releases/download/v1.0.0/zsh-5.9.2-aarch64.tar.gz"
        ));
        defaults.add(new ToolPackageSpec(
                "aapt2",
                "AAPT2",
                "2.20-android-16.0.0_r4",
                "aapt2-2.20-android-16.0.0_r4-aarch64.tar.gz",
                "https://github.com/KudoPixel/lumina-packages/releases/download/v1.0.0/aapt2-2.20-android-16.0.0_r4-aarch64.tar.gz"
        ));
        return new PackageManifest(
                "1.0.0",
                2,
                "android",
                "aarch64",
                "2026-04-06T22:55:00Z",
                defaults
        );
    }
}
