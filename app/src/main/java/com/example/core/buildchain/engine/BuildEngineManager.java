package com.example.core.buildchain.engine;

import com.example.core.buildchain.BuildExecutionResult;
import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Central Build Engine Coordinator and Factory for DevBin IDE.
 * Allows toggling between {@link EngineKind#IN_PROCESS_BYTECODE} and
 * {@link EngineKind#NATIVE_OPENJDK_JNI} seamlessly without removing or altering either toolchain.
 */
public final class BuildEngineManager {

    private static final BuildEngineManager INSTANCE = new BuildEngineManager();

    public static BuildEngineManager getInstance() {
        return INSTANCE;
    }

    private final Map<EngineKind, IProjectBuildEngine> engines = new LinkedHashMap<>();
    private EngineKind activeEngineKind = EngineKind.IN_PROCESS_BYTECODE;

    public BuildEngineManager() {
        registerEngine(new InProcessBytecodeEngine());
        registerEngine(new OpenJdk25BuildEngine());
        registerEngine(new NativeJniJdkEngine());
        this.activeEngineKind = EngineKind.IN_PROCESS_BYTECODE;
    }

    public synchronized void registerEngine(IProjectBuildEngine engine) {
        if (engine != null) {
            engines.put(engine.getEngineKind(), engine);
        }
    }

    public synchronized EngineKind getActiveEngineKind() {
        return activeEngineKind;
    }

    /**
     * Seamless 1-line switcher between build engines.
     * To switch from Native JNI to In-Process Bytecode or vice-versa, simply call:
     * buildEngineManager.setActiveEngineKind(EngineKind.IN_PROCESS_BYTECODE);
     */
    public synchronized void setActiveEngineKind(EngineKind kind) {
        if (kind != null && engines.containsKey(kind)) {
            this.activeEngineKind = kind;
        }
    }

    public synchronized IProjectBuildEngine getActiveEngine() {
        return getActiveEngine(null);
    }

    public synchronized IProjectBuildEngine getActiveEngine(BuildContext context) {
        IProjectBuildEngine engine = engines.get(activeEngineKind);
        if (engine != null) {
            if (context == null || engine.isAvailable(context)) {
                return engine;
            }
        }
        return engines.get(EngineKind.IN_PROCESS_BYTECODE);
    }

    public synchronized Map<EngineKind, IProjectBuildEngine> getEngines() {
        return Collections.unmodifiableMap(engines);
    }

    public BuildExecutionResult executeBuild(
            File projectRootDir,
            String projectName,
            String packageName,
            BuildContext context,
            LiveBuildLogCallback logCallback
    ) {
        IProjectBuildEngine engine = getActiveEngine(context);
        return engine.executeBuild(projectRootDir, projectName, packageName, context, logCallback);
    }
}
