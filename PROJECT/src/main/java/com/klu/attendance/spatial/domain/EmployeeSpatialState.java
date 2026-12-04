package com.klu.attendance.spatial.domain;

import com.klu.attendance.shared.domain.DomainIds.ZoneId;
import com.klu.attendance.shared.domain.GeoPoint;

import java.time.Instant;
import java.util.Objects;

/**
 * Honest Spatial & Privacy-Shield State Machine (CO1 & CO3).
 *
 * <p><b>Privacy Shield Guarantee:</b> {@link OnPersonalPrivateTime} intentionally omits
 * coordinate telemetry and activity-pace metrics; it stores ONLY personal-time budget bounds
 * and dome boundary exit/re-entry timestamps.
 */
public sealed interface EmployeeSpatialState permits
        EmployeeSpatialState.OutsideDome,
        EmployeeSpatialState.InAssignedWorkZone,
        EmployeeSpatialState.InNonWorkZone,
        EmployeeSpatialState.OnPersonalPrivateTime {

    String label();

    record OutsideDome(Instant lastBoundaryEventAt) implements EmployeeSpatialState {
        public OutsideDome {
            Objects.requireNonNull(lastBoundaryEventAt);
        }

        @Override public String label() { return "OUTSIDE_DOME"; }
    }

    record InAssignedWorkZone(
            ZoneId workZoneId,
            Instant enteredZoneAt,
            GeoPoint lastPoint,
            Instant lastMovedAt
    ) implements EmployeeSpatialState {
        public InAssignedWorkZone {
            Objects.requireNonNull(workZoneId);
            Objects.requireNonNull(enteredZoneAt);
            Objects.requireNonNull(lastPoint);
            Objects.requireNonNull(lastMovedAt);
        }

        @Override public String label() { return "IN_ASSIGNED_WORK_ZONE"; }
    }

    record InNonWorkZone(
            ZoneId observedZoneId,
            GeoPoint stationaryAnchor,
            Instant anchorSince,
            Instant lastMovedAt
    ) implements EmployeeSpatialState {
        public InNonWorkZone {
            Objects.requireNonNull(stationaryAnchor);
            Objects.requireNonNull(anchorSince);
            Objects.requireNonNull(lastMovedAt);
        }

        @Override public String label() { return "IN_NON_WORK_ZONE"; }
    }

    record OnPersonalPrivateTime(
            Instant startedAt,
            Instant allowanceEndsAt,
            boolean currentlyOutsideDome,
            Instant domeExitedAt,
            Instant domeReEnteredAt
    ) implements EmployeeSpatialState {
        public OnPersonalPrivateTime {
            Objects.requireNonNull(startedAt);
            Objects.requireNonNull(allowanceEndsAt);
            if (!startedAt.isBefore(allowanceEndsAt)) {
                throw new IllegalArgumentException("allowanceEndsAt must be after startedAt");
            }
        }

        @Override public String label() { return "ON_PERSONAL_PRIVATE_TIME"; }
    }
}
