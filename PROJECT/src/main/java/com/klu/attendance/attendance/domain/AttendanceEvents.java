package com.klu.attendance.attendance.domain;

import com.klu.attendance.shared.domain.DomainEvent;
import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Immutable Domain Events emitted by {@link AttendanceRecord} (CO3).
 */
public final class AttendanceEvents {
    private AttendanceEvents() {
    }

    public record EmployeeCheckedInEvent(
            String eventId,
            Instant occurredAt,
            AttendanceRecordId recordId,
            EmployeeId employeeId,
            LocalDate attendanceDate,
            boolean lateArrival
    ) implements DomainEvent {
        public static EmployeeCheckedInEvent create(
                AttendanceRecordId recordId, EmployeeId employeeId, LocalDate date, boolean lateArrival, Instant at) {
            return new EmployeeCheckedInEvent("EVT-" + UUID.randomUUID(), at, recordId, employeeId, date, lateArrival);
        }

        @Override public String aggregateId() { return recordId.value(); }
        @Override public String eventType() { return "EmployeeCheckedIn"; }
    }

    public record EmployeeCheckedOutEvent(
            String eventId,
            Instant occurredAt,
            AttendanceRecordId recordId,
            EmployeeId employeeId,
            LocalDate attendanceDate,
            long netWorkedMinutes
    ) implements DomainEvent {
        public static EmployeeCheckedOutEvent create(
                AttendanceRecordId recordId, EmployeeId employeeId, LocalDate date, long netMinutes, Instant at) {
            return new EmployeeCheckedOutEvent("EVT-" + UUID.randomUUID(), at, recordId, employeeId, date, netMinutes);
        }

        @Override public String aggregateId() { return recordId.value(); }
        @Override public String eventType() { return "EmployeeCheckedOut"; }
    }

    public record AttendanceRegularizedEvent(
            String eventId,
            Instant occurredAt,
            AttendanceRecordId recordId,
            EmployeeId employeeId,
            String approvedBy,
            long netWorkedMinutes
    ) implements DomainEvent {
        public static AttendanceRegularizedEvent create(
                AttendanceRecordId recordId, EmployeeId employeeId, String approvedBy, long netMinutes, Instant at) {
            return new AttendanceRegularizedEvent("EVT-" + UUID.randomUUID(), at, recordId, employeeId, approvedBy, netMinutes);
        }

        @Override public String aggregateId() { return recordId.value(); }
        @Override public String eventType() { return "AttendanceRegularized"; }
    }
}
