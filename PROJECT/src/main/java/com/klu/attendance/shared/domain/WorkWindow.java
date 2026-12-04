package com.klu.attendance.shared.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * VALUE OBJECT (CO1): Half-open time interval {@code [start, end)}.
 *
 * <p><b>Class Invariants:</b>
 * <ul>
 *   <li>{@code start != null && end != null}.</li>
 *   <li>{@code start.isBefore(end)} — zero-length or reversed windows cannot exist in memory.</li>
 *   <li>Half-open semantics ensure adjacent shift/work intervals sharing a boundary instant do NOT overlap.</li>
 * </ul>
 */
@DomainAnnotations.ValueObject
public record WorkWindow(Instant start, Instant end) {

    public WorkWindow {
        Objects.requireNonNull(start, "start instant cannot be null");
        Objects.requireNonNull(end, "end instant cannot be null");
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException(
                    "Invalid WorkWindow: start (" + start + ") must be strictly before end (" + end + ")");
        }
    }

    public static WorkWindow of(Instant start, Instant end) {
        return new WorkWindow(start, end);
    }

    public long durationMinutes() {
        return Duration.between(start, end).toMinutes();
    }

    public boolean overlapsWith(WorkWindow other) {
        Objects.requireNonNull(other, "other WorkWindow cannot be null");
        return this.start.isBefore(other.end) && other.start.isBefore(this.end);
    }

    public boolean isAdjacentTo(WorkWindow other) {
        Objects.requireNonNull(other, "other WorkWindow cannot be null");
        return this.end.equals(other.start) || other.end.equals(this.start);
    }

    public boolean contains(Instant instant) {
        Objects.requireNonNull(instant, "instant cannot be null");
        return !instant.isBefore(start) && instant.isBefore(end);
    }
}
