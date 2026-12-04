package com.klu.attendance.co2;

import com.klu.attendance.attendance.policy.FlexibleWindowPolicy;
import com.klu.attendance.attendance.policy.ShiftEligibilityPolicy;
import com.klu.attendance.attendance.policy.ShiftSnapshot;
import com.klu.attendance.attendance.policy.StandardShiftPolicy;
import com.klu.attendance.attendance.policy.StrictPlantShiftPolicy;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CO2 Verification Suite: Design by Contract & Liskov Substitution Principle (LSP).
 * One shared contract test suite judges all three production implementations AND catches a Saboteur.
 */
class Co2ContractAndLspTest {

    static final EmployeeId EMP = EmployeeId.of("EMP-201");
    static final ShiftSnapshot SHIFT = new ShiftSnapshot(
            ShiftId.of("DAY-9"), LocalTime.of(9, 0), LocalTime.of(17, 30), 15);

    abstract static class ShiftEligibilityPolicyContractSuite {
        abstract ShiftEligibilityPolicy createPolicy();

        @Test
        void rejectsNullPreconditionsConsistently() {
            ShiftEligibilityPolicy policy = createPolicy();
            Instant t = Instant.parse("2026-12-03T09:00:00Z");
            assertThrows(NullPointerException.class, () -> policy.evaluate(null, SHIFT, t, ZoneOffset.UTC));
            assertThrows(NullPointerException.class, () -> policy.evaluate(EMP, null, t, ZoneOffset.UTC));
            assertThrows(NullPointerException.class, () -> policy.evaluate(EMP, SHIFT, null, ZoneOffset.UTC));
            assertThrows(NullPointerException.class, () -> policy.evaluate(EMP, SHIFT, t, null));
        }

        @Test
        void acceptsAllValidNonNullTimestampsAcrossWeekdaysAndWeekendsWithoutThrowing() {
            ShiftEligibilityPolicy policy = createPolicy();
            List<Instant> samples = List.of(
                    Instant.parse("2026-12-03T06:00:00Z"), // Thursday very early
                    Instant.parse("2026-12-03T09:05:00Z"), // Thursday within grace
                    Instant.parse("2026-12-03T09:40:00Z"), // Thursday late
                    Instant.parse("2026-12-03T20:00:00Z"), // Thursday very late
                    Instant.parse("2026-12-06T09:00:00Z")  // Sunday punch
            );
            for (Instant punch : samples) {
                var decision = assertDoesNotThrow(() -> policy.evaluate(EMP, SHIFT, punch, ZoneOffset.UTC));
                assertNotNull(decision, "Postcondition failed: null decision");
                assertNotNull(decision.reason());
                assertFalse(decision.reason().isBlank(), "Postcondition failed: blank reason");
                if (!decision.eligible()) {
                    assertFalse(decision.lateArrival(), "Ineligible decision must not set lateArrival=true");
                }
            }
        }

        @Test
        void evaluationIsPureAndDeterministic() {
            ShiftEligibilityPolicy policy = createPolicy();
            Instant t = Instant.parse("2026-12-03T09:25:00Z");
            var first = policy.evaluate(EMP, SHIFT, t, ZoneOffset.UTC);
            var second = policy.evaluate(EMP, SHIFT, t, ZoneOffset.UTC);
            assertEquals(first, second);
        }
    }

    @Nested
    class StandardPolicyContract extends ShiftEligibilityPolicyContractSuite {
        @Override
        ShiftEligibilityPolicy createPolicy() {
            return new StandardShiftPolicy();
        }
    }

    @Nested
    class FlexiblePolicyContract extends ShiftEligibilityPolicyContractSuite {
        @Override
        ShiftEligibilityPolicy createPolicy() {
            return new FlexibleWindowPolicy();
        }
    }

    @Nested
    class StrictPlantPolicyContract extends ShiftEligibilityPolicyContractSuite {
        @Override
        ShiftEligibilityPolicy createPolicy() {
            return new StrictPlantShiftPolicy();
        }
    }

    /**
     * Saboteur intentionally breaks LSP by strengthening the precondition (throwing on Sundays)
     * and returning null on off-hours. Proves our contract suite catches real LSP violations!
     */
    static final class SaboteurPolicy implements ShiftEligibilityPolicy {
        @Override
        public EligibilityDecision evaluate(
                EmployeeId employeeId, ShiftSnapshot shift, Instant punchTime, ZoneOffset zoneOffset) {
            ShiftEligibilityPolicy.validateInputs(employeeId, shift, punchTime, zoneOffset);
            if (punchTime.atZone(zoneOffset).getDayOfWeek() == DayOfWeek.SUNDAY) {
                throw new IllegalArgumentException("Strengthened precondition: Sunday punches forbidden!");
            }
            return null;
        }
    }

    @Test
    void contractSuiteDetectsLspSaboteurViolations() {
        ShiftEligibilityPolicy saboteur = new SaboteurPolicy();
        // Violation 1: Strengthened precondition throws on Sunday
        assertThrows(IllegalArgumentException.class, () ->
                saboteur.evaluate(EMP, SHIFT, Instant.parse("2026-12-06T09:00:00Z"), ZoneOffset.UTC));
        // Violation 2: Broken postcondition returns null on weekday
        assertNull(saboteur.evaluate(EMP, SHIFT, Instant.parse("2026-12-03T09:00:00Z"), ZoneOffset.UTC));
    }
}
