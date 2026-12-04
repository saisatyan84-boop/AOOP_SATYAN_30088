package com.klu.attendance.payroll.application;

import com.klu.attendance.payroll.domain.OutboxMessage;
import com.klu.attendance.payroll.ports.OutboxRepository;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.PayCycleId;
import com.klu.attendance.shared.domain.Money;
import com.klu.attendance.shared.domain.Result;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SAGA WITH COMPENSATION (CO4):
 * Coordinates multi-step Pay Cycle Closing across independent subsystems:
 * <ol>
 *   <li>Step 1: Freeze {@link PayCycleId} against further attendance edits.</li>
 *   <li>Step 2: Reserve department overtime budget pool.</li>
 *   <li>Step 3: Persist {@link OutboxMessage} & trigger downstream compliance acknowledgement.</li>
 * </ol>
 * If Step 3 fails permanently, reverse compensating transactions release the reserved budget
 * and unfreeze the pay cycle so zero orphaned state remains.
 */
public final class PayrollCycleClosingSaga {

    public interface ExternalComplianceAckPort {
        Result<Void, String> notifyCycleClosed(PayCycleId cycleId, Money totalPayout);
    }

    public record SagaOutcome(boolean committed, List<String> executedSteps, String detail) {
        public SagaOutcome {
            executedSteps = List.copyOf(executedSteps);
        }
    }

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap")
    private final ConcurrentHashMap<PayCycleId, Boolean> frozenCycles = new ConcurrentHashMap<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private Money availableOvertimeBudget;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final OutboxRepository outboxRepository;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final ExternalComplianceAckPort complianceAckPort;

    public PayrollCycleClosingSaga(
            Money initialOvertimeBudget,
            OutboxRepository outboxRepository,
            ExternalComplianceAckPort complianceAckPort) {
        this.availableOvertimeBudget = Objects.requireNonNull(initialOvertimeBudget);
        if (initialOvertimeBudget.isNegative()) {
            throw new IllegalArgumentException("initialOvertimeBudget cannot be negative");
        }
        this.outboxRepository = Objects.requireNonNull(outboxRepository);
        this.complianceAckPort = Objects.requireNonNull(complianceAckPort);
    }

    public synchronized Money availableOvertimeBudget() {
        return availableOvertimeBudget;
    }

    public boolean isCycleFrozen(PayCycleId cycleId) {
        return Boolean.TRUE.equals(frozenCycles.get(cycleId));
    }

    public synchronized SagaOutcome closePayCycle(
            PayCycleId cycleId, EmployeeId employeeId, Money payoutAmount, Instant timestamp) {
        Objects.requireNonNull(cycleId);
        Objects.requireNonNull(employeeId);
        Objects.requireNonNull(payoutAmount);
        Objects.requireNonNull(timestamp);

        List<String> steps = new ArrayList<>();

        // Step 1: Freeze pay cycle
        if (Boolean.TRUE.equals(frozenCycles.putIfAbsent(cycleId, Boolean.TRUE))) {
            return new SagaOutcome(false, steps, "Pay cycle already frozen: " + cycleId);
        }
        steps.add("STEP1_FREEZE_CYCLE:" + cycleId);

        // Step 2: Reserve overtime budget
        if (availableOvertimeBudget.compareTo(payoutAmount) < 0) {
            frozenCycles.remove(cycleId);
            steps.add("COMPENSATE1_UNFREEZE_CYCLE:" + cycleId);
            return new SagaOutcome(false, steps, "Insufficient overtime budget pool");
        }
        availableOvertimeBudget = availableOvertimeBudget.minus(payoutAmount);
        steps.add("STEP2_RESERVE_BUDGET:" + payoutAmount);

        // Step 3: External compliance sign-off (potential remote failure point)
        Result<Void, String> ack = complianceAckPort.notifyCycleClosed(cycleId, payoutAmount);
        if (ack instanceof Result.Err<Void, String> err) {
            // Reverse compensation in reverse order!
            availableOvertimeBudget = availableOvertimeBudget.plus(payoutAmount);
            steps.add("COMPENSATE2_RELEASE_BUDGET:" + payoutAmount);
            frozenCycles.remove(cycleId);
            steps.add("COMPENSATE1_UNFREEZE_CYCLE:" + cycleId);
            return new SagaOutcome(false, steps, "Compensated after compliance failure: " + err.error());
        }

        // Only append to outbox once Saga local + ack preconditions pass
        outboxRepository.append(OutboxMessage.pending(cycleId, employeeId, payoutAmount, timestamp));
        steps.add("STEP3_APPEND_OUTBOX:" + employeeId);
        return new SagaOutcome(true, Collections.unmodifiableList(steps), "Pay cycle closed cleanly");
    }
}
