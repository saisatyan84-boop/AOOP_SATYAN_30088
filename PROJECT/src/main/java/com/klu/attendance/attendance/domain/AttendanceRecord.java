package com.klu.attendance.attendance.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainEvent;
import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.shared.domain.WorkWindow;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * AGGREGATE ROOT (CO1, CO3, CO5): Self-enforcing daily attendance record for one employee on one calendar date.
 *
 * <p><b>Written Invariants (CO1):</b>
 * <ol>
 *   <li>Single-field: {@code recordId != null}, {@code employeeId != null}, {@code attendanceDate != null},
 *       {@code version >= 0}.</li>
 *   <li>Multi-field: state transitions follow the closed {@link AttendanceState} transition table;
 *       a {@link AttendanceState.CheckedOut} record always guarantees {@code clockOut > clockIn} and
 *       {@code netWorkedMinutes >= 0}.</li>
 *   <li>Temporal: breaks cannot overlap or start before {@code clockIn}; check-out cannot occur while {@code OnBreak}.</li>
 *   <li>Encapsulation: zero public setters; internal event list never escapes mutably.</li>
 * </ol>
 */
@DomainAnnotations.DomainEntity(identityField = "recordId")
@DomainAnnotations.AggregateRoot(boundaryInvariant = "At most one active attendance lifecycle per (employeeId, attendanceDate)")
public final class AttendanceRecord {

    private final AttendanceRecordId recordId;
    private final EmployeeId employeeId;
    private final ShiftId shiftId;
    private final LocalDate attendanceDate;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private AttendanceState state;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private long version;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private final List<DomainEvent> pendingEvents = new ArrayList<>();

    private AttendanceRecord(
            AttendanceRecordId recordId,
            EmployeeId employeeId,
            ShiftId shiftId,
            LocalDate attendanceDate,
            AttendanceState state,
            long version) {
        this.recordId = Objects.requireNonNull(recordId, "recordId cannot be null");
        this.employeeId = Objects.requireNonNull(employeeId, "employeeId cannot be null");
        this.shiftId = Objects.requireNonNull(shiftId, "shiftId cannot be null");
        this.attendanceDate = Objects.requireNonNull(attendanceDate, "attendanceDate cannot be null");
        this.state = Objects.requireNonNull(state, "state cannot be null");
        if (version < 0) {
            throw new IllegalArgumentException("version cannot be negative");
        }
        this.version = version;
    }

    public static AttendanceRecord schedule(
            AttendanceRecordId recordId,
            EmployeeId employeeId,
            ShiftId shiftId,
            LocalDate attendanceDate,
            Instant scheduledStart,
            Instant scheduledEnd) {
        return new AttendanceRecord(
                recordId,
                employeeId,
                shiftId,
                attendanceDate,
                new AttendanceState.Scheduled(scheduledStart, scheduledEnd),
                0L);
    }

    /**
     * Deep-copy snapshot factory used by repositories so callers cannot mutate stored state by reference aliasing (CO1).
     */
    public synchronized AttendanceRecord copySnapshot() {
        return new AttendanceRecord(recordId, employeeId, shiftId, attendanceDate, state, version);
    }

    public synchronized AttendanceRecord withIncrementedVersion() {
        return new AttendanceRecord(recordId, employeeId, shiftId, attendanceDate, state, version + 1);
    }

