package com.example.core.zoom;

/**
 * Pure mathematical scale controller for bounded zoom transformations.
 * Responsibility: Clamp zoom factors, compute percentages, and scale dimensional metrics.
 * Zero knowledge of UI widgets, touch events, or text editors.
 */
public final class ZoomScaleController {

    public static final float DEFAULT_SCALE = 1.0f;
    public static final float DEFAULT_MIN_SCALE = 0.65f;
    public static final float DEFAULT_MAX_SCALE = 2.40f;
    private static final float STEP_DELTA = 0.10f;

    private final float minScale;
    private final float maxScale;

    public ZoomScaleController() {
        this(DEFAULT_MIN_SCALE, DEFAULT_MAX_SCALE);
    }

    public ZoomScaleController(float minScale, float maxScale) {
        this.minScale = Math.max(0.25f, minScale);
        this.maxScale = Math.max(this.minScale, maxScale);
    }

    public float applyFactor(float currentScale, float pinchMultiplier) {
        if (Float.isNaN(pinchMultiplier) || Float.isInfinite(pinchMultiplier) || pinchMultiplier <= 0f) {
            return clamp(currentScale);
        }
        return clamp(currentScale * pinchMultiplier);
    }

    public float stepIn(float currentScale) {
        return clamp(Math.round((currentScale + STEP_DELTA) * 20f) / 20f);
    }

    public float stepOut(float currentScale) {
        return clamp(Math.round((currentScale - STEP_DELTA) * 20f) / 20f);
    }

    public float reset() {
        return DEFAULT_SCALE;
    }

    public float clamp(float scale) {
        if (Float.isNaN(scale)) {
            return DEFAULT_SCALE;
        }
        return Math.max(minScale, Math.min(maxScale, scale));
    }

    public float scaleMetric(float baseMetric, float scale) {
        return baseMetric * clamp(scale);
    }

    public int toPercentage(float scale) {
        return Math.round(clamp(scale) * 100f);
    }

    public float getMinScale() {
        return minScale;
    }

    public float getMaxScale() {
        return maxScale;
    }
}
