package com.example.core.toolchain.packages;

import com.example.core.toolchain.RuntimeTempManager;

import java.io.BufferedInputStream;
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

/**
 * Resumable HTTP/HTTPS downloader that follows server-side redirects (301/302/303/307/308)
 * and resumes interrupted or cancelled downloads from the last valid byte offset using HTTP Range headers.
 */
public final class ResumablePackageDownloader {

    public interface DownloadProgressListener {
        void onProgress(String message, long downloadedBytes, long totalBytes);
    }

    private static final int CONNECT_TIMEOUT_MS = 25000;
    private static final int READ_TIMEOUT_MS = 60000;
    private static final int MAX_REDIRECTS = 12;
    private static final int BUFFER_SIZE = 32768;

    /**
     * Returns the centralized temporary downloads directory inside {@code <files_dir>/.temp/downloads}.
     */
    public File getDownloadsStagingDir(File filesDir) {
        File runtimeTemp = RuntimeTempManager.ensureRuntimeTempDir(filesDir);
        File downloadsDir = new File(runtimeTemp, "downloads");
        if (!downloadsDir.exists()) {
            downloadsDir.mkdirs();
        }
        return downloadsDir;
    }

    /**
     * Downloads a package archive with redirect following and automatic byte-offset resume.
     * If a previous download was interrupted, resumes from the `.part` file's last valid byte.
     *
     * @param filesDir        Application filesDir
     * @param downloadUrl     Target URL from manifest
     * @param archiveFilename Target filename from manifest (e.g., "git-2.56.0-aarch64.tar.gz")
     * @param listener        Optional progress callback
     * @return The verified, complete `.tar.gz` archive file ready for extraction
     */
    public File downloadArchiveResumable(
            File filesDir,
            String downloadUrl,
            String archiveFilename,
            DownloadProgressListener listener
    ) throws IOException {
        File downloadsDir = getDownloadsStagingDir(filesDir);
        File finalFile = new File(downloadsDir, archiveFilename);
        File partFile = new File(downloadsDir, archiveFilename + ".part");
        File sizeMetaFile = new File(downloadsDir, archiveFilename + ".size");

        long expectedTotalSize = readExpectedSize(sizeMetaFile);

        // If completed file already exists and matches expected size + valid GZIP header, reuse it directly
        if (finalFile.exists() && finalFile.length() > 1024L && isValidGzipHeader(finalFile)) {
            if (expectedTotalSize <= 0L || finalFile.length() == expectedTotalSize) {
                notifyProgress(listener,
                        String.format("Using verified downloaded archive %s (%.1f MB)",
                                archiveFilename, finalFile.length() / (1024.0 * 1024.0)),
                        finalFile.length(),
                        finalFile.length());
                return finalFile;
            }
        }

        // If a partial file exists, validate its header if >= 2 bytes, otherwise reset
        long existingLength = partFile.exists() ? partFile.length() : 0L;
        if (existingLength >= 2L && !isValidGzipHeader(partFile)) {
            partFile.delete();
            sizeMetaFile.delete();
            existingLength = 0L;
        }
        if (expectedTotalSize > 0L && existingLength > expectedTotalSize) {
            partFile.delete();
            sizeMetaFile.delete();
            existingLength = 0L;
        }
        if (expectedTotalSize > 1024L && existingLength == expectedTotalSize && isValidGzipHeader(partFile)) {
            if (finalFile.exists()) {
                finalFile.delete();
            }
            if (partFile.renameTo(finalFile)) {
                return finalFile;
            }
        }

        String currentUrl = downloadUrl;
        int redirectCount = 0;

        while (redirectCount < MAX_REDIRECTS) {
            URL url = new URL(currentUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "LuminaPackageManager/1.0 (Android; aarch64)");
            conn.setRequestProperty("Accept", "application/octet-stream, application/x-gzip, */*");

            if (existingLength > 0L) {
                conn.setRequestProperty("Range", "bytes=" + existingLength + "-");
            }

            int responseCode = conn.getResponseCode();

            if (isRedirectCode(responseCode)) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.trim().isEmpty()) {
                    throw new IOException("Redirect response missing Location header from " + currentUrl);
                }
                currentUrl = new URL(url, location.trim()).toExternalForm();
                redirectCount++;
                notifyProgress(listener, "Following server redirect (" + redirectCount + ")...", existingLength, expectedTotalSize);
                continue;
            }

            // HTTP 416 Range Not Satisfiable: local .part is already at or beyond server size; reset and retry cleanly
            if (responseCode == 416) {
                conn.disconnect();
                if (expectedTotalSize > 1024L && existingLength == expectedTotalSize && isValidGzipHeader(partFile)) {
                    if (finalFile.exists()) finalFile.delete();
                    if (partFile.renameTo(finalFile)) {
                        return finalFile;
                    }
                }
                partFile.delete();
                sizeMetaFile.delete();
                existingLength = 0L;
                currentUrl = downloadUrl;
                redirectCount++;
                continue;
            }

            boolean isPartialContent = (responseCode == HttpURLConnection.HTTP_PARTIAL);
            if (responseCode != HttpURLConnection.HTTP_OK && !isPartialContent) {
                conn.disconnect();
                throw new IOException("Download failed with HTTP " + responseCode + " for " + archiveFilename);
            }

            String contentType = conn.getContentType();
            if (contentType != null && contentType.toLowerCase().contains("text/html")) {
                conn.disconnect();
                throw new IOException("Server returned HTML page instead of binary archive for " + archiveFilename);
            }

