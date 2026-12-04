package com.klu.attendance.spatial.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Self-enforcing daily Personal/Private Time budget tracker (CO1 & Privacy Shield).
 *
 * <p><b>Invariants:</b>
 * <ul>
 *   <li>{@code totalDailyAllowanceMinutes >= 0}.</li>
 *   <li>{@code consumedMinutes <= totalDailyAllowanceMinutes}.</li>
 * </ul>
 */
@DomainAnnotations.ValueObject
public record PersonalTimeLedger(int totalDailyAllowanceMinutes, int consumedMinutes) {

    public PersonalTimeLedger {
        if (totalDailyAllowanceMinutes < 0 || totalDailyAllowanceMinutes > 180) {
            throw new IllegalArgumentException("totalDailyAllowanceMinutes must be in [0, 180]");
        }
        if (consumedMinutes < 0 || consumedMinutes > totalDailyAllowanceMinutes) {
            throw new IllegalArgumentException("consumedMinutes (" + consumedMinutes
                    + ") cannot exceed allowance (" + totalDailyAllowanceMinutes + ")");
        }
    }

    public static PersonalTimeLedger fresh(int allowanceMinutes) {
        return new PersonalTimeLedger(allowanceMinutes, 0);
    }

    public int remainingMinutes() {
        return totalDailyAllowanceMinutes - consumedMinutes;
    }

    public PersonalTimeLedger consumeElapsed(Instant start, Instant end) {
        Objects.requireNonNull(start);
        Objects.requireNonNull(end);
        long mins = Math.max(0L, Duration.between(start, end).toMinutes());
        int nextConsumed = (int) Math.min(totalDailyAllowanceMinutes, consumedMinutes + mins);
        return new PersonalTimeLedger(totalDailyAllowanceMinutes, nextConsumed);
    }
}
