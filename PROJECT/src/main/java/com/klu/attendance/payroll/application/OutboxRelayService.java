package com.klu.attendance.payroll.application;

import com.klu.attendance.payroll.domain.OutboxMessage;
import com.klu.attendance.payroll.ports.OutboxRepository;
import com.klu.attendance.payroll.ports.PayrollGatewayPort;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.shared.observability.MetricsRegistry;

import java.util.Objects;

/**
 * Transactional Outbox Relay (CO4 & CO5):
 * Relays pending outbox messages to {@link PayrollGatewayPort}, tolerating mid-batch crashes
 * and downstream transient errors without losing messages or double-crediting employees.
 */
public final class OutboxRelayService {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final OutboxRepository outboxRepository;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final PayrollGatewayPort gateway;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final MetricsRegistry metrics;

    private final int maxAttemptsPerMessage;

    public OutboxRelayService(
            OutboxRepository outboxRepository,
            PayrollGatewayPort gateway,
            MetricsRegistry metrics,
            int maxAttemptsPerMessage) {
        this.outboxRepository = Objects.requireNonNull(outboxRepository);
        this.gateway = Objects.requireNonNull(gateway);
        this.metrics = Objects.requireNonNull(metrics);
        if (maxAttemptsPerMessage < 1) {
            throw new IllegalArgumentException("maxAttemptsPerMessage must be >= 1");
        }
        this.maxAttemptsPerMessage = maxAttemptsPerMessage;
    }

    public int relayPendingBatch() {
        int dispatchedCount = 0;
        for (OutboxMessage msg : outboxRepository.findPending()) {
            Result<String, PayrollGatewayPort.DispatchError> outcome = gateway.creditPayroll(msg);
            switch (outcome) {
                case Result.Ok<String, PayrollGatewayPort.DispatchError> ok -> {
                    outboxRepository.update(msg.markDispatched());
                    metrics.increment("outbox.dispatched");
                    dispatchedCount++;
                }
                case Result.Err<String, PayrollGatewayPort.DispatchError> err -> {
                    outboxRepository.update(msg.markFailedAttempt(maxAttemptsPerMessage));
                    metrics.increment("outbox.failed");
                }
            }
        }
        return dispatchedCount;
    }
}
