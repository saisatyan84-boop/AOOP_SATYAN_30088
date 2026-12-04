package com.klu.attendance.attendance.ports;

import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.domain.AttendanceRecord;
import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.Result;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceRepository {
    Optional<AttendanceRecord> findByEmployeeAndDate(EmployeeId employeeId, LocalDate date);
    Optional<AttendanceRecord> findById(AttendanceRecordId recordId);
    List<AttendanceRecord> findByDateRange(LocalDate startInclusive, LocalDate endExclusive);

    /**
     * Atomically saves the aggregate only if the stored version matches {@code expectedVersion}
     * (or creates a new record if none existed and {@code expectedVersion == -1}).
     */
    Result<AttendanceRecord, AttendanceFailure.ExpectedDomainFailure> saveWithExpectedVersion(
            AttendanceRecord record, long expectedVersion);
}
