package com.klu.attendance.attendance.application;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;

import java.util.Objects;

/**
 * Immutable Value Object representing the outcome of an ingested punch (CO1 & CO4).
 */
@DomainAnnotations.ValueObject
public record PunchOutcome(
        AttendanceRecordId recordId,
        String resultingState,
        boolean lateArrival,
        long version,
        boolean idempotentReplay
) {
    public PunchOutcome {
        Objects.requireNonNull(recordId);
        if (resultingState == null || resultingState.isBlank()) {
            throw new IllegalArgumentException("resultingState cannot be blank");
        }
    }

    public PunchOutcome asReplay() {
        return new PunchOutcome(recordId, resultingState, lateArrival, version, true);
    }
}
