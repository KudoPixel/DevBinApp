package com.example.core.buildchain.engine;

import com.example.core.buildchain.BuildExecutionResult;
import java.io.File;

/**
 * Universal interface for modular project build engines.
 * Enables switching between embedded in-process bytecode compilation and native OpenJDK/Termux JNI pipelines.
 */
public interface IProjectBuildEngine {

    EngineKind getEngineKind();

    String getEngineName();

    String getEngineDescription();

    boolean isAvailable(BuildContext context);

    BuildExecutionResult executeBuild(
            File projectRootDir,
            String projectName,
            String packageName,
            BuildContext context,
            LiveBuildLogCallback logCallback
    );
}
