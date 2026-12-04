package com.klu.attendance.spatial.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.ZoneId;

import java.util.Objects;

/**
 * VALUE OBJECT (CO1): Named physical premise zone inside the company Virtual Dome.
 */
@DomainAnnotations.ValueObject
public record CampusZone(ZoneId zoneId, String name, ZoneKind kind, CircularBoundary boundary) {

    public enum ZoneKind {
        WORK_PREMISES,
        COMMON_CORRIDOR,
        REST_LOUNGE
    }

    public CampusZone {
        Objects.requireNonNull(zoneId, "zoneId cannot be null");
        Objects.requireNonNull(name, "name cannot be null");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Zone name cannot be blank");
        }
        name = name.trim();
        Objects.requireNonNull(kind, "kind cannot be null");
        Objects.requireNonNull(boundary, "boundary cannot be null");
    }
}
