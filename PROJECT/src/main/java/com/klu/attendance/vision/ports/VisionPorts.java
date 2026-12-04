package com.klu.attendance.vision.ports;

import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.vision.domain.CameraFrameMetadata;
import com.klu.attendance.vision.domain.VisualPaceAssessment;

public final class VisionPorts {
    private VisionPorts() {
    }

    public sealed interface VisionFailure permits
            VisionFailure.ModelTimeoutUnknown,
            VisionFailure.ModelCircuitOpen,
            VisionFailure.MalformedVlmOutput {
        String message();

        record ModelTimeoutUnknown(String message) implements VisionFailure {}
        record ModelCircuitOpen(String message) implements VisionFailure {}
        record MalformedVlmOutput(String message) implements VisionFailure {}
    }

    /**
     * Role Interface (CO2) decoupling Vision inference from Spatial privacy tracking.
     */
    public interface PrivacyShieldCheckPort {
        boolean isSurveillanceSuspended(EmployeeId employeeId);
    }

    /**
     * Role Interface (CO2 & CO6) for pluggable open-source small Vision-Language Models
     * (e.g., Qwen3-VL 4B) inspecting cropped frames produced by NVIDIA GPU / edge pipelines
     * ({@code YOLO26} or {@code RF-DETR} + {@code BoT-SORT} + {@code OSNet Re-ID}, plus optional
     * {@code SAM 2} / {@code EdgeTAM} arbitrary-object tracking).
     *
     * <p><b>Contract:</b>
     * <ul>
     *   <li><b>Precondition:</b> {@code frame != null} with validated cropped ROI ({@code frame.croppedFrameUri()}).</li>
     *   <li><b>Postcondition:</b> Never throws checked/model parse failures; maps inference errors to {@link VisionFailure}.</li>
     * </ul>
     */
    public interface OpenSourceVlmModelPort {
        Result<VisualPaceAssessment, VisionFailure> analyzeFrame(CameraFrameMetadata frame);
    }

    public interface VisualMonitoringPort {
        Result<VisualPaceAssessment, VisionFailure> inspectWorkZoneFrame(CameraFrameMetadata frame);
    }
}
