package com.klu.attendance.vision.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;

import java.util.Objects;

/**
 * VALUE OBJECT (CO1): Declarative Edge/GPU Camera Surveillance Pipeline Configuration.
 *
 * <p>Combines real-time detection ({@link DetectorEngine#YOLO26} or {@link DetectorEngine#RF_DETR}),
 * multi-object tracking ({@link TrackerEngine#BOT_SORT}), person re-identification
 * ({@link ReIdEngine#OSNET}), optional arbitrary-object segmentation tracking
 * ({@link ArbitraryObjectTracker#SAM_2} or {@link ArbitraryObjectTracker#EDGE_TAM}),
 * and cropped-frame semantic reasoning via {@code Qwen3-VL 4B}.
 */
@DomainAnnotations.ValueObject
public record EdgeDetectionPipelineSpec(
        DetectorEngine detector,
        TrackerEngine tracker,
        ReIdEngine reIdModel,
        ArbitraryObjectTracker arbitraryObjectTracker,
        ComputeTarget computeTarget
) {
    public enum DetectorEngine { YOLO26, RF_DETR }
    public enum TrackerEngine { BOT_SORT }
    public enum ReIdEngine { OSNET }
    public enum ArbitraryObjectTracker { NONE, SAM_2, EDGE_TAM }
    public enum ComputeTarget { NVIDIA_GPU, EDGE_DEVICE }

    public EdgeDetectionPipelineSpec {
        Objects.requireNonNull(detector, "detector cannot be null");
        Objects.requireNonNull(tracker, "tracker cannot be null");
        Objects.requireNonNull(reIdModel, "reIdModel cannot be null");
        Objects.requireNonNull(arbitraryObjectTracker, "arbitraryObjectTracker cannot be null");
        Objects.requireNonNull(computeTarget, "computeTarget cannot be null");
    }

    public static EdgeDetectionPipelineSpec defaultGpu() {
        return new EdgeDetectionPipelineSpec(
                DetectorEngine.YOLO26,
                TrackerEngine.BOT_SORT,
                ReIdEngine.OSNET,
                ArbitraryObjectTracker.NONE,
                ComputeTarget.NVIDIA_GPU);
    }

    public static EdgeDetectionPipelineSpec withArbitraryObjectTracking(
            DetectorEngine detector,
            ArbitraryObjectTracker objectTracker,
            ComputeTarget computeTarget) {
        return new EdgeDetectionPipelineSpec(
                detector, TrackerEngine.BOT_SORT, ReIdEngine.OSNET, objectTracker, computeTarget);
    }

    public String describe() {
        String seg = arbitraryObjectTracker == ArbitraryObjectTracker.NONE
                ? ""
                : "+" + arbitraryObjectTracker.name();
        return detector.name() + "+" + tracker.name() + "+" + reIdModel.name() + seg
                + " (" + computeTarget.name() + ")";
    }
}
