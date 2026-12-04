package com.klu.attendance.attendance.application;

import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.ports.PunchIngestionPort;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.Result;

import java.util.Objects;

/**
 * Decorator applying bounded retries with exponential backoff, jitter, and retry budget
 * ONLY on {@link AttendanceFailure.TransientInfrastructureFailure} (CO3 & CO4).
 *
 * <p>Does NOT retry {@link AttendanceFailure.ExpectedDomainFailure} or {@link AttendanceFailure.CircuitBreakerOpen}.
 */
public final class RetryableIngestionDecorator implements PunchIngestionPort {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final PunchIngestionPort delegate;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final RetryPolicy retryPolicy;

    public RetryableIngestionDecorator(PunchIngestionPort delegate, RetryPolicy retryPolicy) {
        this.delegate = Objects.requireNonNull(delegate);
        this.retryPolicy = Objects.requireNonNull(retryPolicy);
    }

    @Override
    public Result<PunchOutcome, AttendanceFailure> ingest(PunchCommand command) {
        Result<PunchOutcome, AttendanceFailure> lastResult = delegate.ingest(command);
        if (lastResult.isOk()) {
            retryPolicy.recordPrimarySuccessToken();
            return lastResult;
        }

        for (int attempt = 1; attempt < retryPolicy.maxAttempts(); attempt++) {
            AttendanceFailure err = switch (lastResult) {
                case Result.Err<PunchOutcome, AttendanceFailure> e -> e.error();
                case Result.Ok<PunchOutcome, AttendanceFailure> ok -> null;
            };
            if (!isRetryable(err)) {
                return lastResult;
            }
            if (!retryPolicy.tryConsumeRetryToken()) {
                return lastResult; // Retry budget exhausted: stop amplifying degraded dependency
            }
            retryPolicy.pauseBeforeRetry(attempt);
            lastResult = delegate.ingest(command);
            if (lastResult.isOk()) {
                return lastResult;
            }
        }
        return lastResult;
    }

    private static boolean isRetryable(AttendanceFailure failure) {
        return failure instanceof AttendanceFailure.UnknownTimeoutOutcome
                || failure instanceof AttendanceFailure.DependencyUnavailable;
    }
}
