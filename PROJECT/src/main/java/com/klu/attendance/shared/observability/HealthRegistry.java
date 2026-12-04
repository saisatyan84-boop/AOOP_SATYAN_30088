package com.klu.attendance.shared.observability;

import com.klu.attendance.shared.domain.DomainAnnotations;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Health check registry supporting UP, DEGRADED, and DOWN statuses across subsystems (CO6).
 */
public final class HealthRegistry {

    public enum Status { UP, DEGRADED, DOWN }

    public record ComponentHealth(String component, Status status, String detail) {
        public ComponentHealth {
            Objects.requireNonNull(component);
            Objects.requireNonNull(status);
            detail = detail == null ? "" : detail;
        }
    }

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap")
    private final ConcurrentHashMap<String, Supplier<ComponentHealth>> probes = new ConcurrentHashMap<>();

    public void register(String component, Supplier<ComponentHealth> probe) {
        probes.put(Objects.requireNonNull(component), Objects.requireNonNull(probe));
    }

    public Map<String, ComponentHealth> evaluateAll() {
        return probes.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, e -> e.getValue().get()));
    }

    public Status aggregateStatus() {
        var results = evaluateAll().values();
        if (results.stream().anyMatch(h -> h.status() == Status.DOWN)) {
            return Status.DOWN;
        }
        if (results.stream().anyMatch(h -> h.status() == Status.DEGRADED)) {
            return Status.DEGRADED;
        }
        return Status.UP;
    }
}
