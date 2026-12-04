package com.klu.attendance.spatial.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.GeoPoint;

import java.util.Objects;

/**
 * VALUE OBJECT (CO1): Circular virtual boundary enclosing a company dome or internal work zone.
 *
 * <p><b>Invariant:</b> {@code center != null} and {@code radiusMeters > 0 && Double.isFinite(radiusMeters)}.
 */
@DomainAnnotations.ValueObject
public record CircularBoundary(GeoPoint center, double radiusMeters) {

    public CircularBoundary {
        Objects.requireNonNull(center, "center cannot be null");
        if (!Double.isFinite(radiusMeters) || radiusMeters <= 0.0) {
            throw new IllegalArgumentException("radiusMeters must be finite and > 0, got: " + radiusMeters);
        }
    }

    public boolean contains(GeoPoint point) {
        Objects.requireNonNull(point, "point cannot be null");
        return center.distanceMetersTo(point) <= radiusMeters;
    }
}
