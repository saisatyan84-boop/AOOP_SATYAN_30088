package com.klu.attendance.spatial.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.ZoneId;
import com.klu.attendance.shared.domain.GeoPoint;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * AGGREGATE ROOT (CO1 & CO5): Virtual Dome surrounding the company premises.
 *
 * <p><b>Boundary Invariant:</b> Every registered {@link CampusZone} center must lie within
 * the enclosing {@code domeBoundary}.
 */
@DomainAnnotations.DomainEntity(identityField = "domeName")
@DomainAnnotations.AggregateRoot(boundaryInvariant = "All campus zones are enclosed inside domeBoundary")
public final class VirtualDome {

    private final String domeName;
    private final CircularBoundary domeBoundary;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final Map<ZoneId, CampusZone> zonesById;

    public VirtualDome(String domeName, CircularBoundary domeBoundary, Collection<CampusZone> zones) {
        if (domeName == null || domeName.isBlank()) {
            throw new IllegalArgumentException("domeName cannot be blank");
        }
        this.domeName = domeName.trim();
        this.domeBoundary = Objects.requireNonNull(domeBoundary, "domeBoundary cannot be null");
        Objects.requireNonNull(zones, "zones cannot be null");

        Map<ZoneId, CampusZone> map = new LinkedHashMap<>();
        for (CampusZone zone : zones) {
            if (!domeBoundary.contains(zone.boundary().center())) {
                throw new IllegalArgumentException(
                        "Zone " + zone.zoneId() + " center lies outside dome " + this.domeName);
            }
            map.put(zone.zoneId(), zone);
        }
        this.zonesById = Collections.unmodifiableMap(map);
    }

    public String domeName() { return domeName; }
    public CircularBoundary domeBoundary() { return domeBoundary; }
    public Map<ZoneId, CampusZone> zones() { return zonesById; }

    public boolean isInsideDome(GeoPoint point) {
        return domeBoundary.contains(point);
    }

    public Optional<CampusZone> locateZone(GeoPoint point) {
        Objects.requireNonNull(point);
        if (!isInsideDome(point)) {
            return Optional.empty();
        }
        return zonesById.values().stream()
                .filter(z -> z.boundary().contains(point))
                .findFirst();
    }

    public Optional<CampusZone> findZone(ZoneId zoneId) {
        return Optional.ofNullable(zonesById.get(zoneId));
    }
}
