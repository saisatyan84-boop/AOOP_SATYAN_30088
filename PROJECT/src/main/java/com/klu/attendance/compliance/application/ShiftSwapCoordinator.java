package com.klu.attendance.compliance.application;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Deadlock-Free Shift Swap Coordinator (CO5):
 * Acquires per-employee locks strictly in canonical {@link EmployeeId#compareTo} order,
 * making circular wait (AB-BA deadlock) mathematically impossible.
 */
public final class ShiftSwapCoordinator {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap + ordered ReentrantLocks")
    private final ConcurrentHashMap<EmployeeId, ShiftId> shiftAssignments = new ConcurrentHashMap<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap")
    private final ConcurrentHashMap<EmployeeId, ReentrantLock> employeeLocks = new ConcurrentHashMap<>();

    public void registerAssignment(EmployeeId employeeId, ShiftId shiftId) {
        shiftAssignments.put(Objects.requireNonNull(employeeId), Objects.requireNonNull(shiftId));
    }

    public ShiftId shiftOf(EmployeeId employeeId) {
        return shiftAssignments.get(employeeId);
    }

    public void swapShifts(EmployeeId first, EmployeeId second) {
        Objects.requireNonNull(first);
        Objects.requireNonNull(second);
        if (first.equals(second)) {
            return;
        }
        EmployeeId low = first.compareTo(second) <= 0 ? first : second;
        EmployeeId high = first.compareTo(second) <= 0 ? second : first;

        ReentrantLock lock1 = employeeLocks.computeIfAbsent(low, id -> new ReentrantLock());
        ReentrantLock lock2 = employeeLocks.computeIfAbsent(high, id -> new ReentrantLock());

        lock1.lock();
        try {
            lock2.lock();
            try {
                ShiftId s1 = shiftAssignments.get(first);
                ShiftId s2 = shiftAssignments.get(second);
                if (s1 == null || s2 == null) {
                    throw new IllegalStateException("Both employees must have registered shift assignments");
                }
                shiftAssignments.put(first, s2);
                shiftAssignments.put(second, s1);
            } finally {
                lock2.unlock();
            }
        } finally {
            lock1.unlock();
        }
    }
}
