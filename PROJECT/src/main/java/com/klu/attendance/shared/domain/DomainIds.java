package com.klu.attendance.shared.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Strongly-typed Domain Identifiers (CO1: Making Illegal States Unrepresentable).
 * Prevents accidental parameter swapping (e.g. passing a {@link ShiftId} where an {@link EmployeeId} is expected)
 * at compile time.
 */
public final class DomainIds {
    private DomainIds() {
    }

    private static String requireValidId(String raw, String typeName) {
        Objects.requireNonNull(raw, typeName + " cannot be null");
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(typeName + " cannot be blank");
        }
        if (trimmed.length() > 64) {
            throw new IllegalArgumentException(typeName + " exceeds max length 64: " + trimmed.length());
        }
        return trimmed;
    }

    @DomainAnnotations.ValueObject
    public record EmployeeId(String value) implements Comparable<EmployeeId> {
        public EmployeeId {
            value = requireValidId(value, "EmployeeId");
        }

        public static EmployeeId of(String value) {
            return new EmployeeId(value);
        }

        @Override
        public int compareTo(EmployeeId other) {
            return this.value.compareTo(other.value);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record DepartmentId(String value) implements Comparable<DepartmentId> {
        public DepartmentId {
            value = requireValidId(value, "DepartmentId");
        }

        public static DepartmentId of(String value) {
            return new DepartmentId(value);
        }

        @Override
        public int compareTo(DepartmentId other) {
            return this.value.compareTo(other.value);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record ShiftId(String value) {
        public ShiftId {
            value = requireValidId(value, "ShiftId");
        }

        public static ShiftId of(String value) {
            return new ShiftId(value);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record AttendanceRecordId(String value) {
        public AttendanceRecordId {
            value = requireValidId(value, "AttendanceRecordId");
        }

        public static AttendanceRecordId next() {
            return new AttendanceRecordId("ATT-" + UUID.randomUUID());
        }

        public static AttendanceRecordId of(String value) {
            return new AttendanceRecordId(value);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record BiometricEventId(String value) {
        public BiometricEventId {
            value = requireValidId(value, "BiometricEventId");
        }

        public static BiometricEventId of(String value) {
            return new BiometricEventId(value);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record LeaveRequestId(String value) {
        public LeaveRequestId {
            value = requireValidId(value, "LeaveRequestId");
        }

        public static LeaveRequestId next() {
            return new LeaveRequestId("LVR-" + UUID.randomUUID());
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record RegularizationId(String value) {
        public RegularizationId {
            value = requireValidId(value, "RegularizationId");
        }

        public static RegularizationId next() {
            return new RegularizationId("REG-" + UUID.randomUUID());
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record PayCycleId(String value) {
        public PayCycleId {
            value = requireValidId(value, "PayCycleId");
            if (!value.matches("\\d{4}-(0[1-9]|1[0-2])")) {
                throw new IllegalArgumentException("PayCycleId must match YYYY-MM, got: " + value);
            }
        }

        public static PayCycleId of(String value) {
            return new PayCycleId(value);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record IdempotencyKey(String value) {
        public IdempotencyKey {
            value = requireValidId(value, "IdempotencyKey");
        }

        public static IdempotencyKey of(String value) {
            return new IdempotencyKey(value);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record OutboxMessageId(String value) {
        public OutboxMessageId {
            value = requireValidId(value, "OutboxMessageId");
        }

        public static OutboxMessageId next() {
            return new OutboxMessageId("OUT-" + UUID.randomUUID());
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record ZoneId(String value) {
        public ZoneId {
            value = requireValidId(value, "ZoneId");
        }

        public static ZoneId of(String value) {
            return new ZoneId(value);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record DeviceId(String value) {
        public DeviceId {
            value = requireValidId(value, "DeviceId");
        }

        public static DeviceId of(String value) {
            return new DeviceId(value);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record CameraId(String value) {
        public CameraId {
            value = requireValidId(value, "CameraId");
        }

        public static CameraId of(String value) {
            return new CameraId(value);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    @DomainAnnotations.ValueObject
    public record AlertId(String value) {
        public AlertId {
            value = requireValidId(value, "AlertId");
        }

        public static AlertId next() {
            return new AlertId("ALT-" + UUID.randomUUID());
        }

        @Override
        public String toString() {
            return value;
        }
    }
}
