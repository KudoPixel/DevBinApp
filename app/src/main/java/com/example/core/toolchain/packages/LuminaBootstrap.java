package com.example.core.toolchain.packages;

import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Comparator;
import java.util.zip.GZIPInputStream;

/** Installs a checksum-verified Lumina bootstrap in a new application-owned root. */
final class LuminaBootstrap {
    private static final String REPOSITORY = "https://github.com/KudoPixel/lumina-packages-v2/releases/download/";
    private static final String RELEASE_API = "https://api.github.com/repos/KudoPixel/lumina-packages-v2/releases/tags/";

    private LuminaBootstrap() {}

    static String architecture(String abi) {
        switch (abi) {
            case "arm64-v8a": return "aarch64";
            case "armeabi-v7a": return "armv7h";
            case "x86_64": return "x86_64";
            default: throw new IllegalArgumentException("Unsupported Lumina ABI: " + abi);
        }
    }

    static void ensureInstalled(File filesDir, ToolchainPackageManager.PackageInstallListener listener) throws IOException {
        File root = ToolchainProcessBuilder.luminaRoot(filesDir);
        if (new File(root, "bin/pacman").isFile() && new File(root, "var/lib/pacman/local").isDirectory()) return;
        if (root.exists()) throw new IOException("Incomplete Lumina installation: " + root);
        File work = Files.createTempDirectory(RuntimeTempManager.ensureRuntimeTempDir(filesDir).toPath(), "lumina-").toFile();
        File stage = new File(work, "root");
        try {
            String arch = architecture(ToolchainProcessBuilder.runtimeAbi());
            if (listener != null) listener.onStatus("Downloading Lumina bootstrap");
            File metadata = download(RELEASE_API + arch, new File(work, "release.json"), 8L * 1024 * 1024);
            JSONArray assets = new JSONObject(new String(Files.readAllBytes(metadata.toPath()), StandardCharsets.UTF_8))
                    .getJSONArray("assets");
            JSONObject asset = null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject candidate = assets.getJSONObject(i);
                if ("lumina-bootstrap.tar.gz".equals(candidate.getString("name"))) {
                    asset = candidate;
                    break;
                }
            }
            if (asset == null) throw new IOException("Lumina bootstrap asset not found");
            String digest = asset.optString("digest");
            long size = asset.getLong("size");
            if (!digest.matches("sha256:[0-9a-fA-F]{64}") || size <= 0 || size > 64L * 1024 * 1024)
                throw new IOException("Invalid bootstrap release metadata");
            File archive = download(REPOSITORY + arch + "/lumina-bootstrap.tar.gz",
                    new File(work, "bootstrap.tar.gz"), size);
            verify(archive, digest.substring(7), size);
            if (!stage.mkdir()) throw new IOException("Cannot create bootstrap staging directory");
            Process tar = new ProcessBuilder("/system/bin/tar", "--no-same-owner", "-xf", "-", "-C", stage.getAbsolutePath())
                    .redirectErrorStream(true).redirectOutput(new File(work, "tar.log")).start();
            try {
                try (InputStream in = new GZIPInputStream(new FileInputStream(archive)); OutputStream out = tar.getOutputStream()) {
                    byte[] buffer = new byte[65536];
                    for (int n; (n = in.read(buffer)) != -1;) out.write(buffer, 0, n);
                }
                if (tar.waitFor() != 0) throw new IOException("Bootstrap extraction failed");
            } finally { if (tar.isAlive()) tar.destroyForcibly(); }
            if (!new File(stage, "bin/pacman").isFile() || !new File(stage, "var/lib/pacman/local").isDirectory())
                throw new IOException("Invalid bootstrap payload");
            Files.move(stage.toPath(), root.toPath());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Bootstrap installation interrupted", e);
        } catch (Exception e) {
            throw new IOException("Lumina bootstrap: " + e.getMessage(), e);
        } finally {
            try (java.util.stream.Stream<Path> paths = Files.walk(work.toPath())) {
                paths.sorted(Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) {} });
            }
        }
    }

    private static File download(String address, File target, long limit) throws IOException {
        for (int redirects = 0; redirects < 10; redirects++) {
            URL url = new URL(address);
            if (!"https".equals(url.getProtocol())) throw new IOException("HTTPS required");
            HttpURLConnection c = (HttpURLConnection) url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "DevBin");
            c.setConnectTimeout(30000);
            c.setReadTimeout(60000);
            try {
                int status = c.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = c.getHeaderField("Location");
                    if (location == null) throw new IOException("Invalid redirect");
                    address = new URL(url, location).toString();
                    continue;
                }
                if (status != 200) throw new IOException("Download HTTP " + status);
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(target)) {
                    long total = 0;
                    byte[] buffer = new byte[65536];
                    for (int n; (n = in.read(buffer)) != -1;) {
                        total += n;
                        if (total > limit) throw new IOException("Bootstrap asset too large");
                        out.write(buffer, 0, n);
                    }
                }
                return target;
            } finally { c.disconnect(); }
        }
        throw new IOException("Too many redirects");
    }

    private static void verify(File archive, String expectedSha256, long expectedSize) throws Exception {
        if (archive.length() != expectedSize) throw new IOException("Bootstrap size mismatch");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(archive)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) != -1;) digest.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        if (!expectedSha256.equalsIgnoreCase(hex.toString())) throw new IOException("Bootstrap SHA-256 mismatch");
    }
}
