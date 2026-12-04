package com.klu.attendance.compliance.ports;

import com.klu.attendance.compliance.domain.DepartmentShiftRoster;
import com.klu.attendance.shared.domain.DomainIds.DepartmentId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.Result;

import java.time.LocalDate;
import java.util.Optional;

public interface DepartmentRosterRepository {
    void saveNew(DepartmentShiftRoster roster);
    Optional<DepartmentShiftRoster> find(DepartmentId departmentId, LocalDate date, ShiftId shiftId);
    Result<DepartmentShiftRoster, String> saveWithExpectedVersion(DepartmentShiftRoster roster, long expectedVersion);
}
