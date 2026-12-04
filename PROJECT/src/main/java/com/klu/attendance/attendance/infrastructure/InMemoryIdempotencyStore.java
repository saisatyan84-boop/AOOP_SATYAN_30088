package com.klu.attendance.attendance.infrastructure;

import com.klu.attendance.attendance.application.PunchOutcome;
import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.ports.IdempotencyStore;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.IdempotencyKey;
import com.klu.attendance.shared.domain.Result;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Thread-safe Idempotency Store eliminating check-then-act races via striped per-key locks (CO4 & CO5).
 *
 * <p>Only successful or deterministic expected-domain outcomes are memoized; transient failures
 * remain eligible for safe retry.
 */
public final class InMemoryIdempotencyStore implements IdempotencyStore {

    private record CachedEntry(String fingerprint, Result<PunchOutcome, AttendanceFailure> result) {
    }

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "per-key striped ReentrantLock")
    private final ConcurrentHashMap<IdempotencyKey, CachedEntry> cache = new ConcurrentHashMap<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "striped lock array")
    private final ReentrantLock[] stripes;

    public InMemoryIdempotencyStore() {
        this(64);
    }

    public InMemoryIdempotencyStore(int stripeCount) {
        if (stripeCount < 1) throw new IllegalArgumentException("stripeCount >= 1");
        this.stripes = new ReentrantLock[stripeCount];
        for (int i = 0; i < stripeCount; i++) {
            this.stripes[i] = new ReentrantLock();
        }
    }

    @Override
    public Result<PunchOutcome, AttendanceFailure> executeIdempotently(
            IdempotencyKey key,
            String payloadFingerprint,
            Supplier<Result<PunchOutcome, AttendanceFailure>> action) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(payloadFingerprint);
        Objects.requireNonNull(action);

        ReentrantLock lock = stripeFor(key);
        lock.lock();
        try {
            CachedEntry existing = cache.get(key);
            if (existing != null) {
                if (!existing.fingerprint().equals(payloadFingerprint)) {
                    return Result.err(new AttendanceFailure.DuplicateIdempotencyConflict(
                            key, "existing fingerprint differs from incoming request"));
                }
                return existing.result().map(PunchOutcome::asReplay);
            }

            Result<PunchOutcome, AttendanceFailure> computed = action.get();
            if (shouldCache(computed)) {
                cache.put(key, new CachedEntry(payloadFingerprint, computed));
            }
            return computed;
        } finally {
            lock.unlock();
        }
    }

    private static boolean shouldCache(Result<PunchOutcome, AttendanceFailure> result) {
        return switch (result) {
            case Result.Ok<PunchOutcome, AttendanceFailure> ok -> true;
            case Result.Err<PunchOutcome, AttendanceFailure> err ->
                    err.error() instanceof AttendanceFailure.ExpectedDomainFailure;
        };
    }

    private ReentrantLock stripeFor(IdempotencyKey key) {
        int idx = Math.floorMod(key.value().hashCode(), stripes.length);
        return stripes[idx];
    }
}
