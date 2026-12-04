package com.klu.attendance.attendance.application;

import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.ports.PunchIngestionPort;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.Result;

import java.util.Objects;

/**
 * Decorator guarding downstream calls with a {@link CircuitBreaker} (CO3 & CO4).
 */
public final class CircuitBreakingIngestionDecorator implements PunchIngestionPort {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final PunchIngestionPort delegate;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final CircuitBreaker breaker;

    public CircuitBreakingIngestionDecorator(PunchIngestionPort delegate, CircuitBreaker breaker) {
        this.delegate = Objects.requireNonNull(delegate);
        this.breaker = Objects.requireNonNull(breaker);
    }

    @Override
    public Result<PunchOutcome, AttendanceFailure> ingest(PunchCommand command) {
        if (!breaker.allowCall()) {
            return Result.err(new AttendanceFailure.CircuitBreakerOpen(breaker.name()));
        }
        Result<PunchOutcome, AttendanceFailure> result = delegate.ingest(command);
        switch (result) {
            case Result.Ok<PunchOutcome, AttendanceFailure> ok -> breaker.recordSuccess();
            case Result.Err<PunchOutcome, AttendanceFailure> err -> {
                if (err.error() instanceof AttendanceFailure.TransientInfrastructureFailure) {
                    breaker.recordTransientFailure();
                } else {
                    breaker.recordSuccess(); // Expected business error does not mean dependency is down
                }
            }
        }
        return result;
    }
}
