package com.klu.attendance.attendance.application;

import com.klu.attendance.shared.domain.DomainAnnotations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Thread-safe Circuit Breaker state machine (CO4): {@code CLOSED -> OPEN -> HALF_OPEN -> CLOSED}.
 */
public final class CircuitBreaker {

    public enum State { CLOSED, OPEN, HALF_OPEN }

    private final String name;
    private final int failureThreshold;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final Duration openCooldown;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final Clock clock;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private State state = State.CLOSED;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private int consecutiveFailures = 0;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private Instant openedAt = Instant.EPOCH;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(this)")
    private boolean halfOpenProbeInFlight = false;

    public CircuitBreaker(String name, int failureThreshold, Duration openCooldown, Clock clock) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("CircuitBreaker name cannot be blank");
        }
        if (failureThreshold < 1) {
            throw new IllegalArgumentException("failureThreshold must be >= 1");
        }
        this.name = name;
        this.failureThreshold = failureThreshold;
        this.openCooldown = Objects.requireNonNull(openCooldown);
        this.clock = Objects.requireNonNull(clock);
    }

    public String name() { return name; }

    public synchronized State state() {
        refreshOpenTransition();
        return state;
    }

    public synchronized boolean allowCall() {
        refreshOpenTransition();
        return switch (state) {
            case CLOSED -> true;
            case OPEN -> false;
            case HALF_OPEN -> {
                if (!halfOpenProbeInFlight) {
                    halfOpenProbeInFlight = true;
                    yield true;
                }
                yield false;
            }
        };
    }

    public synchronized void recordSuccess() {
        state = State.CLOSED;
        consecutiveFailures = 0;
        halfOpenProbeInFlight = false;
    }

    public synchronized void recordTransientFailure() {
        halfOpenProbeInFlight = false;
        if (state == State.HALF_OPEN) {
            tripOpen();
            return;
        }
        consecutiveFailures++;
        if (consecutiveFailures >= failureThreshold) {
            tripOpen();
        }
    }

    private void tripOpen() {
        state = State.OPEN;
        openedAt = clock.instant();
    }

    private void refreshOpenTransition() {
        if (state == State.OPEN && !clock.instant().isBefore(openedAt.plus(openCooldown))) {
            state = State.HALF_OPEN;
            halfOpenProbeInFlight = false;
        }
    }
}
