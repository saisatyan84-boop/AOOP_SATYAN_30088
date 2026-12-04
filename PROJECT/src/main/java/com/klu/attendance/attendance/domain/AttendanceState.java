package com.klu.attendance.attendance.domain;

import com.klu.attendance.shared.domain.WorkWindow;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Honest State Machine for employee attendance lifecycle (CO1 & CO3).
 *
 * <p>Replaces error-prone boolean flags ({@code isPresent}, {@code isOnBreak}, {@code isRegularized})
 * with a closed sealed hierarchy so illegal state combinations are unrepresentable at compile time.
 */
public sealed interface AttendanceState permits
        AttendanceState.Scheduled,
        AttendanceState.CheckedIn,
        AttendanceState.OnBreak,
        AttendanceState.CheckedOut,
        AttendanceState.Regularized,
        AttendanceState.AbsentMarked {

    String label();

    record Scheduled(Instant scheduledStart, Instant scheduledEnd) implements AttendanceState {
        public Scheduled {
            Objects.requireNonNull(scheduledStart);
            Objects.requireNonNull(scheduledEnd);
            if (!scheduledStart.isBefore(scheduledEnd)) {
                throw new IllegalArgumentException("scheduledStart must be before scheduledEnd");
            }
        }

        @Override
        public String label() { return "SCHEDULED"; }
    }

    record CheckedIn(Instant clockIn, boolean lateArrival, List<WorkWindow> completedBreaks) implements AttendanceState {
        public CheckedIn {
            Objects.requireNonNull(clockIn);
            completedBreaks = List.copyOf(Objects.requireNonNull(completedBreaks));
        }

        @Override
        public String label() { return "CHECKED_IN"; }
    }

    record OnBreak(Instant clockIn, boolean lateArrival, Instant breakStartedAt, List<WorkWindow> completedBreaks)
            implements AttendanceState {
        public OnBreak {
            Objects.requireNonNull(clockIn);
            Objects.requireNonNull(breakStartedAt);
            if (breakStartedAt.isBefore(clockIn)) {
                throw new IllegalArgumentException("breakStartedAt cannot precede clockIn");
            }
            completedBreaks = List.copyOf(Objects.requireNonNull(completedBreaks));
        }

        @Override
        public String label() { return "ON_BREAK"; }
    }

    record CheckedOut(WorkWindow workWindow, boolean lateArrival, long totalBreakMinutes, long netWorkedMinutes)
            implements AttendanceState {
        public CheckedOut {
            Objects.requireNonNull(workWindow);
            if (totalBreakMinutes < 0 || netWorkedMinutes < 0) {
                throw new IllegalArgumentException("Durations cannot be negative");
            }
            if (totalBreakMinutes > workWindow.durationMinutes()) {
                throw new IllegalArgumentException("totalBreakMinutes cannot exceed total workWindow duration");
            }
        }

        @Override
        public String label() { return "CHECKED_OUT"; }
    }

    record Regularized(WorkWindow approvedWindow, String approvedBy, String reason, long netWorkedMinutes)
            implements AttendanceState {
        public Regularized {
            Objects.requireNonNull(approvedWindow);
            if (approvedBy == null || approvedBy.isBlank()) {
                throw new IllegalArgumentException("approvedBy cannot be blank");
            }
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("reason cannot be blank");
            }
            if (netWorkedMinutes < 0 || netWorkedMinutes > approvedWindow.durationMinutes()) {
                throw new IllegalArgumentException("Invalid netWorkedMinutes: " + netWorkedMinutes);
            }
        }

        @Override
        public String label() { return "REGULARIZED"; }
    }

    record AbsentMarked(String reason) implements AttendanceState {
        public AbsentMarked {
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("Absence reason cannot be blank");
            }
        }

        @Override
        public String label() { return "ABSENT"; }
    }
}
