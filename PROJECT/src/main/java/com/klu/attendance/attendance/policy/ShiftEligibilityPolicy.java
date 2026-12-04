package com.klu.attendance.attendance.policy;

import com.klu.attendance.shared.domain.DomainIds.EmployeeId;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Objects;

/**
 * DESIGN BY CONTRACT ROLE INTERFACE (CO2): Evaluates whether an employee may clock in for a shift.
 *
 * <p><b>Contract (Stated Before Implementations — CO2):</b>
 * <ul>
 *   <li><b>Precondition ({@code @pre}):</b> {@code employeeId != null}, {@code shift != null},
 *       {@code punchTime != null}, {@code zoneOffset != null}.
 *       Any valid non-null timestamp in {@code [00:00, 23:59]} on any calendar date is accepted
 *       without throwing runtime domain exceptions; implementations MUST NOT strengthen this precondition
 *       (e.g., by throwing on weekend punches or late arrivals instead of returning ineligible).</li>
 *   <li><b>Postcondition ({@code @post}):</b> Returns a non-null {@link EligibilityDecision}.
 *       <ul>
 *         <li>If {@code eligible() == true}, {@code reason()} is non-blank and {@code lateArrival()}
 *             accurately reflects whether {@code punchTime} is strictly after {@code shift.startTime() + graceMinutes}.</li>
 *         <li>If {@code eligible() == false}, {@code reason()} is non-blank and {@code lateArrival() == false}.</li>
 *       </ul>
 *   </li>
 *   <li><b>Invariant ({@code @invariant}):</b> Pure, deterministic evaluation with zero side effects on caller state.</li>
 * </ul>
 */
public interface ShiftEligibilityPolicy {

    record EligibilityDecision(boolean eligible, boolean lateArrival, String reason) {
        public EligibilityDecision {
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("EligibilityDecision reason cannot be blank");
            }
            if (!eligible && lateArrival) {
                throw new IllegalArgumentException("Ineligible decision cannot mark lateArrival = true");
            }
        }

        public static EligibilityDecision allowOnTime(String reason) {
            return new EligibilityDecision(true, false, reason);
        }

        public static EligibilityDecision allowLate(String reason) {
            return new EligibilityDecision(true, true, reason);
        }

        public static EligibilityDecision deny(String reason) {
            return new EligibilityDecision(false, false, reason);
        }
    }

    EligibilityDecision evaluate(
            EmployeeId employeeId,
            ShiftSnapshot shift,
            Instant punchTime,
            ZoneOffset zoneOffset);

    static void validateInputs(
            EmployeeId employeeId,
            ShiftSnapshot shift,
            Instant punchTime,
            ZoneOffset zoneOffset) {
        Objects.requireNonNull(employeeId, "Precondition failed: employeeId cannot be null");
        Objects.requireNonNull(shift, "Precondition failed: shift cannot be null");
        Objects.requireNonNull(punchTime, "Precondition failed: punchTime cannot be null");
        Objects.requireNonNull(zoneOffset, "Precondition failed: zoneOffset cannot be null");
    }
}
