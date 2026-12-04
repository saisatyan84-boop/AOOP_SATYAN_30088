package com.klu.attendance.shared.domain;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Compile/test-time architectural annotations (CO3 Annex C.3, CO5, CO6).
 * Verified automatically by {@code FieldSafetyAuditTest} and {@code ModuleArchitectureTest}.
 */
public final class DomainAnnotations {
    private DomainAnnotations() {
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    public @interface DomainEntity {
        String identityField();
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    public @interface ValueObject {
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    public @interface AggregateRoot {
        String boundaryInvariant();
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.PACKAGE, ElementType.TYPE})
    public @interface BoundedContext {
        String value();
    }

    public enum StateCategory {
        IMMUTABLE,
        THREAD_CONFINED,
        GUARDED_BY
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.FIELD)
    public @interface ThreadSafeState {
        StateCategory category();
        String guardedBy() default "";
    }
}
