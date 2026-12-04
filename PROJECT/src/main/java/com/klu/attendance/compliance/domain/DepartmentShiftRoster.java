package com.klu.attendance.compliance.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.DepartmentId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;

import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * AGGREGATE ROOT (CO5): Department Shift Roster guarding cross-employee minimum staffing invariants.
 *
 * <p><b>Why this aggregate boundary exists (CO5 Write Skew):</b>
 * Enforcing "minimum N active staff on duty" at the individual {@code Employee} or {@code LeaveRequest}
 * level permits Write Skew when two employees simultaneously apply for leave under snapshot isolation.
 * Routing leave grants through {@code DepartmentShiftRoster} with optimistic versioning turns the
 * cross-row rule into a single-aggregate local invariant.
 */
@DomainAnnotations.DomainEntity(identityField = "rosterKey")
@DomainAnnotations.AggregateRoot(boundaryInvariant = "activeAssignedEmployees.size() >= minimumRequiredStaff")
public final class DepartmentShiftRoster {

    private final String rosterKey;
    private final DepartmentId departmentId;
    private final LocalDate date;
    private final ShiftId shiftId;
    private final int minimumRequiredStaff;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private final Set<EmployeeId> activeAssignedEmployees;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private long version;

    private DepartmentShiftRoster(
            DepartmentId departmentId,
            LocalDate date,
            ShiftId shiftId,
            int minimumRequiredStaff,
            Set<EmployeeId> activeAssignedEmployees,
            long version) {
        this.departmentId = Objects.requireNonNull(departmentId);
        this.date = Objects.requireNonNull(date);
        this.shiftId = Objects.requireNonNull(shiftId);
        if (minimumRequiredStaff < 1) {
            throw new IllegalArgumentException("minimumRequiredStaff must be >= 1");
        }
        Objects.requireNonNull(activeAssignedEmployees);
        if (activeAssignedEmployees.size() < minimumRequiredStaff) {
            throw new IllegalArgumentException(
                    "Initial assigned staff (" + activeAssignedEmployees.size()
                            + ") cannot be below minimumRequiredStaff (" + minimumRequiredStaff + ")");
        }
        this.rosterKey = departmentId.value() + "|" + date + "|" + shiftId.value();
        this.minimumRequiredStaff = minimumRequiredStaff;
        this.activeAssignedEmployees = new LinkedHashSet<>(activeAssignedEmployees);
        this.version = version;
    }

    public static DepartmentShiftRoster create(
            DepartmentId departmentId,
            LocalDate date,
            ShiftId shiftId,
            int minimumRequiredStaff,
            Set<EmployeeId> assignedEmployees) {
        return new DepartmentShiftRoster(departmentId, date, shiftId, minimumRequiredStaff, assignedEmployees, 0L);
    }

    public synchronized DepartmentShiftRoster copySnapshot() {
        return new DepartmentShiftRoster(
                departmentId, date, shiftId, minimumRequiredStaff, activeAssignedEmployees, version);
    }

    public synchronized DepartmentShiftRoster withIncrementedVersion() {
        return new DepartmentShiftRoster(
                departmentId, date, shiftId, minimumRequiredStaff, activeAssignedEmployees, version + 1);
    }

    /**
     * Releases an employee for leave ONLY if minimum department staffing remains satisfied.
     */
    public synchronized boolean tryGrantLeaveFor(EmployeeId employeeId) {
        Objects.requireNonNull(employeeId);
        if (!activeAssignedEmployees.contains(employeeId)) {
            return false;
        }
        if (activeAssignedEmployees.size() - 1 < minimumRequiredStaff) {
            return false;
        }
        activeAssignedEmployees.remove(employeeId);
        return true;
    }

    public synchronized void restoreStaffMember(EmployeeId employeeId) {
        activeAssignedEmployees.add(Objects.requireNonNull(employeeId));
    }

    public String rosterKey() { return rosterKey; }
    public DepartmentId departmentId() { return departmentId; }
    public LocalDate date() { return date; }
    public ShiftId shiftId() { return shiftId; }
    public int minimumRequiredStaff() { return minimumRequiredStaff; }
    public synchronized int activeCount() { return activeAssignedEmployees.size(); }
    public synchronized long version() { return version; }

    public synchronized Set<EmployeeId> assignedEmployeesSnapshot() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(activeAssignedEmployees));
    }
}
