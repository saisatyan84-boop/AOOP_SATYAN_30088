package com.klu.attendance.payroll.infrastructure;

import com.klu.attendance.payroll.domain.OutboxMessage;
import com.klu.attendance.payroll.ports.OutboxRepository;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.OutboxMessageId;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryOutboxRepository implements OutboxRepository {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap")
    private final ConcurrentHashMap<OutboxMessageId, OutboxMessage> store = new ConcurrentHashMap<>();

    @Override
    public void append(OutboxMessage message) {
        Objects.requireNonNull(message);
        if (store.putIfAbsent(message.messageId(), message) != null) {
            throw new IllegalStateException("Duplicate outbox message id: " + message.messageId());
        }
    }

    @Override
    public List<OutboxMessage> findPending() {
        return store.values().stream()
                .filter(m -> m.status() == OutboxMessage.OutboxStatus.PENDING)
                .sorted(Comparator.comparing(OutboxMessage::createdAt))
                .toList();
    }

    @Override
    public List<OutboxMessage> findAll() {
        return List.copyOf(store.values());
    }

    @Override
    public void update(OutboxMessage updated) {
        store.put(updated.messageId(), updated);
    }

    @Override
    public boolean exists(OutboxMessageId messageId) {
        return store.containsKey(messageId);
    }
}
