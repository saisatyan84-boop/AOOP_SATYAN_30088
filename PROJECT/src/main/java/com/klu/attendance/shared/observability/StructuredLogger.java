package com.klu.attendance.shared.observability;

import com.klu.attendance.shared.domain.DomainAnnotations;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Structured logger emitting immutable key-value audit records for observability (CO6).
 */
public final class StructuredLogger {

    public enum Level { INFO, WARN, ERROR }

    public record LogEntry(Instant timestamp, Level level, String event, Map<String, String> fields) {
        public LogEntry {
            Objects.requireNonNull(timestamp);
            Objects.requireNonNull(level);
            Objects.requireNonNull(event);
            fields = Map.copyOf(fields);
        }

        public String toJsonLine() {
            String fieldJson = fields.entrySet().stream()
                    .map(e -> "\"" + escape(e.getKey()) + "\":\"" + escape(e.getValue()) + "\"")
                    .collect(Collectors.joining(","));
            return String.format("{\"ts\":\"%s\",\"level\":\"%s\",\"event\":\"%s\",\"fields\":{%s}}",
                    timestamp, level, escape(event), fieldJson);
        }

        private static String escape(String s) {
            return s.replace("\\", "\\\\").replace("\"", "\\\"");
        }
    }

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "synchronized(entries)")
    private final List<LogEntry> entries = new ArrayList<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final boolean echoToStdout;

    public StructuredLogger(boolean echoToStdout) {
        this.echoToStdout = echoToStdout;
    }

    public void info(String event, Map<String, String> fields) {
        record(Level.INFO, event, fields);
    }

    public void warn(String event, Map<String, String> fields) {
        record(Level.WARN, event, fields);
    }

    public void error(String event, Map<String, String> fields) {
        record(Level.ERROR, event, fields);
    }

    private void record(Level level, String event, Map<String, String> fields) {
        Map<String, String> safe = new LinkedHashMap<>();
        if (fields != null) {
            fields.forEach((k, v) -> safe.put(String.valueOf(k), String.valueOf(v)));
        }
        LogEntry entry = new LogEntry(Instant.now(), level, event, safe);
        synchronized (entries) {
            entries.add(entry);
        }
        if (echoToStdout) {
            System.out.println(entry.toJsonLine());
        }
    }

    public List<LogEntry> snapshot() {
        synchronized (entries) {
            return Collections.unmodifiableList(new ArrayList<>(entries));
        }
    }
}
