package com.klu.attendance.attendance.policy;

import com.klu.attendance.shared.domain.DomainIds.EmployeeId;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * Flexible shift policy (CO2):
 * Weakened precondition / wider acceptance window (90m early, 240m late) preserving all postconditions.
 */
public final class FlexibleWindowPolicy implements ShiftEligibilityPolicy {

    @Override
    public EligibilityDecision evaluate(
            EmployeeId employeeId, ShiftSnapshot shift, Instant punchTime, ZoneOffset zoneOffset) {
        ShiftEligibilityPolicy.validateInputs(employeeId, shift, punchTime, zoneOffset);

        Instant shiftStart = punchTime.atZone(zoneOffset).toLocalDate()
                .atTime(shift.startTime()).toInstant(zoneOffset);
        Instant earliest = shiftStart.minus(Duration.ofMinutes(90));
        Instant graceEnd = shiftStart.plus(Duration.ofMinutes(shift.graceMinutes()));
        Instant latest = shiftStart.plus(Duration.ofMinutes(240));

        if (punchTime.isBefore(earliest) || punchTime.isAfter(latest)) {
            return EligibilityDecision.deny("Outside flexible core shift window for " + shift.shiftId());
        }
        if (punchTime.isAfter(graceEnd)) {
            return EligibilityDecision.allowLate("Flexible check-in recorded after grace window");
        }
        return EligibilityDecision.allowOnTime("Flexible on-time check-in");
    }
}
