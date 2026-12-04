package com.klu.attendance.co4;

import com.klu.attendance.attendance.application.CircuitBreaker;
import com.klu.attendance.attendance.application.CircuitBreakingIngestionDecorator;
import com.klu.attendance.attendance.application.IdempotentIngestionDecorator;
import com.klu.attendance.attendance.application.PunchCommand;
import com.klu.attendance.attendance.application.PunchOutcome;
import com.klu.attendance.attendance.application.RetryPolicy;
import com.klu.attendance.attendance.application.RetryableIngestionDecorator;
import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.infrastructure.InMemoryIdempotencyStore;
import com.klu.attendance.attendance.ports.PunchIngestionPort;
import com.klu.attendance.payroll.application.OutboxRelayService;
import com.klu.attendance.payroll.application.PayrollCycleClosingSaga;
import com.klu.attendance.payroll.domain.OutboxMessage;
import com.klu.attendance.payroll.infrastructure.IdempotentPayrollGatewayAdapter;
import com.klu.attendance.payroll.infrastructure.InMemoryOutboxRepository;
import com.klu.attendance.payroll.ports.PayrollGatewayPort;
import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.IdempotencyKey;
import com.klu.attendance.shared.domain.DomainIds.PayCycleId;
import com.klu.attendance.shared.domain.Money;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.shared.observability.MetricsRegistry;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CO4 Verification Suite: Timeouts as Unknown Outcomes, Idempotency, Bounded Retries & Budgets,
 * Circuit Breakers, Saga Compensation, Outbox Pattern, and 30% Fault-Injection Chaos Test.
 */
class Co4ResilienceAndChaosTest {

    @Test
    void idempotencyStoreDeduplicatesTimeoutsAndRejectsPayloadTampering() {
        AtomicInteger sideEffects = new AtomicInteger();
        PunchIngestionPort core = cmd -> {
            sideEffects.incrementAndGet();
            return Result.ok(new PunchOutcome(AttendanceRecordId.of("ATT-99"), "CHECKED_IN", false, 1, false));
        };
        PunchIngestionPort idempotent = new IdempotentIngestionDecorator(core, new InMemoryIdempotencyStore());

        PunchCommand cmd = new PunchCommand(
                IdempotencyKey.of("KEY-1"), EmployeeId.of("EMP-401"),
                Instant.parse("2026-12-03T09:00:00Z"), PunchCommand.PunchType.CLOCK_IN, "GATE-1");

        var first = idempotent.ingest(cmd);
        var replay = idempotent.ingest(cmd);
        assertTrue(first.isOk());
        assertTrue(replay.isOk());
        assertEquals(1, sideEffects.get());
        assertTrue(((Result.Ok<PunchOutcome, AttendanceFailure>) replay).value().idempotentReplay());

        PunchCommand differentPayloadSameKey = new PunchCommand(
                IdempotencyKey.of("KEY-1"), EmployeeId.of("EMP-401"),
                Instant.parse("2026-12-03T18:00:00Z"), PunchCommand.PunchType.CLOCK_OUT, "GATE-1");
        var conflict = idempotent.ingest(differentPayloadSameKey);
        assertTrue(conflict.isErr());
        assertInstanceOf(AttendanceFailure.DuplicateIdempotencyConflict.class,
                ((Result.Err<PunchOutcome, AttendanceFailure>) conflict).error());
    }

    @Test
    void retryBudgetStopsStormAndCircuitBreakerTransitionsStatesCleanly() {
        var mutableClock = new Clock() {
            private Instant now = Instant.parse("2026-12-03T09:00:00Z");
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return now; }
            void advance(Duration d) { now = now.plus(d); }
        };

        CircuitBreaker breaker = new CircuitBreaker("payroll-gw", 2, Duration.ofSeconds(10), mutableClock);
        RetryPolicy budgetPolicy = new RetryPolicy(5, Duration.ZERO, Duration.ZERO, 0.0, 2, ms -> {});

        AtomicInteger backendHits = new AtomicInteger();
        PunchIngestionPort alwaysDown = cmd -> {
            backendHits.incrementAndGet();
            return Result.err(new AttendanceFailure.DependencyUnavailable("payroll-gw", "503"));
        };
        PunchIngestionPort guarded = new RetryableIngestionDecorator(
                new CircuitBreakingIngestionDecorator(alwaysDown, breaker), budgetPolicy);

