package com.example.core.storage;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Stream a build artifact without text conversion or loading the APK into memory. */
final class BinaryArtifactTransfer {
    interface OutputOpener {
        OutputStream open() throws IOException;
    }

    interface InputOpener {
        InputStream open() throws IOException;
    }

    static void copyAndVerify(File source, OutputOpener destination, InputOpener readBack) throws IOException {
        if (!source.isFile() || source.length() <= 0) throw new IOException("Build artifact is missing or empty");
        long expectedSize = source.length();
        MessageDigest original = sha256();
        byte[] buffer = new byte[64 * 1024];
        long copied = 0;
        try (InputStream in = new FileInputStream(source); OutputStream out = destination.open()) {
            if (out == null) throw new IOException("Cannot open destination for writing");
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
                original.update(buffer, 0, count);
                copied += count;
            }
            out.flush();
        }
        if (copied != expectedSize) throw new IOException("Build artifact changed during export");
        MessageDigest actual = sha256();
        long verified = 0;
        try (InputStream in = readBack.open()) {
            if (in == null) throw new IOException("Cannot read exported build artifact");
            int count;
            while ((count = in.read(buffer)) != -1) {
                actual.update(buffer, 0, count);
                verified += count;
                if (verified > copied) throw new IOException("Exported file has trailing data");
            }
        }
        if (verified != copied || !MessageDigest.isEqual(original.digest(), actual.digest())) {
            throw new IOException("Exported build artifact failed integrity verification");
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
