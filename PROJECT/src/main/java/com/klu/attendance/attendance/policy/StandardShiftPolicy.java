package com.klu.attendance.attendance.policy;

import com.klu.attendance.shared.domain.DomainIds.EmployeeId;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/**
 * Standard corporate shift policy (CO2):
 * Allows early arrival up to 30 minutes before shift start; marks late after grace period up to 120 minutes;
 * denies punches outside that window cleanly via {@link EligibilityDecision#deny}.
 */
public final class StandardShiftPolicy implements ShiftEligibilityPolicy {

    private static final long EARLY_BUFFER_MINUTES = 30;
    private static final long MAX_LATE_ARRIVAL_MINUTES = 120;

    @Override
    public EligibilityDecision evaluate(
            EmployeeId employeeId, ShiftSnapshot shift, Instant punchTime, ZoneOffset zoneOffset) {
        ShiftEligibilityPolicy.validateInputs(employeeId, shift, punchTime, zoneOffset);

        ZonedDateTime localPunch = punchTime.atZone(zoneOffset);
        LocalDate date = localPunch.toLocalDate();
        Instant shiftStart = date.atTime(shift.startTime()).toInstant(zoneOffset);
        Instant earliestAllowed = shiftStart.minus(Duration.ofMinutes(EARLY_BUFFER_MINUTES));
        Instant graceEnd = shiftStart.plus(Duration.ofMinutes(shift.graceMinutes()));
        Instant latestAllowed = shiftStart.plus(Duration.ofMinutes(MAX_LATE_ARRIVAL_MINUTES));

        if (punchTime.isBefore(earliestAllowed)) {
            return EligibilityDecision.deny("Too early for shift " + shift.shiftId() + " (opens 30m before start)");
        }
        if (punchTime.isAfter(latestAllowed)) {
            return EligibilityDecision.deny("Arrival exceeds max 120m late window for shift " + shift.shiftId());
        }
        if (punchTime.isAfter(graceEnd)) {
            return EligibilityDecision.allowLate("Checked in after grace period for shift " + shift.shiftId());
        }
        return EligibilityDecision.allowOnTime("On-time arrival within standard shift window");
    }
}
