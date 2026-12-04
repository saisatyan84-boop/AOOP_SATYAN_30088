package com.klu.attendance.compliance.infrastructure;

import com.klu.attendance.compliance.domain.DepartmentShiftRoster;
import com.klu.attendance.compliance.ports.DepartmentRosterRepository;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.DepartmentId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.Result;

import java.time.LocalDate;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public final class InMemoryDepartmentRosterRepository implements DepartmentRosterRepository {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap atomic compute")
    private final ConcurrentHashMap<String, DepartmentShiftRoster> store = new ConcurrentHashMap<>();

    private static String key(DepartmentId dept, LocalDate date, ShiftId shiftId) {
        return dept.value() + "|" + date + "|" + shiftId.value();
    }

    @Override
    public void saveNew(DepartmentShiftRoster roster) {
        store.put(roster.rosterKey(), roster.copySnapshot());
    }

    @Override
    public Optional<DepartmentShiftRoster> find(DepartmentId departmentId, LocalDate date, ShiftId shiftId) {
        DepartmentShiftRoster found = store.get(key(departmentId, date, shiftId));
        return found == null ? Optional.empty() : Optional.of(found.copySnapshot());
    }

    @Override
    public Result<DepartmentShiftRoster, String> saveWithExpectedVersion(
            DepartmentShiftRoster roster, long expectedVersion) {
        AtomicReference<Result<DepartmentShiftRoster, String>> resultRef = new AtomicReference<>();
        store.compute(roster.rosterKey(), (k, existing) -> {
            if (existing == null) {
                resultRef.set(Result.err("Roster not found: " + k));
                return null;
            }
            if (existing.version() != expectedVersion) {
                resultRef.set(Result.err("Version conflict on " + k + ": expected=" + expectedVersion
                        + ", actual=" + existing.version()));
                return existing;
            }
            DepartmentShiftRoster updated = roster.withIncrementedVersion();
            resultRef.set(Result.ok(updated.copySnapshot()));
            return updated;
        });
        return resultRef.get();
    }
}
