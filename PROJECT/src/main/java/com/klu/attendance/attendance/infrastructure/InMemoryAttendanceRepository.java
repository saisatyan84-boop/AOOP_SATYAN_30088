package com.klu.attendance.attendance.infrastructure;

import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.domain.AttendanceRecord;
import com.klu.attendance.attendance.ports.AttendanceRepository;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.Result;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe In-Memory Repository enforcing Optimistic Concurrency Control and snapshot isolation (CO1 & CO5).
 */
public final class InMemoryAttendanceRepository implements AttendanceRepository {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap atomic compute")
    private final ConcurrentHashMap<AttendanceRecordId, AttendanceRecord> byId = new ConcurrentHashMap<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap atomic compute")
    private final ConcurrentHashMap<String, AttendanceRecordId> employeeDateIndex = new ConcurrentHashMap<>();

    private static String dateKey(EmployeeId employeeId, LocalDate date) {
        return employeeId.value() + "|" + date;
    }

    @Override
    public Optional<AttendanceRecord> findByEmployeeAndDate(EmployeeId employeeId, LocalDate date) {
        Objects.requireNonNull(employeeId);
        Objects.requireNonNull(date);
        AttendanceRecordId id = employeeDateIndex.get(dateKey(employeeId, date));
        if (id == null) {
            return Optional.empty();
        }
        return findById(id);
    }

    @Override
    public Optional<AttendanceRecord> findById(AttendanceRecordId recordId) {
        Objects.requireNonNull(recordId);
        AttendanceRecord stored = byId.get(recordId);
        return stored == null ? Optional.empty() : Optional.of(stored.copySnapshot());
    }

    @Override
    public List<AttendanceRecord> findByDateRange(LocalDate startInclusive, LocalDate endExclusive) {
        Objects.requireNonNull(startInclusive);
        Objects.requireNonNull(endExclusive);
        return byId.values().stream()
                .filter(r -> !r.attendanceDate().isBefore(startInclusive)
                        && r.attendanceDate().isBefore(endExclusive))
                .map(AttendanceRecord::copySnapshot)
                .toList();
    }

    @Override
    public Result<AttendanceRecord, AttendanceFailure.ExpectedDomainFailure> saveWithExpectedVersion(
            AttendanceRecord record, long expectedVersion) {
        Objects.requireNonNull(record);
        AtomicReference<Result<AttendanceRecord, AttendanceFailure.ExpectedDomainFailure>> outcomeRef =
                new AtomicReference<>();

        byId.compute(record.recordId(), (id, existing) -> {
            if (existing == null) {
                if (expectedVersion != -1L) {
                    outcomeRef.set(Result.err(new AttendanceFailure.OptimisticVersionConflict(
                            id, expectedVersion, -1L)));
                    return null;
                }
                AttendanceRecord persisted = record.withIncrementedVersion();
                employeeDateIndex.put(dateKey(record.employeeId(), record.attendanceDate()), id);
                outcomeRef.set(Result.ok(persisted.copySnapshot()));
                return persisted;
            }
            if (existing.version() != expectedVersion) {
                outcomeRef.set(Result.err(new AttendanceFailure.OptimisticVersionConflict(
                        id, expectedVersion, existing.version())));
                return existing;
            }
            AttendanceRecord persisted = record.withIncrementedVersion();
            outcomeRef.set(Result.ok(persisted.copySnapshot()));
            return persisted;
        });

        return outcomeRef.get();
    }
}
