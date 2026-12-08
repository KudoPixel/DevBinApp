package com.example.core.storage;

import org.junit.Test;
import java.io.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;

public class BinaryArtifactTransferTest {
    @Test public void copiesAndVerifiesRawBytes() throws Exception { verify(); }

    public static void main(String[] args) throws Exception { verify(); }

    private static void verify() throws Exception {
        File directory = Files.createTempDirectory("apk-export-test").toFile();
        File source = new File(directory, "source.apk");
        File destination = new File(directory, "destination.apk");
        try {
            byte[] data = new byte[256 * 1024 + 19];
            new Random(42).nextBytes(data);
            Files.write(source.toPath(), data);
            BinaryArtifactTransfer.copyAndVerify(source,
                    () -> new FileOutputStream(destination),
                    () -> new FileInputStream(destination));
            require(Arrays.equals(data, Files.readAllBytes(destination.toPath())), "binary data preserved");

            byte[] smaller = Arrays.copyOf(data, 73);
            Files.write(source.toPath(), smaller);
            BinaryArtifactTransfer.copyAndVerify(source,
                    () -> new FileOutputStream(destination),
                    () -> new FileInputStream(destination));
            require(Arrays.equals(smaller, Files.readAllBytes(destination.toPath())), "shorter APK overwrites old bytes");

            expectFailure(() -> BinaryArtifactTransfer.copyAndVerify(source,
                    () -> new FileOutputStream(destination, true),
                    () -> new FileInputStream(destination)), "trailing bytes");
            expectFailure(() -> BinaryArtifactTransfer.copyAndVerify(source,
                    () -> new FileOutputStream(destination),
                    () -> new ByteArrayInputStream(new byte[smaller.length])), "same-length corruption");
            expectFailure(() -> BinaryArtifactTransfer.copyAndVerify(source,
                    () -> null, () -> new FileInputStream(destination)), "null output");
            expectFailure(() -> BinaryArtifactTransfer.copyAndVerify(source,
                    () -> new FileOutputStream(destination), () -> null), "null readback");
            Files.write(source.toPath(), new byte[0]);
            expectFailure(() -> BinaryArtifactTransfer.copyAndVerify(source,
                    () -> new FileOutputStream(destination), () -> new FileInputStream(destination)), "empty APK");
        } finally {
            destination.delete();
            source.delete();
            directory.delete();
        }
    }

    private interface Operation { void run() throws IOException; }
    private static void expectFailure(Operation op, String message) throws IOException {
        try { op.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected failure: " + message);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
