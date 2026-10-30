package com.example.core.toolchain;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Pure specification of the offline JNI Android APK build chain stages.
 * Responsibility: Describe each native JNI build stage metadata without coupling to execution or UI.
 */
public final class OfflineJniCatalog {

    public static final class JniStageSpec {
        private final int stepOrder;
        private final String stageId;
        private final String title;
        private final String nativeLibrary;
        private final String summary;

        public JniStageSpec(int stepOrder, String stageId, String title, String nativeLibrary, String summary) {
            this.stepOrder = stepOrder;
            this.stageId = stageId;
            this.title = title;
            this.nativeLibrary = nativeLibrary;
            this.summary = summary;
        }

        public int getStepOrder() {
            return stepOrder;
        }

        public String getStageId() {
            return stageId;
        }

        public String getTitle() {
            return title;
        }

        public String getNativeLibrary() {
            return nativeLibrary;
        }

        public String getSummary() {
            return summary;
        }
    }

    private static final List<JniStageSpec> PIPELINE = Collections.unmodifiableList(Arrays.asList(
            new JniStageSpec(
                    1,
                    "AAPT2_COMPILE",
                    "AAPT2 Resource Compile",
                    "libaapt2_jni.so",
                    "Compiles XML layouts, drawables, and values into flat .flata binary containers."
            ),
            new JniStageSpec(
                    2,
                    "AAPT2_LINK",
                    "AAPT2 Link & R.java Gen",
                    "libaapt2_jni.so",
                    "Links AndroidManifest.xml and resources into resources.arsc and emits R.java."
            ),
            new JniStageSpec(
                    3,
                    "JAVAC_ECJ",
                    "Offline Java 11 Compiler",
                    "libecj_jni.so",
                    "Compiles project .java sources and R.java against offline android.jar into .class bytecode."
            ),
            new JniStageSpec(
                    4,
                    "D8_DEXER",
                    "D8 Bytecode Dexer",
                    "libd8_jni.so",
                    "Desugars Java bytecode and merges .class files into optimized Dalvik classes.dex."
            ),
            new JniStageSpec(
                    5,
                    "APK_PACKAGER",
                    "ZipAlign & V2/V3 APK Signer",
                    "libapksig_jni.so",
                    "Packages DEX + native JNI + resources, aligns on 4-byte boundaries, and signs APK offline."
            )
    ));

    public static List<JniStageSpec> getStages() {
        return PIPELINE;
    }
}
