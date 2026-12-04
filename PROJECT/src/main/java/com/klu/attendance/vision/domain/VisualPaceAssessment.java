package com.klu.attendance.vision.domain;

import com.klu.attendance.shared.domain.DomainIds.CameraId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;

import java.time.Instant;
import java.util.Objects;

/**
 * Sealed Visual Surveillance Outcome (CO1 & CO4):
 * Captures cropped-frame semantic descriptions from {@code Qwen3-VL 4B} paired with
 * {@code YOLO26 / RF-DETR + BoT-SORT + OSNet Re-ID}, arbitrary object segmentation via
 * {@code SAM 2 / EdgeTAM}, unidentified subjects, or Personal-Time Privacy Redaction.
 */
public sealed interface VisualPaceAssessment permits
        VisualPaceAssessment.IdentifiedWorkPace,
        VisualPaceAssessment.ArbitraryObjectTracked,
        VisualPaceAssessment.UnidentifiedSubject,
        VisualPaceAssessment.PrivacyRedactedFrame {

    enum WorkPaceLevel {
        HIGH_PACE,
        ACTIVE_STEADY,
        LOW_PACE,
        STATIONARY
    }

    Instant evaluatedAt();

    record IdentifiedWorkPace(
            EmployeeId employeeId,
            WorkPaceLevel paceLevel,
            int confidenceBasisPoints,
            String vlmModelId,
            String pipelineDescriptor,
            String observedActivitySummary,
            Instant evaluatedAt
    ) implements VisualPaceAssessment {
        public IdentifiedWorkPace {
            Objects.requireNonNull(employeeId);
            Objects.requireNonNull(paceLevel);
            if (confidenceBasisPoints < 0 || confidenceBasisPoints > 10_000) {
                throw new IllegalArgumentException("confidenceBasisPoints must be in [0, 10000]");
            }
            if (vlmModelId == null || vlmModelId.isBlank()) {
                throw new IllegalArgumentException("vlmModelId cannot be blank");
            }
            if (pipelineDescriptor == null || pipelineDescriptor.isBlank()) {
                throw new IllegalArgumentException("pipelineDescriptor cannot be blank");
            }
            if (observedActivitySummary == null || observedActivitySummary.isBlank()) {
                throw new IllegalArgumentException("observedActivitySummary cannot be blank");
            }
            Objects.requireNonNull(evaluatedAt);
        }
    }

    record ArbitraryObjectTracked(
            CameraId cameraId,
            String trackId,
            String objectLabel,
            EdgeDetectionPipelineSpec.ArbitraryObjectTracker segmentationEngine,
            String observedDescription,
            Instant evaluatedAt
    ) implements VisualPaceAssessment {
        public ArbitraryObjectTracked {
            Objects.requireNonNull(cameraId);
            if (trackId == null || trackId.isBlank()) {
                throw new IllegalArgumentException("trackId cannot be blank");
            }
            if (objectLabel == null || objectLabel.isBlank()) {
                throw new IllegalArgumentException("objectLabel cannot be blank");
            }
            Objects.requireNonNull(segmentationEngine);
            if (observedDescription == null || observedDescription.isBlank()) {
                throw new IllegalArgumentException("observedDescription cannot be blank");
            }
            Objects.requireNonNull(evaluatedAt);
        }
    }

    record UnidentifiedSubject(
            CameraId cameraId,
            String visualSummary,
            Instant evaluatedAt
    ) implements VisualPaceAssessment {
        public UnidentifiedSubject {
            Objects.requireNonNull(cameraId);
            if (visualSummary == null || visualSummary.isBlank()) {
                throw new IllegalArgumentException("visualSummary cannot be blank");
            }
            Objects.requireNonNull(evaluatedAt);
        }
    }

    record PrivacyRedactedFrame(
            EmployeeId employeeId,
            String reason,
            Instant evaluatedAt
    ) implements VisualPaceAssessment {
        public PrivacyRedactedFrame {
            Objects.requireNonNull(employeeId);
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("reason cannot be blank");
            }
            Objects.requireNonNull(evaluatedAt);
        }
    }
}
