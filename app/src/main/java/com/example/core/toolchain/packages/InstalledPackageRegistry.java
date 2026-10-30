package com.example.core.toolchain.packages;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages the persistent JSON registry of installed packages stored at
 * {@code <files_dir>/tools/packages/installed_packages.json}.
 * Allows the Android application to inspect which packages and versions are currently installed.
 */
public final class InstalledPackageRegistry {

    public static final String REGISTRY_DIR_NAME = "packages";
    public static final String REGISTRY_FILE_NAME = "installed_packages.json";

    /**
     * Returns the directory containing the installed packages JSON registry:
     * {@code <files_dir>/tools/packages}.
     */
    public File getRegistryDirectory(File filesDir) {
        File toolsDir = new File(filesDir, "tools");
        File registryDir = new File(toolsDir, REGISTRY_DIR_NAME);
        if (!registryDir.exists()) {
            registryDir.mkdirs();
        }
        return registryDir;
    }

    /**
     * Returns the JSON file storing installed package records:
     * {@code <files_dir>/tools/packages/installed_packages.json}.
     */
    public File getRegistryFile(File filesDir) {
        return new File(getRegistryDirectory(filesDir), REGISTRY_FILE_NAME);
    }

    /**
     * Loads all installed package records from {@code installed_packages.json}, filtering out
     * any record whose installation directory no longer exists on disk.
     */
    public synchronized List<InstalledPackageRecord> getInstalledPackages(File filesDir) {
        Map<String, InstalledPackageRecord> map = loadRecordsMap(filesDir);
        List<InstalledPackageRecord> validRecords = new ArrayList<>(map.size());
        for (InstalledPackageRecord record : map.values()) {
            File dir = new File(record.getInstallDir());
            if (dir.exists() && dir.isDirectory()) {
                validRecords.add(record);
            }
        }
        return Collections.unmodifiableList(validRecords);
    }

    /**
     * Retrieves the installed package record for a specific tool ID, or {@code null} if not installed.
     */
    public synchronized InstalledPackageRecord getInstalledPackage(File filesDir, String toolId) {
        if (toolId == null || toolId.trim().isEmpty()) {
            return null;
        }
        String key = toolId.trim().toLowerCase(Locale.US);
        InstalledPackageRecord record = loadRecordsMap(filesDir).get(key);
        if (record == null) {
            return null;
        }
        File installDir = new File(record.getInstallDir());
        if (!installDir.exists() || !installDir.isDirectory()) {
            return null;
        }
        return record;
    }

    /**
     * Returns true if the package is recorded in the JSON registry and its directory exists on disk.
     */
    public synchronized boolean isPackageRegisteredAndPresent(File filesDir, String toolId) {
        return getInstalledPackage(filesDir, toolId) != null;
    }

    /**
     * Records or updates an installed package in {@code installed_packages.json}.
     */
    public synchronized void recordInstalledPackage(File filesDir, InstalledPackageRecord record) {
        if (record == null || record.getId().isEmpty()) {
            return;
        }
        Map<String, InstalledPackageRecord> map = loadRecordsMap(filesDir);
        map.put(record.getId().toLowerCase(Locale.US), record);
        saveRecordsMap(filesDir, map);
    }

    /**
     * Removes a package record from {@code installed_packages.json}.
     */
    public synchronized void removeInstalledPackage(File filesDir, String toolId) {
        if (toolId == null || toolId.trim().isEmpty()) {
            return;
        }
        Map<String, InstalledPackageRecord> map = loadRecordsMap(filesDir);
        if (map.remove(toolId.trim().toLowerCase(Locale.US)) != null) {
            saveRecordsMap(filesDir, map);
        }
    }

    private Map<String, InstalledPackageRecord> loadRecordsMap(File filesDir) {
        Map<String, InstalledPackageRecord> records = new LinkedHashMap<>();
        File file = getRegistryFile(filesDir);
        if (!file.exists() || file.length() == 0L) {
            return records;
        }
        try {
            String rawJson = readTextFile(file);
            JSONObject root = new JSONObject(rawJson);
            JSONArray array = root.optJSONArray("installedPackages");
            if (array == null) {
                return records;
            }
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;
                String id = item.optString("id", "").trim();
                if (id.isEmpty()) continue;
                InstalledPackageRecord record = new InstalledPackageRecord(
                        id,
                        item.optString("name", id),
                        item.optString("version", ""),
                        item.optString("filename", ""),
                        item.optString("downloadUrl", ""),
                        item.optString("installDir", ""),
                        item.optString("pathEntry", ""),
                        item.optLong("installedAt", 0L),
                        item.optInt("manifestVersion", 1)
                );
                records.put(id.toLowerCase(Locale.US), record);
            }
        } catch (Exception ignored) {
        }
        return records;
    }

    private void saveRecordsMap(File filesDir, Map<String, InstalledPackageRecord> records) {
        try {
            JSONObject root = new JSONObject();
            root.put("schemaVersion", "1.0.0");
            root.put("updatedAtEpochMs", System.currentTimeMillis());

            JSONArray array = new JSONArray();
            for (InstalledPackageRecord r : records.values()) {
                JSONObject obj = new JSONObject();
                obj.put("id", r.getId());
                obj.put("name", r.getName());
                obj.put("version", r.getVersion());
                obj.put("filename", r.getFilename());
                obj.put("downloadUrl", r.getDownloadUrl());
                obj.put("installDir", r.getInstallDir());
                obj.put("pathEntry", r.getPathEntry());
                obj.put("installedAt", r.getInstalledAt());
                obj.put("manifestVersion", r.getManifestVersion());
                array.put(obj);
            }
            root.put("installedPackages", array);

            File targetFile = getRegistryFile(filesDir);
            File parent = targetFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            File tempFile = new File(parent, targetFile.getName() + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                fos.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            if (targetFile.exists()) {
                targetFile.delete();
            }
            tempFile.renameTo(targetFile);
        } catch (Exception ignored) {
        }
    }

    private static String readTextFile(File file) throws Exception {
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
}
