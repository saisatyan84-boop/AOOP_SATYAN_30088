package com.klu.attendance.attendance.application;

import com.klu.attendance.shared.domain.DomainAnnotations;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded Retry Policy with exponential backoff, jitter, and a Retry Budget (CO4).
 *
 * <p>Prevents retry storms against degraded downstream dependencies by bounding BOTH
 * per-request attempts and global retry ratio via a token-bucket budget.
 */
public final class RetryPolicy {

    @FunctionalInterface
    public interface SleepStrategy {
        void sleepMillis(long millis) throws InterruptedException;
    }

    private final int maxAttempts;
    private final long baseDelayMillis;
    private final long maxDelayMillis;
    private final double jitterFactor;
    private final int maxRetryBudgetTokens;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "AtomicInteger CAS")
    private final AtomicInteger retryBudgetTokens;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final SleepStrategy sleeper;

    public RetryPolicy(
            int maxAttempts,
            Duration baseDelay,
            Duration maxDelay,
            double jitterFactor,
            int initialBudgetTokens,
            SleepStrategy sleeper) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be >= 1");
        }
        Objects.requireNonNull(baseDelay);
        Objects.requireNonNull(maxDelay);
        if (baseDelay.isNegative() || maxDelay.isNegative() || maxDelay.compareTo(baseDelay) < 0) {
            throw new IllegalArgumentException("Invalid base/max delay bounds");
        }
        if (jitterFactor < 0.0 || jitterFactor > 1.0) {
            throw new IllegalArgumentException("jitterFactor must be in [0.0, 1.0]");
        }
        if (initialBudgetTokens < 0) {
            throw new IllegalArgumentException("initialBudgetTokens cannot be negative");
        }
        this.maxAttempts = maxAttempts;
        this.baseDelayMillis = baseDelay.toMillis();
        this.maxDelayMillis = maxDelay.toMillis();
        this.jitterFactor = jitterFactor;
        this.maxRetryBudgetTokens = Math.max(1, initialBudgetTokens);
        this.retryBudgetTokens = new AtomicInteger(initialBudgetTokens);
        this.sleeper = Objects.requireNonNull(sleeper);
    }

    public int maxAttempts() { return maxAttempts; }
    public int availableBudget() { return retryBudgetTokens.get(); }

    public void recordPrimarySuccessToken() {
        retryBudgetTokens.updateAndGet(cur -> Math.min(maxRetryBudgetTokens, cur + 1));
    }

    public boolean tryConsumeRetryToken() {
        while (true) {
            int cur = retryBudgetTokens.get();
            if (cur <= 0) {
                return false;
            }
            if (retryBudgetTokens.compareAndSet(cur, cur - 1)) {
                return true;
            }
        }
    }

    public long computeDelayMillis(int retryNumber) {
        if (retryNumber <= 0) return 0L;
        long exp = baseDelayMillis;
        for (int i = 1; i < retryNumber; i++) {
            exp = Math.min(maxDelayMillis, exp * 2);
        }
        long capped = Math.min(maxDelayMillis, exp);
        if (jitterFactor == 0.0 || capped == 0L) {
            return capped;
        }
        double delta = capped * jitterFactor;
        double min = Math.max(0.0, capped - delta);
        double max = capped + delta;
        return Math.round(ThreadLocalRandom.current().nextDouble(min, max + 0.0001));
    }

    public void pauseBeforeRetry(int retryNumber) {
        long ms = computeDelayMillis(retryNumber);
        if (ms <= 0L) return;
        try {
            sleeper.sleepMillis(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
