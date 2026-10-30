package com.example.core.toolchain;

import android.os.Build;
import com.example.core.buildchain.TerminalLogEntry;
import com.example.core.buildchain.engine.LiveBuildLogCallback;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.apache.commons.compress.archivers.ar.ArArchiveEntry;
import org.apache.commons.compress.archivers.ar.ArArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.tukaani.xz.XZInputStream;

/**
 * Termux OpenJDK & PRoot Interceptor Bridge.
 * Responsibility:
 * 1. Download & unpack Termux interceptor packages (proot, termux-exec, libandroid-shmem, libandroid-spawn, libtalloc)
 * 2. Download & unpack OpenJDK 17 binaries from packages.termux.dev directly to private storage
 * 3. Use PRoot syscall interception to dynamically rewrite /data/data/com.termux/files/usr to local app paths
 * 4. Execute real Java commands (java -version, javac) and stream output live to terminal.
 */
public final class TermuxJdkInterceptorBridge {

    public static final String TERMUX_BASE_URL = "https://packages.termux.dev/apt/termux-main/";

    public static final class InterceptorPackage {
        public final String name;
        public final String debPath;

        public InterceptorPackage(String name, String debPath) {
            this.name = name;
            this.debPath = debPath;
        }
    }

    public static String resolveTermuxAbi() {
        String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
                ? Build.SUPPORTED_ABIS[0]
                : System.getProperty("os.arch", "aarch64");
        if (abi.contains("arm64") || abi.contains("aarch64")) {
            return "aarch64";
        } else if (abi.contains("x86_64") || abi.contains("amd64")) {
            return "x86_64";
        } else if (abi.contains("v7") || abi.contains("arm")) {
            return "arm";
        } else {
            return "i686";
        }
    }

    public static List<InterceptorPackage> getRequiredPackages(String abi) {
        List<InterceptorPackage> pkgs = new ArrayList<>();
        pkgs.add(new InterceptorPackage("libandroid-shmem", "pool/main/liba/libandroid-shmem/libandroid-shmem_0.7_" + abi + ".deb"));
        pkgs.add(new InterceptorPackage("libandroid-spawn", "pool/main/liba/libandroid-spawn/libandroid-spawn_0.3_" + abi + ".deb"));
        pkgs.add(new InterceptorPackage("libtalloc", "pool/main/libt/libtalloc/libtalloc_2.5.0_" + abi + ".deb"));
        pkgs.add(new InterceptorPackage("proot", "pool/main/p/proot/proot_5.1.107.101_" + abi + ".deb"));
        pkgs.add(new InterceptorPackage("termux-exec", "pool/main/t/termux-exec/termux-exec_1:2.5.0-1_" + abi + ".deb"));
        pkgs.add(new InterceptorPackage("ecj", "pool/main/e/ecj/ecj_1%3A4.12-5_all.deb"));
        pkgs.add(new InterceptorPackage("d8", "pool/main/d/d8/d8_37.0.0_all.deb"));
        pkgs.add(new InterceptorPackage("openjdk-17", "pool/main/o/openjdk-17/openjdk-17_17.0.21_" + abi + ".deb"));
        return pkgs;
    }

    public boolean ensureToolchainInstalled(File filesDir, LiveBuildLogCallback logCallback) {
        String abi = resolveTermuxAbi();
        File targetUsr = new File(filesDir, "usr");
        File prootBin = new File(targetUsr, "bin/proot");
        File javaBin = new File(targetUsr, "lib/jvm/java-17-openjdk/bin/java");

        if (prootBin.exists() && javaBin.exists()) {
            emit(logCallback, TerminalLogEntry.LineKind.STDOUT,
                    "[Interceptor] PRoot & OpenJDK 17 already installed in " + targetUsr.getAbsolutePath());
            return true;
        }

        targetUsr.mkdirs();
        File tempDebDir = new File(RuntimeTempManager.ensureRuntimeTempDir(filesDir), "debs");
        tempDebDir.mkdirs();

        List<InterceptorPackage> pkgs = getRequiredPackages(abi);
        emit(logCallback, TerminalLogEntry.LineKind.STDOUT,
                "[Interceptor] Installing OpenJDK 17 & PRoot Interceptor for ABI: " + abi + " (" + pkgs.size() + " packages)...");

        for (InterceptorPackage pkg : pkgs) {
            File debFile = new File(tempDebDir, pkg.name + "_" + abi + ".deb");
            String url = TERMUX_BASE_URL + pkg.debPath;
            if (!debFile.exists() || debFile.length() == 0) {
                emit(logCallback, TerminalLogEntry.LineKind.STDOUT,
                        "[Download] Fetching " + pkg.name + " from Termux mirrors...");
                boolean ok = downloadFile(url, debFile, logCallback);
                if (!ok) {
                    emit(logCallback, TerminalLogEntry.LineKind.STDERR,
                            "[Download] Warning: Could not download " + pkg.name + "; will try remaining packages.");
                    continue;
                }
            }
            emit(logCallback, TerminalLogEntry.LineKind.STDOUT,
                    "[Unpack] Extracting " + pkg.name + " (" + debFile.length() + " bytes) into virtual prefix...");
            try {
                unpackDeb(debFile, targetUsr);
            } catch (Exception e) {
                emit(logCallback, TerminalLogEntry.LineKind.STDERR,
                        "[Unpack] Extraction note for " + pkg.name + ": " + e.getMessage());
            }
        }

        markBinariesExecutable(targetUsr);
        return javaBin.exists();
    }

