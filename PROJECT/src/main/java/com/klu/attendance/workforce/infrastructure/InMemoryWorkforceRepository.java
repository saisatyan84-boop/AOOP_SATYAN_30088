package com.klu.attendance.workforce.infrastructure;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.workforce.domain.Employee;
import com.klu.attendance.workforce.domain.ShiftSchedule;
import com.klu.attendance.workforce.ports.WorkforceRepository;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryWorkforceRepository implements WorkforceRepository {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap")
    private final ConcurrentHashMap<EmployeeId, Employee> employees = new ConcurrentHashMap<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap")
    private final ConcurrentHashMap<ShiftId, ShiftSchedule> shifts = new ConcurrentHashMap<>();

    @Override
    public void saveEmployee(Employee employee) {
        employees.put(employee.employeeId(), employee);
    }

    @Override
    public Optional<Employee> findEmployee(EmployeeId employeeId) {
        return Optional.ofNullable(employees.get(employeeId));
    }

    @Override
    public List<Employee> findAllEmployees() {
        return List.copyOf(employees.values());
    }

    @Override
    public void saveShift(ShiftSchedule shift) {
        shifts.put(shift.shiftId(), shift);
    }

    @Override
    public Optional<ShiftSchedule> findShift(ShiftId shiftId) {
        return Optional.ofNullable(shifts.get(shiftId));
    }
}
