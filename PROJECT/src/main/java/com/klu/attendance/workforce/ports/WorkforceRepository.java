package com.klu.attendance.workforce.ports;

import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.workforce.domain.Employee;
import com.klu.attendance.workforce.domain.ShiftSchedule;

import java.util.List;
import java.util.Optional;

public interface WorkforceRepository {
    void saveEmployee(Employee employee);
    Optional<Employee> findEmployee(EmployeeId employeeId);
    List<Employee> findAllEmployees();

    void saveShift(ShiftSchedule shift);
    Optional<ShiftSchedule> findShift(ShiftId shiftId);
}
