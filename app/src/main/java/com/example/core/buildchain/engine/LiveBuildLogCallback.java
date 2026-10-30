package com.example.core.buildchain.engine;

import com.example.core.buildchain.TerminalLogEntry;

/**
 * Functional callback interface for live, real-time streaming of compiler and linker
 * output lines to the terminal UI during build execution.
 */
public interface LiveBuildLogCallback {
    void onLog(TerminalLogEntry entry);
}
