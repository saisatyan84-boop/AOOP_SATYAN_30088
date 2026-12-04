package com.klu.attendance.shared.domain;

import com.klu.attendance.shared.observability.StructuredLogger;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Safe Observer Bus (CO3 & CO5):
 * <ul>
 *   <li>Dispatched strictly after aggregate mutation (post-commit semantics).</li>
 *   <li>Each listener executes inside an isolated try/catch boundary so one broken subscriber never blocks peers.</li>
 *   <li>Uses PECS ({@code Consumer<? super T>}) for type-safe event handler subscriptions.</li>
 * </ul>
 */
public final class InMemoryDomainEventBus implements DomainEventPublisher {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "CopyOnWriteArrayList thread-safety")
    private final List<Subscription<?>> subscriptions = new CopyOnWriteArrayList<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final StructuredLogger logger;

    private record Subscription<T extends DomainEvent>(Class<T> eventType, Consumer<? super T> listener) {
        void deliverIfMatching(DomainEvent event) {
            if (eventType.isInstance(event)) {
                listener.accept(eventType.cast(event));
            }
        }
    }

    public InMemoryDomainEventBus(StructuredLogger logger) {
        this.logger = Objects.requireNonNull(logger, "logger cannot be null");
    }

    public <T extends DomainEvent> void subscribe(Class<T> eventType, Consumer<? super T> listener) {
        Objects.requireNonNull(eventType, "eventType cannot be null");
        Objects.requireNonNull(listener, "listener cannot be null");
        subscriptions.add(new Subscription<>(eventType, listener));
    }

    @Override
    public void publishAll(List<? extends DomainEvent> events) {
        Objects.requireNonNull(events, "events cannot be null");
        for (DomainEvent event : List.copyOf(events)) {
            for (Subscription<?> sub : subscriptions) {
                try {
                    sub.deliverIfMatching(event);
                } catch (RuntimeException ex) {
                    logger.error("event_listener_failed", Map.of(
                            "eventId", event.eventId(),
                            "eventType", event.eventType(),
                            "error", ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage()
                    ));
                }
            }
        }
    }
}