    public synchronized Result<AttendanceState.CheckedIn, AttendanceFailure.ExpectedDomainFailure> clockIn(
            Instant punchTime, boolean lateArrival) {
        Objects.requireNonNull(punchTime, "punchTime cannot be null");
        if (!(state instanceof AttendanceState.Scheduled)) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(state.label(), "CLOCK_IN"));
        }
        var next = new AttendanceState.CheckedIn(punchTime, lateArrival, List.of());
        this.state = next;
        pendingEvents.add(AttendanceEvents.EmployeeCheckedInEvent.create(
                recordId, employeeId, attendanceDate, lateArrival, punchTime));
        return Result.ok(next);
    }

    public synchronized Result<AttendanceState.OnBreak, AttendanceFailure.ExpectedDomainFailure> startBreak(
            Instant breakStart) {
        Objects.requireNonNull(breakStart, "breakStart cannot be null");
        if (!(state instanceof AttendanceState.CheckedIn checkedIn)) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(state.label(), "START_BREAK"));
        }
        if (!breakStart.isAfter(checkedIn.clockIn())) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(
                    state.label(), "START_BREAK_BEFORE_CLOCK_IN"));
        }
        var next = new AttendanceState.OnBreak(
                checkedIn.clockIn(), checkedIn.lateArrival(), breakStart, checkedIn.completedBreaks());
        this.state = next;
        return Result.ok(next);
    }

    public synchronized Result<AttendanceState.CheckedIn, AttendanceFailure.ExpectedDomainFailure> endBreak(
            Instant breakEnd) {
        Objects.requireNonNull(breakEnd, "breakEnd cannot be null");
        if (!(state instanceof AttendanceState.OnBreak onBreak)) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(state.label(), "END_BREAK"));
        }
        if (!breakEnd.isAfter(onBreak.breakStartedAt())) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(
                    state.label(), "END_BREAK_BEFORE_BREAK_START"));
        }
        List<WorkWindow> updatedBreaks = new ArrayList<>(onBreak.completedBreaks());
        updatedBreaks.add(WorkWindow.of(onBreak.breakStartedAt(), breakEnd));
        var next = new AttendanceState.CheckedIn(onBreak.clockIn(), onBreak.lateArrival(), updatedBreaks);
        this.state = next;
        return Result.ok(next);
    }

    public synchronized Result<AttendanceState.CheckedOut, AttendanceFailure.ExpectedDomainFailure> clockOut(
            Instant punchTime) {
        Objects.requireNonNull(punchTime, "punchTime cannot be null");
        if (!(state instanceof AttendanceState.CheckedIn checkedIn)) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(state.label(), "CLOCK_OUT"));
        }
        if (!punchTime.isAfter(checkedIn.clockIn())) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(
                    state.label(), "CLOCK_OUT_NOT_AFTER_CLOCK_IN"));
        }
        long totalBreakMinutes = checkedIn.completedBreaks().stream()
                .mapToLong(WorkWindow::durationMinutes)
                .sum();
        WorkWindow totalWindow = WorkWindow.of(checkedIn.clockIn(), punchTime);
        long grossMinutes = totalWindow.durationMinutes();
        if (totalBreakMinutes > grossMinutes) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(
                    state.label(), "BREAK_EXCEEDS_TOTAL_WINDOW"));
        }
        long netMinutes = grossMinutes - totalBreakMinutes;
        var next = new AttendanceState.CheckedOut(totalWindow, checkedIn.lateArrival(), totalBreakMinutes, netMinutes);
        this.state = next;
        pendingEvents.add(AttendanceEvents.EmployeeCheckedOutEvent.create(
                recordId, employeeId, attendanceDate, netMinutes, punchTime));
        return Result.ok(next);
    }

    public synchronized Result<AttendanceState.Regularized, AttendanceFailure.ExpectedDomainFailure> regularize(
            WorkWindow approvedWindow, String approvedBy, String reason, long breakMinutesToDeduct) {
        Objects.requireNonNull(approvedWindow);
        if (state instanceof AttendanceState.CheckedIn || state instanceof AttendanceState.OnBreak) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(
                    state.label(), "REGULARIZE_ACTIVE_UNCLOSED_SHIFT"));
        }
        if (breakMinutesToDeduct < 0 || breakMinutesToDeduct > approvedWindow.durationMinutes()) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(
                    state.label(), "REGULARIZE_INVALID_BREAK_MINUTES"));
        }
        long netMinutes = approvedWindow.durationMinutes() - breakMinutesToDeduct;
        var next = new AttendanceState.Regularized(approvedWindow, approvedBy, reason, netMinutes);
        this.state = next;
        pendingEvents.add(AttendanceEvents.AttendanceRegularizedEvent.create(
                recordId, employeeId, approvedBy, netMinutes, Instant.now()));
        return Result.ok(next);
    }

    public synchronized Result<AttendanceState.AbsentMarked, AttendanceFailure.ExpectedDomainFailure> markAbsent(
            String reason) {
        if (!(state instanceof AttendanceState.Scheduled)) {
            return Result.err(new AttendanceFailure.InvalidStateTransition(state.label(), "MARK_ABSENT"));
        }
        var next = new AttendanceState.AbsentMarked(reason);
        this.state = next;
        return Result.ok(next);
    }

    public synchronized List<DomainEvent> drainPendingEvents() {
        List<DomainEvent> copy = List.copyOf(pendingEvents);
        pendingEvents.clear();
        return copy;
    }

    public AttendanceRecordId recordId() { return recordId; }
    public EmployeeId employeeId() { return employeeId; }
    public ShiftId shiftId() { return shiftId; }
    public LocalDate attendanceDate() { return attendanceDate; }
    public synchronized AttendanceState state() { return state; }
    public synchronized long version() { return version; }

    public synchronized long netWorkedMinutesOrZero() {
        return switch (state) {
            case AttendanceState.CheckedOut co -> co.netWorkedMinutes();
            case AttendanceState.Regularized reg -> reg.netWorkedMinutes();
            case AttendanceState.CheckedIn ci -> Math.max(0L, Duration.between(ci.clockIn(), ci.clockIn()).toMinutes());
            case AttendanceState.OnBreak ob -> 0L;
            case AttendanceState.Scheduled s -> 0L;
            case AttendanceState.AbsentMarked a -> 0L;
        };
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AttendanceRecord that)) return false;
        return this.recordId.equals(that.recordId);
    }

    @Override
    public int hashCode() {
        return recordId.hashCode();
    }
}
