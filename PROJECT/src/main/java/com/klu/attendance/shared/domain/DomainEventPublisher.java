package com.klu.attendance.shared.domain;

import java.util.List;

/**
 * Port for safely publishing post-commit domain events (CO3 DIP & Observer).
 */
public interface DomainEventPublisher {
    void publishAll(List<? extends DomainEvent> events);

    default void publish(DomainEvent event) {
        publishAll(List.of(event));
    }
}
