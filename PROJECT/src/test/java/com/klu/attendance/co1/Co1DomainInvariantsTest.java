package com.klu.attendance.co1;

import com.klu.attendance.attendance.domain.AttendanceRecord;
import com.klu.attendance.compliance.domain.DepartmentShiftRoster;
import com.klu.attendance.shared.domain.Currency;
import com.klu.attendance.shared.domain.CurrencyMismatch;
import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;
import com.klu.attendance.shared.domain.DomainIds.DepartmentId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.PayCycleId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.Money;
import com.klu.attendance.shared.domain.WorkWindow;
import com.klu.attendance.workforce.domain.Employee;
import com.klu.attendance.workforce.domain.ShiftSchedule;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CO1 Verification Suite: Object Invariants, Exact Money, Typed IDs,
 * Half-Open WorkWindow, Defensive Copying, and Zero Public Setters.
 */
class Co1DomainInvariantsTest {

    @Test
    void moneyArithmeticIsExactWithZeroBinaryFloatDrift() {
        Money sum = Money.zero(Currency.INR);
        for (int i = 0; i < 100; i++) {
            sum = sum.plus(Money.ofMinor(10, Currency.INR));
        }
        assertEquals(Money.rupees(10), sum);
        assertEquals(Money.rupees(10).hashCode(), Money.ofMinor(1000, Currency.INR).hashCode());

        List<Money> shares = Money.rupees(100).allocate(3);
        assertEquals(3, shares.size());
        Money total = shares.stream().reduce(Money.zero(Currency.INR), Money::plus);
        assertEquals(Money.rupees(100), total);

        assertThrows(CurrencyMismatch.class,
                () -> Money.rupees(10).plus(Money.ofMinor(50, Currency.USD)));
    }

    @Test
    void halfOpenWorkWindowRejectsInvalidBoundsAndAllowsAdjacentIntervals() {
        Instant t09 = Instant.parse("2026-12-03T09:00:00Z");
        Instant t13 = Instant.parse("2026-12-03T13:00:00Z");
        Instant t17 = Instant.parse("2026-12-03T17:00:00Z");

        assertThrows(IllegalArgumentException.class, () -> WorkWindow.of(t13, t09));
        assertThrows(IllegalArgumentException.class, () -> WorkWindow.of(t09, t09));

        WorkWindow morning = WorkWindow.of(t09, t13);
        WorkWindow afternoon = WorkWindow.of(t13, t17);
        assertFalse(morning.overlapsWith(afternoon), "Half-open adjacent windows must not overlap");
        assertTrue(morning.isAdjacentTo(afternoon));
        assertTrue(morning.contains(t09));
        assertFalse(morning.contains(t13));
    }

    @Test
    void typedIdsAndPayCycleRejectInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> EmployeeId.of("   "));
        assertThrows(IllegalArgumentException.class, () -> PayCycleId.of("2026-13"));
        assertEquals(PayCycleId.of("2026-12"), PayCycleId.of("2026-12"));
    }

    @Test
    void employeeDefensiveCopyAndEntityIdentityHoldUnderMutation() {
        Set<String> mutableBadges = new HashSet<>();
        mutableBadges.add("BADGE-1");

        Employee a = new Employee(
                EmployeeId.of("EMP-101"), "Alice", DepartmentId.of("ENG"),
                ShiftId.of("DAY"), 10, mutableBadges);
        Employee b = new Employee(
                EmployeeId.of("EMP-101"), "Alice", DepartmentId.of("ENG"),
                ShiftId.of("DAY"), 10, Set.of("BADGE-1"));

        // Aliasing doorway check: mutating external set cannot affect Employee
        mutableBadges.add("ROGUE-BADGE");
        assertFalse(a.ownsBadge("ROGUE-BADGE"));
        assertThrows(UnsupportedOperationException.class, () -> a.registeredBadgeTokens().add("HACK"));

        // Entity equality check: identity stays equal across state transitions
        a.deductLeaveDays(3);
        assertEquals(7, a.remainingLeaveDays());
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }

    @Test
    void shiftScheduleBuilderEnforcesCrossFieldRules() {
        assertThrows(IllegalArgumentException.class, () -> ShiftSchedule.builder(ShiftId.of("S1"), "Invalid")
                .window(LocalTime.of(9, 0), LocalTime.of(9, 0))
                .build());
        assertThrows(IllegalArgumentException.class, () -> ShiftSchedule.builder(ShiftId.of("S1"), "Invalid")
                .window(LocalTime.of(9, 0), LocalTime.of(13, 0))
                .maxBreakMinutes(240)
                .build());
        assertThrows(IllegalArgumentException.class, () -> ShiftSchedule.builder(ShiftId.of("S1"), "Invalid")
                .hourlyBaseRate(Money.ofMinor(-100, Currency.INR))
                .build());
    }

    @Test
    void domainEntitiesExposeZeroPublicSetters() {
        List<Class<?>> entities = List.of(Employee.class, AttendanceRecord.class, DepartmentShiftRoster.class);
        for (Class<?> entity : entities) {
            List<String> setters = Arrays.stream(entity.getMethods())
                    .map(Method::getName)
                    .filter(name -> name.startsWith("set"))
                    .toList();
            assertTrue(setters.isEmpty(), entity.getSimpleName() + " leaked public setters: " + setters);
        }
    }

    @Test
    void attendanceRecordSnapshotIsIsolatedFromExternalAliasing() {
        AttendanceRecord rec = AttendanceRecord.schedule(
                AttendanceRecordId.of("ATT-1"), EmployeeId.of("EMP-1"), ShiftId.of("DAY"),
                LocalDate.of(2026, 12, 3),
                Instant.parse("2026-12-03T09:00:00Z"),
                Instant.parse("2026-12-03T17:30:00Z"));
        AttendanceRecord copy = rec.copySnapshot();
        rec.clockIn(Instant.parse("2026-12-03T09:05:00Z"), false);
        assertEquals("CHECKED_IN", rec.state().label());
        assertEquals("SCHEDULED", copy.state().label());
    }
}
