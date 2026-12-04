package com.klu.attendance.attendance.application;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.IdempotencyKey;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable Command object representing a punch event (CO1 & CO3 Command).
 */
@DomainAnnotations.ValueObject
public record PunchCommand(
        IdempotencyKey idempotencyKey,
        EmployeeId employeeId,
        Instant timestamp,
        PunchType punchType,
        String terminalId
) {
    public enum PunchType { CLOCK_IN, BREAK_START, BREAK_END, CLOCK_OUT }

    public PunchCommand {
        Objects.requireNonNull(idempotencyKey, "idempotencyKey cannot be null");
        Objects.requireNonNull(employeeId, "employeeId cannot be null");
        Objects.requireNonNull(timestamp, "timestamp cannot be null");
        Objects.requireNonNull(punchType, "punchType cannot be null");
        if (terminalId == null || terminalId.isBlank()) {
            throw new IllegalArgumentException("terminalId cannot be blank");
        }
        terminalId = terminalId.trim();
    }

    public String fingerprint() {
        return employeeId.value() + "|" + timestamp + "|" + punchType + "|" + terminalId;
    }
}
