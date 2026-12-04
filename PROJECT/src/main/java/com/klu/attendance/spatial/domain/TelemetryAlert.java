package com.klu.attendance.spatial.domain;

import com.klu.attendance.shared.domain.DomainIds.AlertId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ZoneId;

import java.time.Instant;
import java.util.Objects;

/**
 * Sealed Telemetry & Welfare Alert Hierarchy (CO1 & CO4).
 */
public sealed interface TelemetryAlert permits
        TelemetryAlert.OutOfAssignedZoneAlert,
        TelemetryAlert.ProlongedStationaryAlert,
        TelemetryAlert.UrgentHealthWelfareAlert,
        TelemetryAlert.PersonalBoundaryTimingNote {

    enum Severity { AUDIT_NOTE, INFO, WARNING, URGENT_HEALTH_CHECK }

    AlertId alertId();
    EmployeeId employeeId();
    Severity severity();
    Instant occurredAt();
    String summary();

    record OutOfAssignedZoneAlert(
            AlertId alertId,
            EmployeeId employeeId,
            ZoneId expectedWorkZone,
            ZoneId observedZone,
            Instant occurredAt
    ) implements TelemetryAlert {
        public OutOfAssignedZoneAlert {
            Objects.requireNonNull(alertId);
            Objects.requireNonNull(employeeId);
            Objects.requireNonNull(expectedWorkZone);
            Objects.requireNonNull(occurredAt);
        }

        @Override public Severity severity() { return Severity.INFO; }
        @Override public String summary() {
            return "Employee " + employeeId + " moved outside assigned zone " + expectedWorkZone
                    + " (observed=" + (observedZone == null ? "DOME_CORRIDOR" : observedZone) + ")";
        }
    }

    record ProlongedStationaryAlert(
            AlertId alertId,
            EmployeeId employeeId,
            long stationaryMinutes,
            Instant occurredAt
    ) implements TelemetryAlert {
        public ProlongedStationaryAlert {
            Objects.requireNonNull(alertId);
            Objects.requireNonNull(employeeId);
            Objects.requireNonNull(occurredAt);
        }

        @Override public Severity severity() { return Severity.WARNING; }
        @Override public String summary() {
            return "Employee " + employeeId + " stationary outside work zone for " + stationaryMinutes + " min";
        }
    }

    record UrgentHealthWelfareAlert(
            AlertId alertId,
            EmployeeId employeeId,
            long stationaryMinutes,
            Instant occurredAt
    ) implements TelemetryAlert {
        public UrgentHealthWelfareAlert {
            Objects.requireNonNull(alertId);
            Objects.requireNonNull(employeeId);
            Objects.requireNonNull(occurredAt);
        }

        @Override public Severity severity() { return Severity.URGENT_HEALTH_CHECK; }
        @Override public String summary() {
            return "URGENT HEALTH CHECK: Elderly/Health-Risk employee " + employeeId
                    + " motionless for " + stationaryMinutes + " min — dispatch welfare check";
        }
    }

    record PersonalBoundaryTimingNote(
            AlertId alertId,
            EmployeeId employeeId,
            String direction,
            Instant occurredAt
    ) implements TelemetryAlert {
        public PersonalBoundaryTimingNote {
            Objects.requireNonNull(alertId);
            Objects.requireNonNull(employeeId);
            Objects.requireNonNull(direction);
            Objects.requireNonNull(occurredAt);
        }

        @Override public Severity severity() { return Severity.AUDIT_NOTE; }
        @Override public String summary() {
            return "Personal-time boundary " + direction + " recorded at " + occurredAt + " (privacy shield active)";
        }
    }
}