            boolean appendMode = isPartialContent && existingLength > 0L;
            if (!appendMode && existingLength > 0L) {
                notifyProgress(listener, "Server did not honor byte range; restarting download from 0 bytes...", 0L, -1L);
                existingLength = 0L;
                if (partFile.exists()) {
                    partFile.delete();
                }
            } else if (appendMode) {
                notifyProgress(listener,
                        String.format("Resuming %s from %.2f MB (HTTP 206 Partial Content)...",
                                archiveFilename, existingLength / (1024.0 * 1024.0)),
                        existingLength,
                        expectedTotalSize);
            }

            long contentLength = conn.getContentLengthLong();
            long totalBytes = (contentLength > 0L) ? (existingLength + contentLength) : expectedTotalSize;
            if (totalBytes > 0L) {
                writeExpectedSize(sizeMetaFile, totalBytes);
                expectedTotalSize = totalBytes;
            }

            File parent = partFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }

            long totalDownloaded = existingLength;
            long lastReportTime = System.currentTimeMillis();
            int lastReportedPercent = -1;

            try (InputStream rawIn = conn.getInputStream();
                 BufferedInputStream in = new BufferedInputStream(rawIn, BUFFER_SIZE);
                 FileOutputStream fos = new FileOutputStream(partFile, appendMode)) {

                byte[] buffer = new byte[BUFFER_SIZE];
                int bytesRead;
                while ((bytesRead = in.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) {
                        fos.flush();
                        throw new IOException("Download interrupted; progress saved at " + totalDownloaded + " bytes.");
                    }
                    fos.write(buffer, 0, bytesRead);
                    totalDownloaded += bytesRead;

                    long now = System.currentTimeMillis();
                    if (totalBytes > 0L) {
                        int percent = (int) ((totalDownloaded * 100L) / totalBytes);
                        if ((percent >= lastReportedPercent + 5 || percent == 100) && (now - lastReportTime >= 400 || percent == 100)) {
                            lastReportedPercent = percent;
                            lastReportTime = now;
                            notifyProgress(listener,
                                    String.format("Downloading %s: %d%% (%.1f / %.1f MB)",
                                            archiveFilename,
                                            percent,
                                            totalDownloaded / (1024.0 * 1024.0),
                                            totalBytes / (1024.0 * 1024.0)),
                                    totalDownloaded,
                                    totalBytes);
                        }
                    } else if (now - lastReportTime >= 1000) {
                        lastReportTime = now;
                        notifyProgress(listener,
                                String.format("Downloading %s: %.1f MB...",
                                        archiveFilename,
                                        totalDownloaded / (1024.0 * 1024.0)),
                                totalDownloaded,
                                -1L);
                    }
                }
                fos.flush();
            } finally {
                conn.disconnect();
            }

            if (totalBytes > 0L && totalDownloaded < totalBytes) {
                throw new IOException(String.format(
                        "Download interrupted at %.1f / %.1f MB. Request download again to resume.",
                        totalDownloaded / (1024.0 * 1024.0),
                        totalBytes / (1024.0 * 1024.0)));
            }

            if (!isValidGzipHeader(partFile)) {
                partFile.delete();
                sizeMetaFile.delete();
                throw new IOException("Downloaded file is not a valid GZIP archive: " + archiveFilename);
            }

            if (finalFile.exists()) {
                finalFile.delete();
            }
            if (!partFile.renameTo(finalFile)) {
                copyFile(partFile, finalFile);
                partFile.delete();
            }
            return finalFile;
        }

        throw new IOException("Too many redirects (" + MAX_REDIRECTS + ") while downloading " + archiveFilename);
    }

    /**
     * Deletes a corrupted archive and its metadata so a clean re-download can occur.
     */
    public void invalidateArchive(File filesDir, String archiveFilename) {
        File downloadsDir = getDownloadsStagingDir(filesDir);
        File finalFile = new File(downloadsDir, archiveFilename);
        File partFile = new File(downloadsDir, archiveFilename + ".part");
        File sizeMetaFile = new File(downloadsDir, archiveFilename + ".size");
        if (finalFile.exists()) finalFile.delete();
        if (partFile.exists()) partFile.delete();
        if (sizeMetaFile.exists()) sizeMetaFile.delete();
    }

    public boolean isValidGzipHeader(File file) {
        if (file == null || !file.exists() || file.length() < 10L) {
            return false;
        }
        try (FileInputStream fis = new FileInputStream(file)) {
            int b1 = fis.read();
            int b2 = fis.read();
            return (b1 == 0x1f && b2 == 0x8b);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isRedirectCode(int code) {
        return code == HttpURLConnection.HTTP_MOVED_PERM
                || code == HttpURLConnection.HTTP_MOVED_TEMP
                || code == HttpURLConnection.HTTP_SEE_OTHER
                || code == 307
                || code == 308;
    }

    private static void notifyProgress(
            DownloadProgressListener listener,
            String message,
            long downloaded,
            long total
    ) {
        if (listener != null) {
            listener.onProgress(message, downloaded, total);
        }
    }

    private static long readExpectedSize(File metaFile) {
        if (metaFile == null || !metaFile.exists()) return -1L;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(metaFile), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            return line != null ? Long.parseLong(line.trim()) : -1L;
        } catch (Exception e) {
            return -1L;
        }
    }

    private static void writeExpectedSize(File metaFile, long size) {
        if (metaFile == null || size <= 0L) return;
        try (FileOutputStream fos = new FileOutputStream(metaFile, false)) {
            fos.write(Long.toString(size).getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } catch (Exception ignored) {
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[BUFFER_SIZE];
            int len;
            while ((len = in.read(buf)) != -1) {
                out.write(buf, 0, len);
            }
            out.flush();
        }
    }
}
