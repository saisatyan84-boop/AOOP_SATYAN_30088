package com.klu.attendance.payroll.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.OutboxMessageId;
import com.klu.attendance.shared.domain.DomainIds.PayCycleId;
import com.klu.attendance.shared.domain.Money;

import java.time.Instant;
import java.util.Objects;

/**
 * VALUE OBJECT (CO4 & CO5): Durable outbox entry stored atomically alongside domain settlement state
 * to eliminate the Dual-Write failure window.
 */
@DomainAnnotations.ValueObject
public record OutboxMessage(
        OutboxMessageId messageId,
        PayCycleId payCycleId,
        EmployeeId employeeId,
        Money netPayable,
        OutboxStatus status,
        int dispatchAttempts,
        Instant createdAt
) {
    public enum OutboxStatus { PENDING, DISPATCHED, DEAD_LETTER }

    public OutboxMessage {
        Objects.requireNonNull(messageId);
        Objects.requireNonNull(payCycleId);
        Objects.requireNonNull(employeeId);
        Objects.requireNonNull(netPayable);
        Objects.requireNonNull(status);
        Objects.requireNonNull(createdAt);
        if (netPayable.isNegative()) {
            throw new IllegalArgumentException("netPayable cannot be negative");
        }
        if (dispatchAttempts < 0) {
            throw new IllegalArgumentException("dispatchAttempts cannot be negative");
        }
    }

    public static OutboxMessage pending(
            PayCycleId payCycleId, EmployeeId employeeId, Money netPayable, Instant createdAt) {
        return new OutboxMessage(
                OutboxMessageId.next(), payCycleId, employeeId, netPayable, OutboxStatus.PENDING, 0, createdAt);
    }

    public OutboxMessage markDispatched() {
        return new OutboxMessage(
                messageId, payCycleId, employeeId, netPayable, OutboxStatus.DISPATCHED, dispatchAttempts + 1, createdAt);
    }

    public OutboxMessage markFailedAttempt(int maxAttempts) {
        int nextAttempts = dispatchAttempts + 1;
        OutboxStatus nextStatus = nextAttempts >= maxAttempts ? OutboxStatus.DEAD_LETTER : OutboxStatus.PENDING;
        return new OutboxMessage(
                messageId, payCycleId, employeeId, netPayable, nextStatus, nextAttempts, createdAt);
    }
}
