package com.klu.attendance.spatial.policy;

import com.klu.attendance.shared.domain.DomainIds.AlertId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.spatial.domain.TelemetryAlert;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * DESIGN BY CONTRACT ROLE INTERFACE (CO2):
 * Evaluates whether stationary dwell at a fixed point outside an employee's working zone
 * warrants an authority alert or urgent health welfare escalation.
 *
 * <p><b>Contract:</b>
 * <ul>
 *   <li><b>Precondition ({@code @pre}):</b> {@code employeeId != null}, {@code now != null}, {@code stationaryMinutes >= 0}.</li>
 *   <li><b>Postcondition ({@code @post}):</b> Returns non-null {@code Optional<TelemetryAlert>}; never throws on valid inputs.</li>
 * </ul>
 */
public interface DwellEscalationPolicy {

    Optional<TelemetryAlert> evaluateStationaryDwell(
            EmployeeId employeeId,
            boolean elderlyOrHealthConcern,
            long stationaryMinutes,
            Instant now);

    static void validateInputs(EmployeeId employeeId, long stationaryMinutes, Instant now) {
        Objects.requireNonNull(employeeId, "employeeId cannot be null");
        Objects.requireNonNull(now, "now cannot be null");
        if (stationaryMinutes < 0) {
            throw new IllegalArgumentException("stationaryMinutes cannot be negative: " + stationaryMinutes);
        }
    }

    /**
     * Standard dwell policy: notifies supervisor at >= 15 minutes stationary outside work zone;
     * escalates elderly/health-concern employees at >= 3 minutes anywhere stationary with URGENT_HEALTH_CHECK.
     */
    final class RiskAwareDwellPolicy implements DwellEscalationPolicy {
        private final long standardThresholdMinutes;
        private final long healthConcernThresholdMinutes;

        public RiskAwareDwellPolicy(long standardThresholdMinutes, long healthConcernThresholdMinutes) {
            if (standardThresholdMinutes < 1 || healthConcernThresholdMinutes < 1) {
                throw new IllegalArgumentException("Thresholds must be >= 1 minute");
            }
            if (healthConcernThresholdMinutes > standardThresholdMinutes) {
                throw new IllegalArgumentException("Health-concern threshold must not exceed standard threshold");
            }
            this.standardThresholdMinutes = standardThresholdMinutes;
            this.healthConcernThresholdMinutes = healthConcernThresholdMinutes;
        }

        @Override
        public Optional<TelemetryAlert> evaluateStationaryDwell(
                EmployeeId employeeId, boolean elderlyOrHealthConcern, long stationaryMinutes, Instant now) {
            DwellEscalationPolicy.validateInputs(employeeId, stationaryMinutes, now);

            if (elderlyOrHealthConcern && stationaryMinutes >= healthConcernThresholdMinutes) {
                return Optional.of(new TelemetryAlert.UrgentHealthWelfareAlert(
                        AlertId.next(), employeeId, stationaryMinutes, now));
            }
            if (!elderlyOrHealthConcern && stationaryMinutes >= standardThresholdMinutes) {
                return Optional.of(new TelemetryAlert.ProlongedStationaryAlert(
                        AlertId.next(), employeeId, stationaryMinutes, now));
            }
            return Optional.empty();
        }
    }
}
