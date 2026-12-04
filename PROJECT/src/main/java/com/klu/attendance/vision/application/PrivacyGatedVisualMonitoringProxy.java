package com.klu.attendance.vision.application;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.vision.domain.CameraFrameMetadata;
import com.klu.attendance.vision.domain.VisualPaceAssessment;
import com.klu.attendance.vision.ports.VisionPorts;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * PRIVACY-GATED PROXY & RESILIENCE GUARD (CO3 Proxy + CO4 Circuit Breaker):
 * <ol>
 *   <li>Hard Privacy Gate: If {@code candidateEmployeeId} is currently on Personal Private Time,
 *       immediately returns {@link VisualPaceAssessment.PrivacyRedactedFrame} and NEVER forwards
 *       the frame to the open-source Vision-Language Model.</li>
 *   <li>Circuit Breaker: Protects camera pipelines from GPU/vLLM inference stalls.</li>
 * </ol>
 */
public final class PrivacyGatedVisualMonitoringProxy implements VisionPorts.VisualMonitoringPort {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final VisionPorts.PrivacyShieldCheckPort privacyShieldPort;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final VisionPorts.OpenSourceVlmModelPort vlmModelPort;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final Clock clock;

    private final int failureThreshold;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final Duration openCooldown;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private int consecutiveTransientFailures = 0;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private Instant openUntil = Instant.EPOCH;

    public PrivacyGatedVisualMonitoringProxy(
            VisionPorts.PrivacyShieldCheckPort privacyShieldPort,
            VisionPorts.OpenSourceVlmModelPort vlmModelPort,
            int failureThreshold,
            Duration openCooldown,
            Clock clock) {
        this.privacyShieldPort = Objects.requireNonNull(privacyShieldPort);
        this.vlmModelPort = Objects.requireNonNull(vlmModelPort);
        if (failureThreshold < 1) throw new IllegalArgumentException("failureThreshold >= 1");
        this.failureThreshold = failureThreshold;
        this.openCooldown = Objects.requireNonNull(openCooldown);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public Result<VisualPaceAssessment, VisionPorts.VisionFailure> inspectWorkZoneFrame(CameraFrameMetadata frame) {
        Objects.requireNonNull(frame, "frame cannot be null");

        // 1. Privacy Shield Invariant: Personal Private Time strictly disables visual monitoring
        if (frame.candidateEmployeeId() != null
                && privacyShieldPort.isSurveillanceSuspended(frame.candidateEmployeeId())) {
            return Result.ok(new VisualPaceAssessment.PrivacyRedactedFrame(
                    frame.candidateEmployeeId(),
                    "PERSONAL_TIME_PRIVACY_SHIELD_ACTIVE",
                    clock.instant()));
        }

        // 2. Circuit Breaker fast-fail check
        if (isCircuitOpen()) {
            return Result.err(new VisionPorts.VisionFailure.ModelCircuitOpen(
                    "Open-source VLM inference circuit OPEN until " + openUntil));
        }

        Result<VisualPaceAssessment, VisionPorts.VisionFailure> result = vlmModelPort.analyzeFrame(frame);
        switch (result) {
            case Result.Ok<VisualPaceAssessment, VisionPorts.VisionFailure> ok -> recordSuccess();
            case Result.Err<VisualPaceAssessment, VisionPorts.VisionFailure> err -> {
                if (err.error() instanceof VisionPorts.VisionFailure.ModelTimeoutUnknown) {
                    recordFailure();
                }
            }
        }
        return result;
    }

    private synchronized boolean isCircuitOpen() {
        return clock.instant().isBefore(openUntil);
    }

    private synchronized void recordSuccess() {
        consecutiveTransientFailures = 0;
        openUntil = Instant.EPOCH;
    }

    private synchronized void recordFailure() {
        consecutiveTransientFailures++;
        if (consecutiveTransientFailures >= failureThreshold) {
            openUntil = clock.instant().plus(openCooldown);
        }
    }
}
