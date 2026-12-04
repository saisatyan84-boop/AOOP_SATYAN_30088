package com.klu.attendance.attendance.domain;

import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.IdempotencyKey;

/**
 * Sealed 3-species failure taxonomy (CO4: Failure as a First-Class Design Concern):
 * <ol>
 *   <li>{@link ExpectedDomainFailure} — normal domain rejections represented as data in {@code Result}.</li>
 *   <li>{@link TransientInfrastructureFailure} — retryable or unknown-outcome operational faults.</li>
 *   <li>{@link ProgrammerErrorFailure} — bug / broken assumption that must fail fast, never blindly retry.</li>
 * </ol>
 */
public sealed interface AttendanceFailure permits
        AttendanceFailure.ExpectedDomainFailure,
        AttendanceFailure.TransientInfrastructureFailure,
        AttendanceFailure.ProgrammerErrorFailure {

    String code();
    String message();

    sealed interface ExpectedDomainFailure extends AttendanceFailure permits
            InvalidStateTransition,
            ShiftNotEligible,
            EmployeeNotFound,
            DuplicateIdempotencyConflict,
            OptimisticVersionConflict,
            MalformedVendorPayload {
    }

    sealed interface TransientInfrastructureFailure extends AttendanceFailure permits
            UnknownTimeoutOutcome,
            DependencyUnavailable,
            CircuitBreakerOpen,
            BackpressureQueueSaturated {
    }

    record InvalidStateTransition(String currentState, String attemptedAction) implements ExpectedDomainFailure {
        @Override public String code() { return "ERR_INVALID_STATE_TRANSITION"; }
        @Override public String message() {
            return "Cannot perform '" + attemptedAction + "' while in state " + currentState;
        }
    }

    record ShiftNotEligible(String reason) implements ExpectedDomainFailure {
        @Override public String code() { return "ERR_SHIFT_NOT_ELIGIBLE"; }
        @Override public String message() { return reason; }
    }

    record EmployeeNotFound(EmployeeId employeeId) implements ExpectedDomainFailure {
        @Override public String code() { return "ERR_EMPLOYEE_NOT_FOUND"; }
        @Override public String message() { return "Employee not found: " + employeeId; }
    }

    record DuplicateIdempotencyConflict(IdempotencyKey key, String detail) implements ExpectedDomainFailure {
        @Override public String code() { return "ERR_IDEMPOTENCY_CONFLICT"; }
        @Override public String message() { return "Idempotency key " + key + " reused with conflicting payload: " + detail; }
    }

    record OptimisticVersionConflict(AttendanceRecordId recordId, long expectedVersion, long actualVersion)
            implements ExpectedDomainFailure {
        @Override public String code() { return "ERR_OPTIMISTIC_LOCK_CONFLICT"; }
        @Override public String message() {
            return "Concurrent modification on " + recordId + ": expected v" + expectedVersion + ", found v" + actualVersion;
        }
    }

    record MalformedVendorPayload(String detail) implements ExpectedDomainFailure {
        @Override public String code() { return "ERR_MALFORMED_PAYLOAD"; }
        @Override public String message() { return detail; }
    }

    /**
     * CO4: A timeout is an UNKNOWN outcome, NOT a guaranteed failure.
     * Callers must retry strictly with an {@link IdempotencyKey}.
     */
    record UnknownTimeoutOutcome(String dependency, String detail) implements TransientInfrastructureFailure {
        @Override public String code() { return "TRANSIENT_TIMEOUT_UNKNOWN"; }
        @Override public String message() {
            return "Timeout calling " + dependency + " (outcome unknown): " + detail;
        }
    }

    record DependencyUnavailable(String dependency, String detail) implements TransientInfrastructureFailure {
        @Override public String code() { return "TRANSIENT_DEPENDENCY_UNAVAILABLE"; }
        @Override public String message() { return dependency + " unavailable: " + detail; }
    }

    record CircuitBreakerOpen(String circuitName) implements TransientInfrastructureFailure {
        @Override public String code() { return "TRANSIENT_CIRCUIT_OPEN"; }
        @Override public String message() { return "Circuit breaker OPEN for " + circuitName; }
    }

    record BackpressureQueueSaturated(String pipelineName, int capacity) implements TransientInfrastructureFailure {
        @Override public String code() { return "TRANSIENT_QUEUE_SATURATED"; }
        @Override public String message() {
            return "Pipeline " + pipelineName + " saturated at capacity " + capacity;
        }
    }

    record ProgrammerErrorFailure(String detail) implements AttendanceFailure {
        @Override public String code() { return "BUG_PROGRAMMER_ERROR"; }
        @Override public String message() { return detail; }
    }
}
