package com.example.core.buildchain.engine;

import android.content.Context;
import java.io.File;
import java.io.InputStream;

/**
 * Contextual payload parameters supplied to an {@link IProjectBuildEngine} execution.
 */
public final class BuildContext {

    private final Context appContext;
    private final InputStream baseApkStream;
    private final byte[] debugCertBytes;
    private final byte[] debugKeyBytes;
    private final File nativeLibraryDir;
    private final File filesDir;

    public BuildContext(
            Context appContext,
            InputStream baseApkStream,
            byte[] debugCertBytes,
            byte[] debugKeyBytes,
            File nativeLibraryDir,
            File filesDir
    ) {
        this.appContext = appContext;
        this.baseApkStream = baseApkStream;
        this.debugCertBytes = debugCertBytes;
        this.debugKeyBytes = debugKeyBytes;
        this.nativeLibraryDir = nativeLibraryDir;
        this.filesDir = filesDir;
    }

    public Context getAppContext() {
        return appContext;
    }

    public InputStream getBaseApkStream() {
        return baseApkStream;
    }

    public byte[] getDebugCertBytes() {
        return debugCertBytes;
    }

    public byte[] getDebugKeyBytes() {
        return debugKeyBytes;
    }

    public File getNativeLibraryDir() {
        return nativeLibraryDir;
    }

    public File getFilesDir() {
        return filesDir;
    }
}
