package com.klu.attendance.co3;

import com.klu.attendance.attendance.application.IdempotentIngestionDecorator;
import com.klu.attendance.attendance.application.MetricsIngestionDecorator;
import com.klu.attendance.attendance.application.PunchCommand;
import com.klu.attendance.attendance.application.PunchOutcome;
import com.klu.attendance.attendance.application.RetryPolicy;
import com.klu.attendance.attendance.application.RetryableIngestionDecorator;
import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.domain.AttendanceRecord;
import com.klu.attendance.attendance.infrastructure.InMemoryIdempotencyStore;
import com.klu.attendance.attendance.ports.PunchIngestionPort;
import com.klu.attendance.compliance.chain.RegularizationApprovalChain;
import com.klu.attendance.payroll.domain.OvertimePolicy;
import com.klu.attendance.shared.domain.DomainEvent;
import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.IdempotencyKey;
import com.klu.attendance.shared.domain.DomainIds.PayCycleId;
import com.klu.attendance.shared.domain.DomainIds.RegularizationId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.InMemoryDomainEventBus;
import com.klu.attendance.shared.domain.Money;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.shared.domain.WorkWindow;
import com.klu.attendance.shared.observability.MetricsRegistry;
import com.klu.attendance.shared.observability.StructuredLogger;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CO3 Verification Suite: Observable Decorator Layer Order, Honest State Machine,
 * Chain of Responsibility, Safe Observer Failure Isolation, and Functional Strategy.
 */
class Co3PatternsAndBlastRadiusTest {

    @Test
    void decoratorLayerOrderIsObservableInMetricsAndCoreCalls() {
        PunchCommand cmd = new PunchCommand(
                IdempotencyKey.of("K-ORDER-1"),
                EmployeeId.of("EMP-301"),
                Instant.parse("2026-12-03T09:00:00Z"),
                PunchCommand.PunchType.CLOCK_IN,
                "GATE-1");

        // Case A: Metrics OUTER to Retry -> 1 logical client call increments .calls ONCE
        AtomicInteger coreCallsA = new AtomicInteger();
        PunchIngestionPort flakyCoreA = c -> {
            if (coreCallsA.incrementAndGet() == 1) {
                return Result.err(new AttendanceFailure.DependencyUnavailable("db", "transient glitch"));
            }
            return Result.ok(new PunchOutcome(AttendanceRecordId.of("ATT-1"), "CHECKED_IN", false, 1, false));
        };
        MetricsRegistry metricsA = new MetricsRegistry();
        RetryPolicy policyA = new RetryPolicy(3, Duration.ZERO, Duration.ZERO, 0.0, 5, ms -> {});
        PunchIngestionPort stackA = new MetricsIngestionDecorator(
                new RetryableIngestionDecorator(
                        new IdempotentIngestionDecorator(flakyCoreA, new InMemoryIdempotencyStore()),
                        policyA),
                metricsA, "stackA");

        assertTrue(stackA.ingest(cmd).isOk());
        assertEquals(1L, metricsA.count("stackA.calls"));
        assertEquals(2, coreCallsA.get());

        // Case B: Metrics INNER to Retry -> each retry attempt increments .calls
        AtomicInteger coreCallsB = new AtomicInteger();
        PunchIngestionPort flakyCoreB = c -> {
            if (coreCallsB.incrementAndGet() == 1) {
                return Result.err(new AttendanceFailure.DependencyUnavailable("db", "transient glitch"));
            }
            return Result.ok(new PunchOutcome(AttendanceRecordId.of("ATT-1"), "CHECKED_IN", false, 1, false));
        };
        MetricsRegistry metricsB = new MetricsRegistry();
        RetryPolicy policyB = new RetryPolicy(3, Duration.ZERO, Duration.ZERO, 0.0, 5, ms -> {});
        PunchIngestionPort stackB = new RetryableIngestionDecorator(
                new MetricsIngestionDecorator(flakyCoreB, metricsB, "stackB"),
                policyB);

        assertTrue(stackB.ingest(cmd).isOk());
        assertEquals(2L, metricsB.count("stackB.calls"));
    }

