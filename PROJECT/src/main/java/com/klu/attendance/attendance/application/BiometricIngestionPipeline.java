package com.klu.attendance.attendance.application;

import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.ports.PunchIngestionPort;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.Result;

import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Bounded Asynchronous Ingestion Pipeline applying explicit queue back-pressure (CO5).
 *
 * <p>Unlike unbounded {@code Executors.newFixedThreadPool}, a bounded {@link ArrayBlockingQueue}
 * converts overload into {@link AttendanceFailure.BackpressureQueueSaturated} instead of OOM.
 */
public final class BiometricIngestionPipeline implements AutoCloseable {

    private final int queueCapacity;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final PunchIngestionPort ingestionPort;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ThreadPoolExecutor internal lock")
    private final ThreadPoolExecutor executor;

    public BiometricIngestionPipeline(PunchIngestionPort ingestionPort, int workerThreads, int queueCapacity) {
        if (workerThreads < 1 || queueCapacity < 1) {
            throw new IllegalArgumentException("workerThreads and queueCapacity must be >= 1");
        }
        this.ingestionPort = Objects.requireNonNull(ingestionPort);
        this.queueCapacity = queueCapacity;
        this.executor = new ThreadPoolExecutor(
                workerThreads,
                workerThreads,
                30L,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(queueCapacity),
                new ThreadPoolExecutor.AbortPolicy());
    }

    public CompletableFuture<Result<PunchOutcome, AttendanceFailure>> submit(PunchCommand command) {
        Objects.requireNonNull(command, "command cannot be null");
        try {
            return CompletableFuture.supplyAsync(() -> ingestionPort.ingest(command), executor);
        } catch (RejectedExecutionException ex) {
            return CompletableFuture.completedFuture(
                    Result.err(new AttendanceFailure.BackpressureQueueSaturated(
                            "biometric-ingestion-pipeline", queueCapacity)));
        }
    }

    public int queueSize() {
        return executor.getQueue().size();
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
