package com.klu.attendance.workforce.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.Money;

import java.time.Duration;
import java.time.LocalTime;
import java.util.Objects;

/**
 * VALUE OBJECT (CO1 & CO3 Builder for rules): Immutable shift definition.
 *
 * <p><b>Class Invariants:</b>
 * <ul>
 *   <li>{@code startTime != endTime} (supports normal and overnight shifts).</li>
 *   <li>{@code 0 <= graceMinutes <= 60}.</li>
 *   <li>{@code 0 <= maxBreakMinutes < expectedShiftMinutes()}.</li>
 *   <li>{@code hourlyBaseRate} is strictly non-negative.</li>
 * </ul>
 */
@DomainAnnotations.ValueObject
public final class ShiftSchedule {

    private final ShiftId shiftId;
    private final String name;
    private final LocalTime startTime;
    private final LocalTime endTime;
    private final int graceMinutes;
    private final int maxBreakMinutes;
    private final Money hourlyBaseRate;

    private ShiftSchedule(Builder b) {
        this.shiftId = Objects.requireNonNull(b.shiftId, "shiftId cannot be null");
        this.name = Objects.requireNonNull(b.name, "name cannot be null").trim();
        if (this.name.isEmpty()) {
            throw new IllegalArgumentException("Shift name cannot be blank");
        }
        this.startTime = Objects.requireNonNull(b.startTime, "startTime cannot be null");
        this.endTime = Objects.requireNonNull(b.endTime, "endTime cannot be null");
        if (this.startTime.equals(this.endTime)) {
            throw new IllegalArgumentException("Shift startTime and endTime cannot be identical");
        }
        if (b.graceMinutes < 0 || b.graceMinutes > 60) {
            throw new IllegalArgumentException("graceMinutes must be in [0, 60], got: " + b.graceMinutes);
        }
        long totalMinutes = computeSpanMinutes(startTime, endTime);
        if (b.maxBreakMinutes < 0 || b.maxBreakMinutes >= totalMinutes) {
            throw new IllegalArgumentException("maxBreakMinutes (" + b.maxBreakMinutes
                    + ") must be in [0, " + totalMinutes + ")");
        }
        this.hourlyBaseRate = Objects.requireNonNull(b.hourlyBaseRate, "hourlyBaseRate cannot be null");
        if (this.hourlyBaseRate.isNegative()) {
            throw new IllegalArgumentException("hourlyBaseRate cannot be negative");
        }
        this.graceMinutes = b.graceMinutes;
        this.maxBreakMinutes = b.maxBreakMinutes;
    }

    private static long computeSpanMinutes(LocalTime start, LocalTime end) {
        if (end.isAfter(start)) {
            return Duration.between(start, end).toMinutes();
        }
        return Duration.between(start, LocalTime.MIDNIGHT).toMinutes()
                + 1440L
                + Duration.between(LocalTime.MIDNIGHT, end).toMinutes();
    }

    public static Builder builder(ShiftId shiftId, String name) {
        return new Builder(shiftId, name);
    }

    public ShiftId shiftId() { return shiftId; }
    public String name() { return name; }
    public LocalTime startTime() { return startTime; }
    public LocalTime endTime() { return endTime; }
    public int graceMinutes() { return graceMinutes; }
    public int maxBreakMinutes() { return maxBreakMinutes; }
    public Money hourlyBaseRate() { return hourlyBaseRate; }
    public long expectedShiftMinutes() { return computeSpanMinutes(startTime, endTime); }

    public static final class Builder {
        private final ShiftId shiftId;
        private final String name;

        @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.THREAD_CONFINED)
        private LocalTime startTime = LocalTime.of(9, 0);

        @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.THREAD_CONFINED)
        private LocalTime endTime = LocalTime.of(17, 30);

        @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.THREAD_CONFINED)
        private int graceMinutes = 15;

        @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.THREAD_CONFINED)
        private int maxBreakMinutes = 45;

        @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.THREAD_CONFINED)
        private Money hourlyBaseRate = Money.rupees(500);

        private Builder(ShiftId shiftId, String name) {
            this.shiftId = shiftId;
            this.name = name;
        }

        public Builder window(LocalTime start, LocalTime end) {
            this.startTime = start;
            this.endTime = end;
            return this;
        }

        public Builder graceMinutes(int graceMinutes) {
            this.graceMinutes = graceMinutes;
            return this;
        }

        public Builder maxBreakMinutes(int maxBreakMinutes) {
            this.maxBreakMinutes = maxBreakMinutes;
            return this;
        }

        public Builder hourlyBaseRate(Money rate) {
            this.hourlyBaseRate = rate;
            return this;
        }

        public ShiftSchedule build() {
            return new ShiftSchedule(this);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ShiftSchedule that)) return false;
        return graceMinutes == that.graceMinutes
                && maxBreakMinutes == that.maxBreakMinutes
                && shiftId.equals(that.shiftId)
                && name.equals(that.name)
                && startTime.equals(that.startTime)
                && endTime.equals(that.endTime)
                && hourlyBaseRate.equals(that.hourlyBaseRate);
    }

    @Override
    public int hashCode() {
        return Objects.hash(shiftId, name, startTime, endTime, graceMinutes, maxBreakMinutes, hourlyBaseRate);
    }
}