        PunchCommand cmd = new PunchCommand(
                IdempotencyKey.of("KEY-CB"), EmployeeId.of("EMP-402"),
                Instant.parse("2026-12-03T09:00:00Z"), PunchCommand.PunchType.CLOCK_IN, "GATE-1");

        var res = guarded.ingest(cmd);
        assertTrue(res.isErr());
        assertEquals(CircuitBreaker.State.OPEN, breaker.state());
        assertEquals(2, backendHits.get(), "Breaker trips at 2 failures and fast-fails subsequent retry attempts");

        // Advance past cooldown -> HALF_OPEN -> recovery closes circuit
        mutableClock.advance(Duration.ofSeconds(11));
        assertEquals(CircuitBreaker.State.HALF_OPEN, breaker.state());
        assertTrue(breaker.allowCall());
        breaker.recordSuccess();
        assertEquals(CircuitBreaker.State.CLOSED, breaker.state());
    }

    @Test
    void sagaCompensatesFrozenCycleAndBudgetWhenRemoteAckFails() {
        InMemoryOutboxRepository outbox = new InMemoryOutboxRepository();
        PayrollCycleClosingSaga saga = new PayrollCycleClosingSaga(
                Money.rupees(50000),
                outbox,
                (cycleId, total) -> Result.err("Remote compliance webhook 500"));

        PayCycleId cycle = PayCycleId.of("2026-12");
        var outcome = saga.closePayCycle(cycle, EmployeeId.of("EMP-403"), Money.rupees(12000), Instant.now());

        assertFalse(outcome.committed());
        assertFalse(saga.isCycleFrozen(cycle), "Compensation must unfreeze cycle");
        assertEquals(Money.rupees(50000), saga.availableOvertimeBudget(), "Compensation must restore budget");
        assertTrue(outbox.findAll().isEmpty(), "Failed saga must not append outbox entries");
        assertTrue(outcome.executedSteps().contains("COMPENSATE2_RELEASE_BUDGET:₹12000.00"));
        assertTrue(outcome.executedSteps().contains("COMPENSATE1_UNFREEZE_CYCLE:2026-12"));
    }

    @Test
    void outboxAndIdempotentConsumerSurviveMidBatchCrashWithZeroDoubleCredits() {
        InMemoryOutboxRepository outbox = new InMemoryOutboxRepository();
        for (int i = 1; i <= 10; i++) {
            outbox.append(OutboxMessage.pending(
                    PayCycleId.of("2026-12"), EmployeeId.of("EMP-" + i), Money.rupees(1000), Instant.now()));
        }

        IdempotentPayrollGatewayAdapter realConsumer = new IdempotentPayrollGatewayAdapter();
        AtomicInteger callSeq = new AtomicInteger();
        PayrollGatewayPort crashingMidBatchGateway = msg -> {
            int n = callSeq.incrementAndGet();
            var ack = realConsumer.creditPayroll(msg); // credit succeeds on ERP side
            if (n == 5) {
                // Simulate network timeout AFTER ERP committed credit #5 -> relay thinks it failed!
                return Result.err(new PayrollGatewayPort.DispatchError.TimeoutUnknown("Lost ACK mid-batch"));
            }
            return ack;
        };

        OutboxRelayService relay = new OutboxRelayService(outbox, crashingMidBatchGateway, new MetricsRegistry(), 3);
        int batch1 = relay.relayPendingBatch(); // 9 marked dispatched, #5 remained PENDING due to unknown timeout
        assertEquals(9, batch1);
        int batch2 = relay.relayPendingBatch(); // retries #5 cleanly
        assertEquals(1, batch2);

        // Even though #5 hit ERP twice, idempotent consumer guaranteed strictly 10 unique disbursements!
        assertEquals(10, realConsumer.uniqueDisbursementCount());
        assertTrue(outbox.findPending().isEmpty());
    }

    @Test
    void chaosTestInjects30PercentFailuresAcrossThreeModesWithZeroDuplicates() {
        // 30% fault injection across 3 modes (10% post-commit timeout, 10% transient 503, 10% relay redelivery)
        InMemoryIdempotencyStore idempotencyStore = new InMemoryIdempotencyStore();
        InMemoryOutboxRepository outbox = new InMemoryOutboxRepository();
        IdempotentPayrollGatewayAdapter erpConsumer = new IdempotentPayrollGatewayAdapter();
        Map<EmployeeId, Integer> punchCommitCount = new HashMap<>();

        PunchIngestionPort chaosCore = cmd -> {
            int idx = Integer.parseInt(cmd.employeeId().value().substring(4));
            // Mode 1 (10%): transient failure BEFORE commit (idx % 10 == 1)
            if (idx % 10 == 1 && punchCommitCount.getOrDefault(cmd.employeeId(), 0) == 0) {
                // Use deterministic attempt tracking via first-hit simulation
                if (Math.abs(cmd.hashCode()) >= 0) {
                    punchCommitCount.put(cmd.employeeId(), -1); // marker: failed transiently once
                    return Result.err(new AttendanceFailure.DependencyUnavailable("storage", "transient-10%"));
                }
            }
            // Commit attendance + stage outbox atomically
            int committed = Math.max(0, punchCommitCount.getOrDefault(cmd.employeeId(), 0)) + 1;
            punchCommitCount.put(cmd.employeeId(), committed);
            outbox.append(OutboxMessage.pending(
                    PayCycleId.of("2026-12"), cmd.employeeId(), Money.rupees(500), cmd.timestamp()));
            return Result.ok(new PunchOutcome(
                    AttendanceRecordId.of("ATT-" + idx), "CHECKED_IN", false, 1L, false));
        };

        // Wrap idempotency INSIDE retry, and inject Mode 2 (10% post-commit timeout) AFTER idempotency caches
        AtomicInteger postCommitFaultGate = new AtomicInteger();
        PunchIngestionPort idempotentLayer = new IdempotentIngestionDecorator(chaosCore, idempotencyStore);
        PunchIngestionPort postCommitTimeoutInjector = cmd -> {
            Result<PunchOutcome, AttendanceFailure> res = idempotentLayer.ingest(cmd);
            int idx = Integer.parseInt(cmd.employeeId().value().substring(4));
            if (idx % 10 == 2 && postCommitFaultGate.incrementAndGet() % 2 == 1 && res.isOk()) {
                return Result.err(new AttendanceFailure.UnknownTimeoutOutcome("edge-gw", "post-commit-timeout-10%"));
            }
            return res;
        };

        RetryPolicy policy = new RetryPolicy(4, Duration.ZERO, Duration.ZERO, 0.0, 50, ms -> {});
        PunchIngestionPort resilient = new RetryableIngestionDecorator(postCommitTimeoutInjector, policy);

        // Mode 3 (10%): relay redelivery failure on every 10th outbox dispatch
        AtomicInteger relayAttempts = new AtomicInteger();
        PayrollGatewayPort chaosRelayGateway = msg -> {
            var res = erpConsumer.creditPayroll(msg);
            if (relayAttempts.incrementAndGet() % 10 == 3) {
                return Result.err(new PayrollGatewayPort.DispatchError.TransientFailure("relay-drop-10%"));
            }
            return res;
        };
        OutboxRelayService relay = new OutboxRelayService(outbox, chaosRelayGateway, new MetricsRegistry(), 5);

        for (int i = 1; i <= 100; i++) {
            PunchCommand cmd = new PunchCommand(
                    IdempotencyKey.of("CHAOS-" + i),
                    EmployeeId.of("EMP-" + i),
                    Instant.parse("2026-12-03T09:00:00Z"),
                    PunchCommand.PunchType.CLOCK_IN,
                    "GATE-CHAOS");
            Result<PunchOutcome, AttendanceFailure> r = resilient.ingest(cmd);
            assertTrue(r.isOk(), "Employee " + i + " failed under chaos: " + r);
        }

        // Flush outbox until empty (surviving Mode 3 relay drops)
        while (!outbox.findPending().isEmpty()) {
            relay.relayPendingBatch();
        }

        // Invariant under 30% chaos: EVERY employee committed exactly ONCE and paid ONCE!
        for (int i = 1; i <= 100; i++) {
            assertEquals(1, punchCommitCount.get(EmployeeId.of("EMP-" + i)),
                    "Double commit detected for EMP-" + i);
        }
        assertEquals(100, erpConsumer.uniqueDisbursementCount());
    }
}
