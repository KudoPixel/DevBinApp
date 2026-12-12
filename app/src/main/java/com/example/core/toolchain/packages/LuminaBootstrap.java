package com.example.core.toolchain.packages;

import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.zip.GZIPInputStream;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openpgp.*;
import org.bouncycastle.openpgp.operator.jcajce.JcaKeyFingerprintCalculator;
import org.bouncycastle.openpgp.operator.jcajce.JcaPGPContentVerifierBuilderProvider;

/** Installs a signature-verified Lumina bootstrap in a new application-owned root. */
final class LuminaBootstrap {
    private static final String REPOSITORY = "https://github.com/KudoPixel/lumina-packages-v2/releases/download/";
    private static final String KEY_SHA256 = "5f7d4ae4fcbcc419d5d27e0ec30ba22c9b0b212d38825ad3ecaf4a1424fa6ba7";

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
            String base = REPOSITORY + architecture(ToolchainProcessBuilder.runtimeAbi()) + "/";
            if (listener != null) listener.onStatus("Downloading Lumina bootstrap");
            File archive = download(base + "lumina-bootstrap.tar.gz", new File(work, "bootstrap.tar.gz"), 64L * 1024 * 1024);
            File signature = download(base + "lumina-bootstrap.tar.gz.sig", new File(work, "bootstrap.sig"), 65536);
            File key = download(base + "lumina-signing.asc", new File(work, "signing.asc"), 65536);
            verify(archive, signature, key);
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

    private static void verify(File archive, File signature, File key) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(key.toPath()));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        if (!KEY_SHA256.equals(hex.toString())) throw new IOException("Untrusted Lumina signing key");
        JcaKeyFingerprintCalculator fingerprints = new JcaKeyFingerprintCalculator();
        try (InputStream keys = PGPUtil.getDecoderStream(new FileInputStream(key));
             InputStream sig = PGPUtil.getDecoderStream(new FileInputStream(signature));
             InputStream data = new FileInputStream(archive)) {
            PGPPublicKeyRingCollection rings = new PGPPublicKeyRingCollection(keys, fingerprints);
            PGPObjectFactory factory = new PGPObjectFactory(sig, fingerprints);
            Object object = factory.nextObject();
            if (object instanceof PGPCompressedData) object = new PGPObjectFactory(((PGPCompressedData) object).getDataStream(), fingerprints).nextObject();
            if (!(object instanceof PGPSignatureList) || ((PGPSignatureList) object).size() != 1)
                throw new IOException("Invalid bootstrap signature");
            PGPSignature signed = ((PGPSignatureList) object).get(0);
            PGPPublicKey publicKey = rings.getPublicKey(signed.getKeyID());
            if (publicKey == null) throw new IOException("Unknown bootstrap signer");
            signed.init(new JcaPGPContentVerifierBuilderProvider().setProvider(new BouncyCastleProvider()), publicKey);
            byte[] buffer = new byte[65536];
            for (int n; (n = data.read(buffer)) != -1;) signed.update(buffer, 0, n);
            if (!signed.verify()) throw new IOException("Invalid bootstrap signature");
        }
    }
}
