package com.klu.attendance.payroll.domain;

import com.klu.attendance.shared.domain.Money;

/**
 * STRATEGY PATTERN AS FUNCTIONAL INTERFACE (CO3):
 * Computes exact minor-unit payroll compensation with zero floating-point arithmetic.
 */
@FunctionalInterface
public interface OvertimePolicy {
    Money computePay(long netWorkedMinutes, long scheduledMinutes, Money hourlyBaseRate);

    /**
     * Standard 1.5x overtime computed strictly with integer arithmetic (paise per minute).
     */
    static OvertimePolicy timeAndHalfOvertime() {
        return (netWorkedMinutes, scheduledMinutes, hourlyBaseRate) -> {
            if (netWorkedMinutes < 0 || scheduledMinutes <= 0) {
                throw new IllegalArgumentException("Invalid minutes for pay calculation");
            }
            long regularMinutes = Math.min(netWorkedMinutes, scheduledMinutes);
            long overtimeMinutes = Math.max(0L, netWorkedMinutes - scheduledMinutes);

            // regularPaise = hourlyPaise * regularMinutes / 60
            // overtimePaise = hourlyPaise * overtimeMinutes * 3 / 120
            long hourlyMinor = hourlyBaseRate.minorUnits();
            long regularMinor = Math.multiplyExact(hourlyMinor, regularMinutes) / 60L;
            long overtimeMinor = Math.multiplyExact(Math.multiplyExact(hourlyMinor, overtimeMinutes), 3L) / 120L;
            return Money.ofMinor(Math.addExact(regularMinor, overtimeMinor), hourlyBaseRate.currency());
        };
    }

    static OvertimePolicy flatScheduledOnly() {
        return (netWorkedMinutes, scheduledMinutes, hourlyBaseRate) -> {
            long payableMinutes = Math.min(Math.max(0L, netWorkedMinutes), scheduledMinutes);
            long minor = Math.multiplyExact(hourlyBaseRate.minorUnits(), payableMinutes) / 60L;
            return Money.ofMinor(minor, hourlyBaseRate.currency());
        };
    }
}
