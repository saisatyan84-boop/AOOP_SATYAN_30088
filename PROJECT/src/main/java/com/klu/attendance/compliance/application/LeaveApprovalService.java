package com.klu.attendance.compliance.application;

import com.klu.attendance.compliance.domain.DepartmentShiftRoster;
import com.klu.attendance.compliance.ports.DepartmentRosterRepository;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.DepartmentId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.Result;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Prevents Write Skew during concurrent leave approvals without requiring database {@code SERIALIZABLE} isolation (CO5).
 *
 * <p>Uses optimistic compare-and-swap retry bounded to {@code maxOptimisticRetries} on the
 * {@link DepartmentShiftRoster} aggregate boundary.
 */
public final class LeaveApprovalService {

    public sealed interface LeaveDecision permits LeaveApproved, LeaveRejected {
    }

    public record LeaveApproved(EmployeeId employeeId, LocalDate date, int remainingRosterStaff, long rosterVersion)
            implements LeaveDecision {
    }

    public record LeaveRejected(EmployeeId employeeId, LocalDate date, String reason)
            implements LeaveDecision {
    }

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final DepartmentRosterRepository rosterRepository;

    private final int maxOptimisticRetries;

    public LeaveApprovalService(DepartmentRosterRepository rosterRepository, int maxOptimisticRetries) {
        this.rosterRepository = Objects.requireNonNull(rosterRepository);
        if (maxOptimisticRetries < 1) throw new IllegalArgumentException("maxOptimisticRetries >= 1");
        this.maxOptimisticRetries = maxOptimisticRetries;
    }

    public LeaveDecision requestLeave(
            DepartmentId departmentId, LocalDate date, ShiftId shiftId, EmployeeId employeeId) {
        Objects.requireNonNull(departmentId);
        Objects.requireNonNull(date);
        Objects.requireNonNull(shiftId);
        Objects.requireNonNull(employeeId);

        for (int attempt = 0; attempt < maxOptimisticRetries; attempt++) {
            var rosterOpt = rosterRepository.find(departmentId, date, shiftId);
            if (rosterOpt.isEmpty()) {
                return new LeaveRejected(employeeId, date, "No roster defined for department/date/shift");
            }
            DepartmentShiftRoster roster = rosterOpt.get();
            long expectedVersion = roster.version();

            if (!roster.tryGrantLeaveFor(employeeId)) {
                return new LeaveRejected(employeeId, date,
                        "Minimum staffing (" + roster.minimumRequiredStaff()
                                + ") or membership rule prevents granting leave");
            }

            Result<DepartmentShiftRoster, String> saved = rosterRepository.saveWithExpectedVersion(roster, expectedVersion);
            if (saved instanceof Result.Ok<DepartmentShiftRoster, String> ok) {
                return new LeaveApproved(employeeId, date, ok.value().activeCount(), ok.value().version());
            }
            // Optimistic version collision -> loop re-reads latest aggregate state cleanly!
        }
        return new LeaveRejected(employeeId, date, "Contention limit exceeded while updating shift roster");
    }
}
