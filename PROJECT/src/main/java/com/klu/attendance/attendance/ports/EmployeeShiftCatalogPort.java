package com.klu.attendance.attendance.ports;

import com.klu.attendance.attendance.policy.ShiftSnapshot;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;

import java.util.Optional;

/**
 * Port isolating Attendance from Workforce bounded context internals (CO3 DIP & CO6 Bounded Contexts).
 */
public interface EmployeeShiftCatalogPort {
    Optional<ShiftSnapshot> findActiveShiftFor(EmployeeId employeeId);
}
