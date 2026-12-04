package com.klu.attendance.attendance.application;

import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.ports.PunchIngestionPort;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.shared.observability.MetricsRegistry;

import java.util.Objects;

/**
 * Decorator capturing latency and outcome counters around {@link PunchIngestionPort} (CO3 & CO6).
 * Layer position relative to Retry and Idempotency is directly observable in metric counts.
 */
public final class MetricsIngestionDecorator implements PunchIngestionPort {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final PunchIngestionPort delegate;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final MetricsRegistry metrics;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final String prefix;

    public MetricsIngestionDecorator(PunchIngestionPort delegate, MetricsRegistry metrics, String prefix) {
        this.delegate = Objects.requireNonNull(delegate);
        this.metrics = Objects.requireNonNull(metrics);
        this.prefix = Objects.requireNonNull(prefix);
    }

    @Override
    public Result<PunchOutcome, AttendanceFailure> ingest(PunchCommand command) {
        metrics.increment(prefix + ".calls");
        long t0 = System.nanoTime();
        Result<PunchOutcome, AttendanceFailure> result = delegate.ingest(command);
        metrics.recordLatencyNanos(prefix, System.nanoTime() - t0);
        switch (result) {
            case Result.Ok<PunchOutcome, AttendanceFailure> ok -> {
                metrics.increment(prefix + ".ok");
                if (ok.value().idempotentReplay()) {
                    metrics.increment(prefix + ".replay");
                }
            }
            case Result.Err<PunchOutcome, AttendanceFailure> err -> {
                metrics.increment(prefix + ".err");
                metrics.increment(prefix + ".err." + err.error().code());
            }
        }
        return result;
    }
}
