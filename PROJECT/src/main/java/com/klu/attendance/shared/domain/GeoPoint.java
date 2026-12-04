package com.klu.attendance.shared.domain;

/**
 * VALUE OBJECT (CO1): Immutable 2D spatial coordinate in meters relative to company campus origin.
 *
 * <p><b>Invariants:</b> {@code xMeters} and {@code yMeters} must be finite numbers (never NaN or Infinite).
 */
@DomainAnnotations.ValueObject
public record GeoPoint(double xMeters, double yMeters) {

    public GeoPoint {
        if (!Double.isFinite(xMeters) || !Double.isFinite(yMeters)) {
            throw new IllegalArgumentException("GeoPoint coordinates must be finite: (" + xMeters + ", " + yMeters + ")");
        }
    }

    public static GeoPoint of(double xMeters, double yMeters) {
        return new GeoPoint(xMeters, yMeters);
    }

    public double distanceMetersTo(GeoPoint other) {
        double dx = this.xMeters - other.xMeters;
        double dy = this.yMeters - other.yMeters;
        return Math.hypot(dx, dy);
    }
}
