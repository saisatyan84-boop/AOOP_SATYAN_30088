package com.klu.attendance.workforce.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.DepartmentId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.DomainIds.ZoneId;

import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * ENTITY (CO1): Employee with enduring identity ({@link EmployeeId}), zero public setters,
 * defensive copying on badge/skill collections, and self-enforcing leave balance mutations.
 *
 * <p><b>Class Invariants:</b>
 * <ul>
 *   <li>{@code employeeId != null}, {@code departmentId != null}, {@code primaryShiftId != null}.</li>
 *   <li>{@code remainingLeaveDays >= 0}.</li>
 *   <li>Equality depends strictly on {@code employeeId}, never mutable attributes.</li>
 * </ul>
 */
@DomainAnnotations.DomainEntity(identityField = "employeeId")
public final class Employee {

    public enum Status { ACTIVE, TERMINATED }
    public enum HealthRiskProfile { STANDARD, ELDERLY_OR_HEALTH_CONCERN }

    private final EmployeeId employeeId;
    private final String fullName;
    private final DepartmentId departmentId;
    private final String workRole;
    private final HealthRiskProfile healthRiskProfile;
    private final int dailyPersonalTimeMinutes;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private ShiftId primaryShiftId;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private ZoneId assignedWorkZoneId;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private int remainingLeaveDays;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private Status status;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final Set<String> registeredBadgeTokens;

    public Employee(
            EmployeeId employeeId,
            String fullName,
            DepartmentId departmentId,
            ShiftId primaryShiftId,
            int initialLeaveDays,
            Set<String> registeredBadgeTokens) {
        this(employeeId, fullName, departmentId, primaryShiftId, initialLeaveDays, registeredBadgeTokens,
                "GENERAL_STAFF", ZoneId.of("ZONE-MAIN"), HealthRiskProfile.STANDARD, 30);
    }

    public Employee(
            EmployeeId employeeId,
            String fullName,
            DepartmentId departmentId,
            ShiftId primaryShiftId,
            int initialLeaveDays,
            Set<String> registeredBadgeTokens,
            String workRole,
            ZoneId assignedWorkZoneId,
            HealthRiskProfile healthRiskProfile,
            int dailyPersonalTimeMinutes) {
        this.employeeId = Objects.requireNonNull(employeeId, "employeeId cannot be null");
        this.fullName = Objects.requireNonNull(fullName, "fullName cannot be null").trim();
        if (this.fullName.isEmpty()) {
            throw new IllegalArgumentException("Employee fullName cannot be blank");
        }
        this.departmentId = Objects.requireNonNull(departmentId, "departmentId cannot be null");
        this.primaryShiftId = Objects.requireNonNull(primaryShiftId, "primaryShiftId cannot be null");
        if (initialLeaveDays < 0) {
            throw new IllegalArgumentException("initialLeaveDays cannot be negative: " + initialLeaveDays);
        }
        this.workRole = Objects.requireNonNull(workRole, "workRole cannot be null").trim();
        if (this.workRole.isEmpty()) {
            throw new IllegalArgumentException("workRole cannot be blank");
        }
        this.assignedWorkZoneId = Objects.requireNonNull(assignedWorkZoneId, "assignedWorkZoneId cannot be null");
        this.healthRiskProfile = Objects.requireNonNull(healthRiskProfile, "healthRiskProfile cannot be null");
        if (dailyPersonalTimeMinutes < 0 || dailyPersonalTimeMinutes > 180) {
            throw new IllegalArgumentException("dailyPersonalTimeMinutes must be in [0, 180]");
        }
        this.dailyPersonalTimeMinutes = dailyPersonalTimeMinutes;
        this.remainingLeaveDays = initialLeaveDays;
        this.status = Status.ACTIVE;

        Objects.requireNonNull(registeredBadgeTokens, "registeredBadgeTokens cannot be null");
        Set<String> cleaned = new HashSet<>();
        for (String token : registeredBadgeTokens) {
            if (token == null || token.isBlank()) {
                throw new IllegalArgumentException("Badge token cannot be null or blank");
            }
            cleaned.add(token.trim());
        }
        this.registeredBadgeTokens = Collections.unmodifiableSet(cleaned);
    }

    public EmployeeId employeeId() { return employeeId; }
    public String fullName() { return fullName; }
    public DepartmentId departmentId() { return departmentId; }
    public String workRole() { return workRole; }
    public HealthRiskProfile healthRiskProfile() { return healthRiskProfile; }
    public int dailyPersonalTimeMinutes() { return dailyPersonalTimeMinutes; }

    public synchronized ShiftId primaryShiftId() { return primaryShiftId; }
    public synchronized ZoneId assignedWorkZoneId() { return assignedWorkZoneId; }
    public synchronized int remainingLeaveDays() { return remainingLeaveDays; }
    public synchronized Status status() { return status; }
    public synchronized boolean isActive() { return status == Status.ACTIVE; }

    public synchronized void assignWorkZone(ZoneId newZoneId) {
        ensureActive();
        this.assignedWorkZoneId = Objects.requireNonNull(newZoneId, "newZoneId cannot be null");
    }

    public Set<String> registeredBadgeTokens() {
        return registeredBadgeTokens; // already unmodifiable copy of immutable Strings
    }

    public boolean ownsBadge(String badgeToken) {
        return badgeToken != null && registeredBadgeTokens.contains(badgeToken.trim());
    }

    public synchronized void reassignShift(ShiftId newShiftId) {
        ensureActive();
        this.primaryShiftId = Objects.requireNonNull(newShiftId, "newShiftId cannot be null");
    }

    public synchronized void deductLeaveDays(int days) {
        ensureActive();
        if (days <= 0) {
            throw new IllegalArgumentException("days to deduct must be >= 1, got: " + days);
        }
        if (remainingLeaveDays < days) {
            throw new IllegalStateException("Insufficient leave balance for " + employeeId
                    + ": requested=" + days + ", available=" + remainingLeaveDays);
        }
        this.remainingLeaveDays -= days;
    }

    /**
     * Saga compensation helper restoring previously deducted leave days (CO4).
     */
    public synchronized void creditLeaveDays(int days) {
        if (days <= 0) {
            throw new IllegalArgumentException("days to credit must be >= 1, got: " + days);
        }
        this.remainingLeaveDays += days;
    }

    public synchronized void terminate() {
        this.status = Status.TERMINATED;
    }

    private void ensureActive() {
        if (status != Status.ACTIVE) {
            throw new IllegalStateException("Employee " + employeeId + " is TERMINATED and cannot mutate state");
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Employee other)) return false;
        return this.employeeId.equals(other.employeeId);
    }

    @Override
    public int hashCode() {
        return employeeId.hashCode();
    }
}
