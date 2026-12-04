package com.klu.attendance.payroll.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.PayCycleId;
import com.klu.attendance.shared.domain.Money;

import java.util.Objects;

/**
 * Immutable Value Object representing settled attendance compensation for an employee in a pay cycle (CO1 & CO6).
 */
@DomainAnnotations.ValueObject
public record AttendancePayStatement(
        PayCycleId payCycleId,
        EmployeeId employeeId,
        long totalWorkedMinutes,
        Money grossPay
) {
    public AttendancePayStatement {
        Objects.requireNonNull(payCycleId);
        Objects.requireNonNull(employeeId);
        Objects.requireNonNull(grossPay);
        if (totalWorkedMinutes < 0) {
            throw new IllegalArgumentException("totalWorkedMinutes cannot be negative");
        }
        if (grossPay.isNegative()) {
            throw new IllegalArgumentException("grossPay cannot be negative");
        }
    }
}
