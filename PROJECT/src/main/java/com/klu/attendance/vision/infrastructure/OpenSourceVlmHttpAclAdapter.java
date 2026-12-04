package com.klu.attendance.vision.infrastructure;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.vision.domain.CameraFrameMetadata;
import com.klu.attendance.vision.domain.EdgeDetectionPipelineSpec;
import com.klu.attendance.vision.domain.VisualPaceAssessment;
import com.klu.attendance.vision.ports.VisionPorts;

import java.time.Instant;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ANTI-CORRUPTION LAYER (CO6 ACL) FOR ON-PREM EDGE / NVIDIA GPU AI SURVEILLANCE:
 * Integrates {@code YOLO26 / RF-DETR + BoT-SORT + OSNet Re-ID} (plus optional {@code SAM 2 / EdgeTAM}
 * arbitrary-object mask tracking) and forwards ONLY the cropped subject frame to a compact
 * open-source Vision-Language Model ({@code Qwen/Qwen3-VL-4B-Instruct}) to describe what is happening.
 */
public final class OpenSourceVlmHttpAclAdapter implements VisionPorts.OpenSourceVlmModelPort {

    @FunctionalInterface
    public interface VlmInferenceTransport {
        /**
         * Sends modelId + structured prompt + CROPPED frame URI to a local GPU/edge inference server.
         */
        Result<String, VisionPorts.VisionFailure> invokeModel(String modelId, String prompt, String croppedFrameUri);
    }

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private static final Pattern EMP_PATTERN = Pattern.compile("\"employeeId\"\\s*:\\s*\"([^\"]*)\"");

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private static final Pattern PACE_PATTERN = Pattern.compile("\"pace\"\\s*:\\s*\"([^\"]+)\"");

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private static final Pattern CONF_PATTERN = Pattern.compile("\"confidenceBps\"\\s*:\\s*(\\d+)");

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private static final Pattern ACT_PATTERN = Pattern.compile("\"activity\"\\s*:\\s*\"([^\"]+)\"");

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private static final Pattern OBJ_PATTERN = Pattern.compile("\"objectLabel\"\\s*:\\s*\"([^\"]+)\"");

    private final String openSourceModelId;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final VlmInferenceTransport transport;

    public OpenSourceVlmHttpAclAdapter(String openSourceModelId, VlmInferenceTransport transport) {
        if (openSourceModelId == null || openSourceModelId.isBlank()) {
            throw new IllegalArgumentException("openSourceModelId cannot be blank");
        }
        this.openSourceModelId = openSourceModelId.trim();
        this.transport = Objects.requireNonNull(transport);
    }

    public String openSourceModelId() {
        return openSourceModelId;
    }

    public String buildPromptFor(CameraFrameMetadata frame) {
        return "Analyze cropped frame " + frame.croppedFrameUri()
                + " (bbox=" + frame.cropRegion().asCropTag()
                + ", track=" + frame.trackId()
                + ", pipeline=" + frame.pipelineSpec().describe()
                + ", zone=" + frame.zoneId()
                + "). Describe what is happening in the crop and classify pace "
                + "[HIGH_PACE, ACTIVE_STEADY, LOW_PACE, STATIONARY] as JSON: "
                + "{\"employeeId\":\"...\",\"pace\":\"...\",\"confidenceBps\":0..10000,\"activity\":\"...\"}.";
    }

    @Override
    public Result<VisualPaceAssessment, VisionPorts.VisionFailure> analyzeFrame(CameraFrameMetadata frame) {
        Objects.requireNonNull(frame);
        String prompt = buildPromptFor(frame);
        // Send ONLY the cropped subject frame to the compact Qwen3-VL 4B model (never raw full-frame feeds)
        Result<String, VisionPorts.VisionFailure> rawResult =
                transport.invokeModel(openSourceModelId, prompt, frame.croppedFrameUri());

        return switch (rawResult) {
            case Result.Err<String, VisionPorts.VisionFailure> err -> Result.err(err.error());
            case Result.Ok<String, VisionPorts.VisionFailure> ok -> parseVlmResponse(frame, ok.value());
        };
    }

    private Result<VisualPaceAssessment, VisionPorts.VisionFailure> parseVlmResponse(
            CameraFrameMetadata frame, String json) {
        if (json == null || json.isBlank()) {
            return Result.err(new VisionPorts.VisionFailure.MalformedVlmOutput("Empty VLM response"));
        }
        Matcher empM = EMP_PATTERN.matcher(json);
        Matcher paceM = PACE_PATTERN.matcher(json);
        Matcher confM = CONF_PATTERN.matcher(json);
        Matcher actM = ACT_PATTERN.matcher(json);
        Matcher objM = OBJ_PATTERN.matcher(json);

        if (!actM.find()) {
            return Result.err(new VisionPorts.VisionFailure.MalformedVlmOutput("Missing activity field in VLM JSON"));
        }
        String activity = actM.group(1);

        boolean hasEmp = empM.find() && !empM.group(1).isBlank() && !"UNKNOWN".equalsIgnoreCase(empM.group(1));
        if (!hasEmp) {
            if (objM.find()
                    && frame.pipelineSpec().arbitraryObjectTracker() != EdgeDetectionPipelineSpec.ArbitraryObjectTracker.NONE) {
                return Result.ok(new VisualPaceAssessment.ArbitraryObjectTracked(
                        frame.cameraId(),
                        frame.trackId(),
                        objM.group(1),
                        frame.pipelineSpec().arbitraryObjectTracker(),
                        activity,
                        Instant.now()));
            }
            return Result.ok(new VisualPaceAssessment.UnidentifiedSubject(
                    frame.cameraId(), activity, Instant.now()));
        }
        if (!paceM.find() || !confM.find()) {
            return Result.err(new VisionPorts.VisionFailure.MalformedVlmOutput(
                    "Missing pace or confidenceBps in VLM JSON"));
        }

        try {
            EmployeeId empId = EmployeeId.of(empM.group(1));
            VisualPaceAssessment.WorkPaceLevel pace = VisualPaceAssessment.WorkPaceLevel.valueOf(
                    paceM.group(1).trim().toUpperCase());
            int bps = Integer.parseInt(confM.group(1));
            String fullPipeline = frame.pipelineSpec().describe() + " -> " + openSourceModelId;
            return Result.ok(new VisualPaceAssessment.IdentifiedWorkPace(
                    empId, pace, bps, openSourceModelId, fullPipeline, activity, Instant.now()));
        } catch (IllegalArgumentException ex) {
            return Result.err(new VisionPorts.VisionFailure.MalformedVlmOutput(
                    "Invalid VLM classification payload: " + ex.getMessage()));
        }
    }
}
