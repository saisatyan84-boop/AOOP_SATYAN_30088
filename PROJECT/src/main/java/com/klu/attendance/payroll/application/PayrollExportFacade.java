package com.klu.attendance.payroll.application;

import com.klu.attendance.payroll.domain.AttendancePayStatement;
import com.klu.attendance.payroll.domain.OutboxMessage;
import com.klu.attendance.payroll.domain.OvertimePolicy;
import com.klu.attendance.payroll.ports.OutboxRepository;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.PayCycleId;
import com.klu.attendance.shared.domain.Money;

import java.time.Instant;
import java.util.Objects;

/**
 * FACADE PATTERN (CO3): Provides a single cohesive entry point to calculate exact minor-unit
 * attendance pay statements, stage atomic outbox messages, and relay them safely.
 */
public final class PayrollExportFacade {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final OvertimePolicy overtimePolicy;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final OutboxRepository outboxRepository;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final OutboxRelayService relayService;

    public PayrollExportFacade(
            OvertimePolicy overtimePolicy,
            OutboxRepository outboxRepository,
            OutboxRelayService relayService) {
        this.overtimePolicy = Objects.requireNonNull(overtimePolicy);
        this.outboxRepository = Objects.requireNonNull(outboxRepository);
        this.relayService = Objects.requireNonNull(relayService);
    }

    public AttendancePayStatement settleAndStage(
            PayCycleId payCycleId,
            EmployeeId employeeId,
            long totalWorkedMinutes,
            long scheduledMinutes,
            Money hourlyBaseRate,
            Instant stagedAt) {
        Money grossPay = overtimePolicy.computePay(totalWorkedMinutes, scheduledMinutes, hourlyBaseRate);
        AttendancePayStatement statement = new AttendancePayStatement(
                payCycleId, employeeId, totalWorkedMinutes, grossPay);
        outboxRepository.append(OutboxMessage.pending(payCycleId, employeeId, grossPay, stagedAt));
        return statement;
    }

    public int flushPendingDisbursements() {
        return relayService.relayPendingBatch();
    }
}
