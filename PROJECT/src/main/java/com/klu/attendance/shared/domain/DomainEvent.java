package com.klu.attendance.shared.domain;

import java.time.Instant;

/**
 * Immutable Domain Event contract published AFTER aggregate state transitions succeed (CO3 Observer safety).
 */
public interface DomainEvent {
    String eventId();
    Instant occurredAt();
    String aggregateId();
    String eventType();
}