    @Test
    void honestStateMachineBlocksIllegalLifecycleTransitions() {
        Instant t09 = Instant.parse("2026-12-03T09:00:00Z");
        Instant t12 = Instant.parse("2026-12-03T12:00:00Z");
        Instant t13 = Instant.parse("2026-12-03T13:00:00Z");
        Instant t18 = Instant.parse("2026-12-03T18:00:00Z");

        AttendanceRecord rec = AttendanceRecord.schedule(
                AttendanceRecordId.of("ATT-SM"), EmployeeId.of("EMP-302"), ShiftId.of("DAY"),
                LocalDate.of(2026, 12, 3), t09, t18);

        assertTrue(rec.clockOut(t18).isErr(), "Cannot clock out before clocking in");
        assertTrue(rec.clockIn(t09, false).isOk());
        assertTrue(rec.clockIn(t09, false).isErr(), "Cannot clock in twice");
        assertTrue(rec.startBreak(t12).isOk());
        assertTrue(rec.clockOut(t18).isErr(), "Cannot clock out while still OnBreak");
        assertTrue(rec.endBreak(t13).isOk());
        var out = rec.clockOut(t18);
        assertTrue(out.isOk());
        assertEquals(480L, rec.netWorkedMinutesOrZero()); // 9h gross - 1h break = 480m
    }

    @Test
    void regularizationChainEnforcesPayrollFreezeLeadAndHrRules() {
        var chain = new RegularizationApprovalChain(Set.of(PayCycleId.of("2026-11")), 540L);
        WorkWindow nineHours = WorkWindow.of(
                Instant.parse("2026-12-03T09:00:00Z"),
                Instant.parse("2026-12-03T18:00:00Z"));
        WorkWindow elevenHours = WorkWindow.of(
                Instant.parse("2026-12-03T09:00:00Z"),
                Instant.parse("2026-12-03T20:00:00Z"));

        var frozen = chain.evaluate(new RegularizationApprovalChain.RegularizationCommand(
                RegularizationId.next(), EmployeeId.of("EMP-1"), PayCycleId.of("2026-11"),
                nineHours, "Missed punch", true, true));
        assertFalse(frozen.approved());
        assertTrue(frozen.auditTrail().contains("REJECTED_BY_PAYROLL_FREEZE_GUARD"));

        var needsHr = chain.evaluate(new RegularizationApprovalChain.RegularizationCommand(
                RegularizationId.next(), EmployeeId.of("EMP-1"), PayCycleId.of("2026-12"),
                elevenHours, "Extended outage", true, false));
        assertFalse(needsHr.approved());
        assertTrue(needsHr.auditTrail().contains("REJECTED_BY_HR_COMPLIANCE"));

        var accepted = chain.evaluate(new RegularizationApprovalChain.RegularizationCommand(
                RegularizationId.next(), EmployeeId.of("EMP-1"), PayCycleId.of("2026-12"),
                elevenHours, "Extended outage", true, true));
        assertTrue(accepted.approved());
    }

    @Test
    void observerBusIsolatesFailingListenerFromSiblings() {
        InMemoryDomainEventBus bus = new InMemoryDomainEventBus(new StructuredLogger(false));
        List<String> received = new ArrayList<>();

        bus.subscribe(DomainEvent.class, evt -> { throw new RuntimeException("Broken subscriber!"); });
        bus.subscribe(DomainEvent.class, evt -> received.add(evt.eventId()));

        DomainEvent evt = new DomainEvent() {
            @Override public String eventId() { return "EVT-SAFE-1"; }
            @Override public Instant occurredAt() { return Instant.now(); }
            @Override public String aggregateId() { return "ATT-1"; }
            @Override public String eventType() { return "TestEvent"; }
        };
        assertDoesNotThrow(() -> bus.publish(evt));
        assertEquals(List.of("EVT-SAFE-1"), received);
    }

    @Test
    void functionalOvertimePolicyUsesExactIntegerMath() {
        OvertimePolicy ot = OvertimePolicy.timeAndHalfOvertime();
        // 8h regular (480m) + 2h OT (120m @ 1.5x = 3h pay) at Rs 400/hr = 11 * 400 = Rs 4400
        Money pay = ot.computePay(600L, 480L, Money.rupees(400));
        assertEquals(Money.rupees(4400), pay);
    }
}
