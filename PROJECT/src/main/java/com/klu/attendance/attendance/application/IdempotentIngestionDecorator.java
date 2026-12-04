package com.klu.attendance.attendance.application;

import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.ports.IdempotencyStore;
import com.klu.attendance.attendance.ports.PunchIngestionPort;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.Result;

import java.util.Objects;

/**
 * Decorator enforcing idempotent execution by {@link PunchCommand#idempotencyKey()} (CO3 & CO4).
 */
public final class IdempotentIngestionDecorator implements PunchIngestionPort {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final PunchIngestionPort delegate;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final IdempotencyStore idempotencyStore;

    public IdempotentIngestionDecorator(PunchIngestionPort delegate, IdempotencyStore idempotencyStore) {
        this.delegate = Objects.requireNonNull(delegate);
        this.idempotencyStore = Objects.requireNonNull(idempotencyStore);
    }

    @Override
    public Result<PunchOutcome, AttendanceFailure> ingest(PunchCommand command) {
        Objects.requireNonNull(command, "command cannot be null");
        return idempotencyStore.executeIdempotently(
                command.idempotencyKey(),
                command.fingerprint(),
                () -> delegate.ingest(command));
    }
}
