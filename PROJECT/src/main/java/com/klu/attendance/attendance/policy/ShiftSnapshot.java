package com.klu.attendance.attendance.policy;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;

import java.time.LocalTime;
import java.util.Objects;

/**
 * Context-local snapshot of a shift schedule inside the Attendance Bounded Context (CO6).
 * Prevents direct coupling to {@code workforce.domain.Employee} or {@code workforce.infrastructure}.
 */
@DomainAnnotations.ValueObject
public record ShiftSnapshot(
        ShiftId shiftId,
        LocalTime startTime,
        LocalTime endTime,
        int graceMinutes
) {
    public ShiftSnapshot {
        Objects.requireNonNull(shiftId, "shiftId cannot be null");
        Objects.requireNonNull(startTime, "startTime cannot be null");
        Objects.requireNonNull(endTime, "endTime cannot be null");
        if (graceMinutes < 0 || graceMinutes > 60) {
            throw new IllegalArgumentException("graceMinutes must be in [0, 60]");
        }
    }
}
