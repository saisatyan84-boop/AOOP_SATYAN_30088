package com.klu.attendance.shared.observability;

import com.klu.attendance.shared.domain.DomainAnnotations;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.Collectors;

/**
 * Thread-safe metrics registry tracking counters and latency totals on the 4 decisions that matter (CO6).
 */
public final class MetricsRegistry {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap + LongAdder")
    private final ConcurrentHashMap<String, LongAdder> counters = new ConcurrentHashMap<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap + LongAdder")
    private final ConcurrentHashMap<String, LongAdder> latencyNanosTotal = new ConcurrentHashMap<>();

    public void increment(String name) {
        Objects.requireNonNull(name, "metric name cannot be null");
        counters.computeIfAbsent(name, k -> new LongAdder()).increment();
    }

    public void recordLatencyNanos(String operation, long nanos) {
        Objects.requireNonNull(operation);
        counters.computeIfAbsent(operation + ".count", k -> new LongAdder()).increment();
        latencyNanosTotal.computeIfAbsent(operation + ".nanos", k -> new LongAdder()).add(Math.max(0L, nanos));
    }

    public long count(String name) {
        LongAdder adder = counters.get(name);
        return adder == null ? 0L : adder.sum();
    }

    public Map<String, Long> snapshotCounters() {
        return counters.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, e -> e.getValue().sum()));
    }
}
