package com.klu.attendance.workforce.application;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.workforce.domain.Employee;
import com.klu.attendance.workforce.domain.ShiftSchedule;
import com.klu.attendance.workforce.ports.WorkforceRepository;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class WorkforceService {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final WorkforceRepository repository;

    public WorkforceService(WorkforceRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository cannot be null");
    }

    public void registerEmployee(Employee employee) {
        repository.saveEmployee(Objects.requireNonNull(employee));
    }

    public void registerShift(ShiftSchedule shift) {
        repository.saveShift(Objects.requireNonNull(shift));
    }

    public Optional<Employee> findEmployee(EmployeeId employeeId) {
        return repository.findEmployee(Objects.requireNonNull(employeeId));
    }

    public Optional<ShiftSchedule> findShift(ShiftId shiftId) {
        return repository.findShift(Objects.requireNonNull(shiftId));
    }

    public List<Employee> allEmployees() {
        return repository.findAllEmployees();
    }
}
