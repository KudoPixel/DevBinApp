package com.example.core.toolchain.packages;

import com.example.core.toolchain.RuntimeTempManager;
import com.example.core.toolchain.ToolchainProcessBuilder;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Serializes Lumina package transactions and delegates dependency resolution to Pacman. */
public final class ToolchainPackageManager {
    public static final String TOOL_GIT = "git";
    public static final String TOOL_CURL = "curl";
    public static final String TOOL_OPENJDK = "openjdk-25";
    public static final String TOOL_ZSH = "zsh";
    public static final String TOOL_AAPT2 = "android-build-tools";
    private static final ToolchainPackageManager INSTANCE = new ToolchainPackageManager();
    private ToolchainPackageManager() {}
    public static ToolchainPackageManager getInstance() { return INSTANCE; }
    public interface PackageInstallListener { void onStatus(String message); }

    public synchronized InstalledPackageRecord installPackage(File filesDir, String name, PackageInstallListener listener) throws IOException {
        validateName(name);
        LuminaBootstrap.ensureInstalled(filesDir, listener);
        run(filesDir, listener, "-Syu", "--needed", "--noconfirm", name);
        for (String line : run(filesDir, null, "-Q", name).split("\\r?\\n")) {
            String[] fields = line.trim().split("\\s+", 2);
            if (fields.length == 2 && name.equals(fields[0])) return new InstalledPackageRecord(fields[0], fields[1]);
        }
        throw new IOException("Invalid package query: " + name);
    }

    public synchronized boolean uninstallPackage(File filesDir, String name) {
        validateName(name);
        if (!isInstalled(filesDir, name)) return true;
        try {
            run(filesDir, null, "-R", "--noconfirm", name);
            return !isInstalled(filesDir, name);
        } catch (IOException e) {
            return false;
        }
    }

    public boolean isInstalled(File filesDir, String name) {
        validateName(name);
        File local = new File(ToolchainProcessBuilder.luminaRoot(filesDir), "var/lib/pacman/local");
        File[] entries = local.listFiles();
        if (entries == null) return false;
        for (File entry : entries) {
            File desc = new File(entry, "desc");
            if (!entry.getName().startsWith(name + "-") || !desc.isFile()) continue;
            try (BufferedReader reader = new BufferedReader(new java.io.FileReader(desc))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if ("%NAME%".equals(line)) {
                        if (name.equals(reader.readLine())) return true;
                        break;
                    }
                }
            } catch (IOException ignored) {}
        }
        return false;
    }

    private static void validateName(String name) {
        if (name == null || !name.matches("[a-z0-9][a-z0-9+_.-]*")) throw new IllegalArgumentException("Invalid package name");
    }

    private String run(File filesDir, PackageInstallListener listener, String... args) throws IOException {
        File prefix = ToolchainProcessBuilder.luminaRoot(filesDir);
        List<String> command = new ArrayList<>();
        command.add(new File(prefix, "bin/pacman").getAbsolutePath());
        command.addAll(Arrays.asList(args));
        Process process = ToolchainProcessBuilder.create(RuntimeTempManager.ensureProcessHome(filesDir), command)
                .redirectErrorStream(true).start();
        process.getOutputStream().close();
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append('\n');
                if (listener != null) listener.onStatus(line);
            }
            int code = process.waitFor();
            if (code != 0) throw new IOException("Pacman exited with " + code + ": " + output);
            return output.toString();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Package operation interrupted", e);
        } finally {
            if (process.isAlive()) process.destroy();
        }
    }
}
