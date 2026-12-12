package com.example.core.toolchain.packages;

import android.os.Build;
import com.example.core.toolchain.RuntimeTempManager;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

/** Installs native development packages using the Lumina bootstrap and Pacman. */
public final class LuminaPackageManager {
    private static final String REPOSITORY = "https://github.com/KudoPixel/lumina-packages-v2/releases/download/";
    private static final String API = "https://api.github.com/repos/KudoPixel/lumina-packages-v2/releases/tags/";
    private static final String BOOTSTRAP = "lumina-bootstrap.tar.gz";
    private final ResumablePackageDownloader downloader;
    private final InstalledPackageRegistry registry;

    LuminaPackageManager(ResumablePackageDownloader downloader, InstalledPackageRegistry registry) {
        this.downloader = downloader;
        this.registry = registry;
    }

    public static String architecture() {
        String[] abis = android.os.Process.is64Bit() ? Build.SUPPORTED_64_BIT_ABIS : Build.SUPPORTED_32_BIT_ABIS;
        for (String abi : abis) {
            switch (abi) {
                case "arm64-v8a": return "aarch64";
                case "x86_64": return "x86_64";
                case "armeabi-v7a": return "armv7h";
                default: break;
            }
        }
        throw new IllegalStateException("Unsupported Android architecture");
    }

    public static boolean supports(String id) {
        return "openjdk".equals(id) || "aapt2".equals(id) || "git".equals(id);
    }

    public static File root(File filesDir) {
        return new File(filesDir, "tools/lumina/" + architecture());
    }

    public static File toolDirectory(File filesDir, String id) {
        return new File(root(filesDir), "openjdk".equals(id) ? "lib/jvm/java-25-openjdk" : "bin");
    }

    private static String packageName(String id) {
        if ("openjdk".equals(id)) return "openjdk-25";
        if ("aapt2".equals(id)) return "android-build-tools";
        if ("git".equals(id)) return "git";
        throw new IllegalArgumentException("Unknown package: " + id);
    }

    private static void mkdir(File path) throws IOException {
        if (!path.isDirectory() && !path.mkdirs()) throw new IOException("Cannot create " + path);
    }

