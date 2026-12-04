package com.klu.attendance.shared.domain;

import java.util.Map;
import java.util.Objects;

/**
 * JAVA MEMORY MODEL & SAFE PUBLICATION (CO5):
 * Publishes immutable policy/config snapshots across reader threads using a {@code volatile}
 * reference to an unmodifiable map, establishing a strict happens-before edge without locking reads.
 */
public final class RosterSnapshotPublisher<K, V> {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "volatile immutable snapshot swap")
    private volatile Map<K, V> currentSnapshot = Map.of();

    public void publishSnapshot(Map<K, V> nextEntries) {
        Objects.requireNonNull(nextEntries, "nextEntries cannot be null");
        this.currentSnapshot = Map.copyOf(nextEntries);
    }

    public Map<K, V> readSnapshot() {
        return currentSnapshot;
    }
}
