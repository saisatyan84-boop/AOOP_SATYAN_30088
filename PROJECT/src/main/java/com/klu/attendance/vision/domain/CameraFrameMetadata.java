package com.klu.attendance.vision.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.CameraId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ZoneId;

import java.time.Instant;
import java.util.Objects;

/**
 * VALUE OBJECT (CO1): Immutable metadata envelope for a tracked subject crop produced by
 * {@code YOLO26 / RF-DETR + BoT-SORT + OSNet Re-ID} (and optional {@code SAM 2 / EdgeTAM}
 * arbitrary-object mask) prior to small-VLM ({@code Qwen3-VL 4B}) semantic description.
 */
@DomainAnnotations.ValueObject
public record CameraFrameMetadata(
        CameraId cameraId,
        ZoneId zoneId,
        Instant capturedAt,
        String frameReferenceUri,
        EmployeeId candidateEmployeeId,
        String trackId,
        BoundingBox cropRegion,
        String croppedFrameUri,
        EdgeDetectionPipelineSpec pipelineSpec
) {
    public CameraFrameMetadata(
            CameraId cameraId,
            ZoneId zoneId,
            Instant capturedAt,
            String frameReferenceUri,
            EmployeeId candidateEmployeeId) {
        this(
                cameraId,
                zoneId,
                capturedAt,
                frameReferenceUri,
                candidateEmployeeId,
                "TRK-BOTSORT-01",
                new BoundingBox(0, 0, 256, 256),
                (frameReferenceUri == null ? "" : frameReferenceUri.trim()) + "#crop=0,0,256,256",
                EdgeDetectionPipelineSpec.defaultGpu());
    }

    public CameraFrameMetadata {
        Objects.requireNonNull(cameraId, "cameraId cannot be null");
        Objects.requireNonNull(zoneId, "zoneId cannot be null");
        Objects.requireNonNull(capturedAt, "capturedAt cannot be null");
        if (frameReferenceUri == null || frameReferenceUri.isBlank()) {
            throw new IllegalArgumentException("frameReferenceUri cannot be blank");
        }
        frameReferenceUri = frameReferenceUri.trim();
        if (trackId == null || trackId.isBlank()) {
            throw new IllegalArgumentException("trackId cannot be blank");
        }
        trackId = trackId.trim();
        Objects.requireNonNull(cropRegion, "cropRegion cannot be null");
        if (croppedFrameUri == null || croppedFrameUri.isBlank()) {
            throw new IllegalArgumentException("croppedFrameUri cannot be blank");
        }
        croppedFrameUri = croppedFrameUri.trim();
        Objects.requireNonNull(pipelineSpec, "pipelineSpec cannot be null");
    }
}
