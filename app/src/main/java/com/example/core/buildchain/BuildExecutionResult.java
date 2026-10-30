package com.example.core.buildchain;

import java.util.Collections;
import java.util.List;

/**
 * Immutable result of executing the APK build & debug-signing toolchain on the active project.
 */
public final class BuildExecutionResult {
    private final boolean success;
    private final String outputApkPath;
    private final long outputApkBytes;
    private final List<TerminalLogEntry> logEntries;
    private final String fullTranscript;

    public BuildExecutionResult(
            boolean success,
            String outputApkPath,
            long outputApkBytes,
            List<TerminalLogEntry> logEntries,
            String fullTranscript
    ) {
        this.success = success;
        this.outputApkPath = outputApkPath != null ? outputApkPath : "";
        this.outputApkBytes = outputApkBytes;
        this.logEntries = logEntries != null ? Collections.unmodifiableList(logEntries) : Collections.emptyList();
        this.fullTranscript = fullTranscript != null ? fullTranscript : "";
    }

    public boolean isSuccess() {
        return success;
    }

    public String getOutputApkPath() {
        return outputApkPath;
    }

    public long getOutputApkBytes() {
        return outputApkBytes;
    }

    public List<TerminalLogEntry> getLogEntries() {
        return logEntries;
    }

    public String getFullTranscript() {
        return fullTranscript;
    }
}
