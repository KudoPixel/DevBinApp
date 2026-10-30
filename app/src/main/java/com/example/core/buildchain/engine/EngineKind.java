package com.example.core.buildchain.engine;

/**
 * Enumeration of supported Android Build Engines in DevBin.
 * Modular design allows seamless 1-line toggling between embedded in-process bytecode
 * compilation and native OpenJDK / Termux JNI toolchain.
 */
public enum EngineKind {
    IN_PROCESS_BYTECODE(
            "In-Process Bytecode Toolchain",
            "High-speed embedded Java source analysis, AST diagnostic verification, R.java generation, and official apksig v1+v2+v3 signing on Android ART."
    ),
    NATIVE_OPENJDK_JNI(
            "Native OpenJDK / Termux JNI Toolchain",
            "Hardware-native Bionic OpenJDK bridge with ELF linker path translation, Termux PREFIX virtualization, LD_LIBRARY_PATH JNI binding, and live terminal streaming."
    ),
    OPENJDK_25_NATIVE(
            "OpenJDK 25 Native Toolchain (ARM64)",
            "Hardware-native OpenJDK 25 64-Bit Server VM toolchain for Android ARM64 with dynamic linker virtualization, javac wrapper, and live terminal diagnostics."
    );

    private final String title;
    private final String description;

    EngineKind(String title, String description) {
        this.title = title;
        this.description = description;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }
}