    public boolean executeJavaVersion(File filesDir, LiveBuildLogCallback logCallback) {
        File targetUsr = new File(filesDir, "usr");
        File prootBin = new File(targetUsr, "bin/proot");
        File javaBin = new File(targetUsr, "lib/jvm/java-17-openjdk/bin/java");
        File termuxExecSo = new File(targetUsr, "lib/libtermux-exec.so");

        emit(logCallback, TerminalLogEntry.LineKind.COMMAND, "$ java -version");

        if (!javaBin.exists()) {
            emit(logCallback, TerminalLogEntry.LineKind.STDERR,
                    "Error: OpenJDK binary not found at " + javaBin.getAbsolutePath() + ". Run installation first.");
            return false;
        }

        Map<String, String> env = new HashMap<>();
        env.put("PREFIX", targetUsr.getAbsolutePath());
        env.put("TERMUX_PREFIX", targetUsr.getAbsolutePath());
        env.put("JAVA_HOME", new File(targetUsr, "lib/jvm/java-17-openjdk").getAbsolutePath());
        env.put("PATH", new File(targetUsr, "bin").getAbsolutePath() + ":/system/bin:/system/xbin");
        env.put("LD_LIBRARY_PATH", new File(targetUsr, "lib").getAbsolutePath() + ":"
                + new File(targetUsr, "lib/jvm/java-17-openjdk/lib").getAbsolutePath() + ":"
                + new File(targetUsr, "lib/jvm/java-17-openjdk/lib/server").getAbsolutePath() + ":/system/lib64:/system/lib");
        if (termuxExecSo.exists()) {
            env.put("LD_PRELOAD", termuxExecSo.getAbsolutePath());
        }

        List<String> cmd = new ArrayList<>();
        if (prootBin.exists() && prootBin.canExecute()) {
            cmd.add(prootBin.getAbsolutePath());
            cmd.add("-b");
            cmd.add(targetUsr.getAbsolutePath() + ":/data/data/com.termux/files/usr");
            cmd.add(javaBin.getAbsolutePath());
            cmd.add("-version");
        } else {
            cmd.add(javaBin.getAbsolutePath());
            cmd.add("-version");
        }

        try {
            ProcessBuilder pb = ToolchainProcessBuilder.create(targetUsr, env, cmd);
            Process p = pb.start();

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    emit(logCallback, TerminalLogEntry.LineKind.STDOUT, line);
                }
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getErrorStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    emit(logCallback, TerminalLogEntry.LineKind.STDOUT, line);
                }
            }
            int code = p.waitFor();
            return code == 0;
        } catch (Exception e) {
            emit(logCallback, TerminalLogEntry.LineKind.STDERR,
                    "Execution error: " + e.getMessage());
            return false;
        }
    }

    private static boolean downloadFile(String fileUrl, File destFile, LiveBuildLogCallback logCallback) {
        HttpURLConnection conn = null;
        try {
            URI uri = URI.create(fileUrl);
            conn = (HttpURLConnection) uri.toURL().openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 DevBin IDE");
            int responseCode = conn.getResponseCode();
            if (responseCode != HttpURLConnection.HTTP_OK) {
                emit(logCallback, TerminalLogEntry.LineKind.STDERR,
                        "HTTP error " + responseCode + " for " + fileUrl);
                return false;
            }
            int totalBytes = conn.getContentLength();
            File temp = new File(destFile.getAbsolutePath() + ".tmp");
            try (InputStream in = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(temp)) {
                byte[] buf = new byte[16384];
                int len;
                int downloaded = 0;
                long lastLogTime = System.currentTimeMillis();
                while ((len = in.read(buf)) != -1) {
                    fos.write(buf, 0, len);
                    downloaded += len;
                    long now = System.currentTimeMillis();
                    if (now - lastLogTime > 1500 && totalBytes > 0) {
                        int percent = (int) (((long) downloaded * 100) / totalBytes);
                        emit(logCallback, TerminalLogEntry.LineKind.STDOUT,
                                "  -> Downloading: " + percent + "% (" + (downloaded / 1024) + " KB / " + (totalBytes / 1024) + " KB)");
                        lastLogTime = now;
                    }
                }
                fos.flush();
            }
            if (temp.renameTo(destFile)) {
                return true;
            } else {
                return temp.exists();
            }
        } catch (Exception e) {
            emit(logCallback, TerminalLogEntry.LineKind.STDERR,
                    "Download exception: " + e.getMessage());
            return false;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static void unpackDeb(File debFile, File targetUsrDir) throws Exception {
        try (InputStream fis = java.nio.file.Files.newInputStream(debFile.toPath());
             ArArchiveInputStream ar = new ArArchiveInputStream(fis)) {
            ArArchiveEntry entry;
            while ((entry = ar.getNextEntry()) != null) {
                String entryName = entry.getName();
                if (entryName.startsWith("data.tar")) {
                    InputStream decompressed;
                    if (entryName.endsWith(".xz")) {
                        decompressed = new XZInputStream(ar);
                    } else if (entryName.endsWith(".gz")) {
                        decompressed = new GZIPInputStream(ar);
                    } else {
                        decompressed = ar;
                    }
                    unpackTar(decompressed, targetUsrDir);
                    break;
                }
            }
        }
    }

    private static void unpackTar(InputStream tarStream, File targetUsrDir) throws Exception {
        try (TarArchiveInputStream tar = new TarArchiveInputStream(tarStream)) {
            TarArchiveEntry entry;
            String prefixToStrip = "./data/data/com.termux/files/usr/";
            String altPrefixToStrip = "data/data/com.termux/files/usr/";

            while ((entry = tar.getNextEntry()) != null) {
                String name = entry.getName();
                String relPath = name;
                if (relPath.startsWith(prefixToStrip)) {
                    relPath = relPath.substring(prefixToStrip.length());
                } else if (relPath.startsWith(altPrefixToStrip)) {
                    relPath = relPath.substring(altPrefixToStrip.length());
                } else if (relPath.startsWith("./")) {
                    relPath = relPath.substring(2);
                }

                if (relPath.isEmpty()) continue;

                File outFile = new File(targetUsrDir, relPath);
                if (entry.isDirectory()) {
                    outFile.mkdirs();
                } else if (entry.isSymbolicLink()) {
                    // Create relative link or empty placeholder if symlink not supported
                    try {
                        outFile.getParentFile().mkdirs();
                        java.nio.file.Path linkTarget = java.nio.file.Paths.get(entry.getLinkName());
                        java.nio.file.Files.deleteIfExists(outFile.toPath());
                        java.nio.file.Files.createSymbolicLink(outFile.toPath(), linkTarget);
                    } catch (Exception ignored) {
                    }
                } else {
                    outFile.getParentFile().mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        byte[] buf = new byte[8192];
                        int len;
                        while ((len = tar.read(buf)) != -1) {
                            fos.write(buf, 0, len);
                        }
                    }
                    if ((entry.getMode() & 0111) != 0 || relPath.startsWith("bin/")) {
                        outFile.setExecutable(true, false);
                    }
                }
            }
        }
    }

    private static void markBinariesExecutable(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                markBinariesExecutable(f);
            } else if (f.getParentFile().getName().equals("bin") || f.getName().endsWith(".so")) {
                f.setExecutable(true, false);
                f.setReadable(true, false);
            }
        }
    }

    private static void emit(LiveBuildLogCallback cb, TerminalLogEntry.LineKind kind, String text) {
        if (cb != null) {
            cb.onLog(new TerminalLogEntry(kind, text));
        }
    }
}
