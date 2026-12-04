package com.klu.attendance.attendance.policy;

import com.klu.attendance.shared.domain.DomainIds.EmployeeId;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * Factory/Operations shift policy requiring strict arrival within [start - 15m, start + grace + 30m] (CO2).
 */
public final class StrictPlantShiftPolicy implements ShiftEligibilityPolicy {

    @Override
    public EligibilityDecision evaluate(
            EmployeeId employeeId, ShiftSnapshot shift, Instant punchTime, ZoneOffset zoneOffset) {
        ShiftEligibilityPolicy.validateInputs(employeeId, shift, punchTime, zoneOffset);

        Instant shiftStart = punchTime.atZone(zoneOffset).toLocalDate()
                .atTime(shift.startTime()).toInstant(zoneOffset);
        Instant earliest = shiftStart.minus(Duration.ofMinutes(15));
        Instant graceEnd = shiftStart.plus(Duration.ofMinutes(shift.graceMinutes()));
        Instant latest = graceEnd.plus(Duration.ofMinutes(30));

        if (punchTime.isBefore(earliest)) {
            return EligibilityDecision.deny("Plant floor gate opens 15m prior to shift start");
        }
        if (punchTime.isAfter(latest)) {
            return EligibilityDecision.deny("Plant shift gate closed (>30m past grace); supervisor override required");
        }
        if (punchTime.isAfter(graceEnd)) {
            return EligibilityDecision.allowLate("Plant check-in within late gate window");
        }
        return EligibilityDecision.allowOnTime("Plant check-in on time");
    }
}