    private static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[65536];
        for (int count; (count = input.read(buffer)) != -1;) output.write(buffer, 0, count);
    }

    private static JSONObject bootstrapAsset() throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(API + architecture()).openConnection();
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "DevBin");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Release metadata HTTP " + connection.getResponseCode());
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream input = connection.getInputStream()) { copy(input, bytes); }
            JSONArray assets = new JSONObject(bytes.toString("UTF-8")).getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                if (BOOTSTRAP.equals(asset.getString("name"))
                        && "uploaded".equals(asset.getString("state"))
                        && (REPOSITORY + architecture() + "/" + BOOTSTRAP).equals(asset.getString("browser_download_url"))
                        && asset.getString("digest").matches("sha256:[a-f0-9]{64}")) return asset;
            }
            throw new IOException("Verified Lumina bootstrap metadata unavailable");
        } finally {
            connection.disconnect();
        }
    }

    private static String sha256(File archive) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(archive)) {
            byte[] buffer = new byte[65536];
            for (int count; (count = input.read(buffer)) != -1;) digest.update(buffer, 0, count);
        }
        StringBuilder value = new StringBuilder("sha256:");
        for (byte b : digest.digest()) value.append(String.format(Locale.ROOT, "%02x", b & 255));
        return value.toString();
    }

    private static void remove(File file) throws IOException {
        if (!java.nio.file.Files.isSymbolicLink(file.toPath()) && file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) remove(child);
        }
        if (!file.delete() && file.exists()) throw new IOException("Cannot remove " + file);
    }

    private void bootstrap(File filesDir, ToolchainPackageManager.PackageInstallListener listener) throws Exception {
        File prefix = root(filesDir);
        if (new File(prefix, "bin/pacman").isFile() && new File(prefix, "etc/pacman.conf").isFile()
                && new File(prefix, "var/lib/pacman/local").isDirectory()) return;
        JSONObject asset = bootstrapAsset();
        String filename = "lumina-" + architecture() + "-" + BOOTSTRAP;
        File archive = downloader.downloadArchiveResumable(filesDir, asset.getString("browser_download_url"),
                filename, (message, downloaded, total) -> report(listener, message));
        if (archive.length() != asset.getLong("size") || !sha256(archive).equals(asset.getString("digest"))) {
            downloader.invalidateArchive(filesDir, filename);
            throw new IOException("Lumina bootstrap checksum mismatch");
        }
        File stage = new File(prefix.getParentFile(), prefix.getName() + ".staging");
        if (stage.exists()) remove(stage);
        mkdir(stage);
        File log = File.createTempFile("lumina-tar-", ".log", RuntimeTempManager.ensureRuntimeTempDir(filesDir));
        try {
            java.lang.Process process = new ProcessBuilder("/system/bin/tar", "--no-same-owner", "-xf", "-", "-C",
                    stage.getAbsolutePath()).redirectErrorStream(true).redirectOutput(log).start();
            try {
                try (InputStream input = new GZIPInputStream(new FileInputStream(archive));
                     OutputStream output = process.getOutputStream()) { copy(input, output); }
                if (!process.waitFor(120, TimeUnit.SECONDS) || process.exitValue() != 0)
                    throw new IOException("Bootstrap extraction failed: " + read(log));
            } finally {
                if (process.isAlive()) process.destroyForcibly();
            }
            if (!new File(stage, "bin/pacman").isFile() || !new File(stage, "var/lib/pacman/local").isDirectory())
                throw new IOException("Incomplete Lumina bootstrap");
            if (prefix.exists()) throw new IOException("Incomplete existing Lumina installation: " + prefix);
            if (!stage.renameTo(prefix)) throw new IOException("Cannot activate Lumina bootstrap");
            downloader.invalidateArchive(filesDir, filename);
            report(listener, "Lumina bootstrap installed for " + architecture());
        } finally {
            log.delete();
            if (stage.exists()) remove(stage);
        }
    }

    private static String read(File file) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream input = new FileInputStream(file)) { copy(input, bytes); }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8).trim();
    }

    private static String pacman(File filesDir, ToolchainPackageManager.PackageInstallListener listener,
                                 String... args) throws Exception {
        File prefix = root(filesDir);
        List<String> command = new ArrayList<>();
        command.add(new File(prefix, "bin/pacman").getAbsolutePath());
        command.addAll(Arrays.asList(args));
        File tmp = RuntimeTempManager.ensureRuntimeTempDir(filesDir);
        File log = File.createTempFile("lumina-pacman-", ".log", tmp);
        ProcessBuilder builder = new ProcessBuilder(command).directory(prefix)
                .redirectErrorStream(true).redirectOutput(log);
        Map<String, String> env = builder.environment();
        env.put("PATH", new File(prefix, "bin") + ":/system/bin");
        env.put("HOME", RuntimeTempManager.ensureProcessHome(filesDir).getAbsolutePath());
        env.put("TMPDIR", tmp.getAbsolutePath());
        env.put("LUMINA_ROOT", prefix.getAbsolutePath());
        env.put("SSL_CERT_FILE", new File(prefix, "etc/ssl/certs/ca-certificates.crt").getAbsolutePath());
        try {
            report(listener, "pacman " + String.join(" ", args));
            java.lang.Process process = builder.start();
            try {
                process.getOutputStream().close();
                if (!process.waitFor(20, TimeUnit.MINUTES)) throw new IOException("Pacman timed out");
                String output = read(log);
                report(listener, output);
                if (process.exitValue() != 0) throw new IOException("Pacman exit " + process.exitValue() + ": " + output);
                return output;
            } finally {
                if (process.isAlive()) process.destroyForcibly();
            }
        } finally {
            log.delete();
        }
    }

    synchronized InstalledPackageRecord install(File filesDir, String id,
                    ToolchainPackageManager.PackageInstallListener listener) throws IOException {
        try {
            bootstrap(filesDir, listener);
            String name = packageName(id);
            pacman(filesDir, listener, "-Syu", "--needed", "--noconfirm", name);
            String version = pacman(filesDir, listener, "-Q", name).split("\\s+", 2)[1].trim();
            File dir = toolDirectory(filesDir, id);
            File executable = new File(dir, "openjdk".equals(id) ? "bin/java" : id);
            if (!executable.isFile()) throw new IOException("Installed package missing " + executable);
            InstalledPackageRecord record = new InstalledPackageRecord(id, name, version, "",
                    REPOSITORY + architecture(), dir.getAbsolutePath(), executable.getParent(),
                    System.currentTimeMillis(), 2);
            registry.recordInstalledPackage(filesDir, record);
            return record;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Package installation interrupted", e);
        } catch (Exception e) {
            throw new IOException("Lumina installation failed: " + e.getMessage(), e);
        }
    }

    synchronized boolean uninstall(File filesDir, String id) {
        try {
            String name = packageName(id);
            if (!new File(root(filesDir), "bin/pacman").isFile()) return false;
            pacman(filesDir, null, "-R", "--noconfirm", name);
            registry.removeInstalledPackage(filesDir, id);
            return true;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void report(ToolchainPackageManager.PackageInstallListener listener, String message) {
        if (listener != null && !message.isEmpty()) listener.onStatus(message);
    }
}
