package com.klu.attendance.spatial.application;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.AlertId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ZoneId;
import com.klu.attendance.shared.domain.GeoPoint;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.spatial.domain.CampusZone;
import com.klu.attendance.spatial.domain.EmployeeSpatialState;
import com.klu.attendance.spatial.domain.IdentificationSignal;
import com.klu.attendance.spatial.domain.PersonalTimeLedger;
import com.klu.attendance.spatial.domain.TelemetryAlert;
import com.klu.attendance.spatial.domain.VirtualDome;
import com.klu.attendance.spatial.policy.DwellEscalationPolicy;
import com.klu.attendance.spatial.ports.SpatialPorts;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Core Virtual Dome Spatial Tracking, Health-Concern Escalation & Privacy-Shield Coordinator (CO1–CO6).
 *
 * <p><b>Key Guarantees:</b>
 * <ol>
 *   <li>Multi-signal entry (mobile BLE, RFID card, or company wearable) identifies the employee and triggers
 *       automatic check-in inside the Virtual Dome.</li>
 *   <li>Moving outside the employee's assigned role work zone emits {@link TelemetryAlert.OutOfAssignedZoneAlert}.</li>
 *   <li>Staying stationary beyond policy threshold triggers {@link TelemetryAlert.ProlongedStationaryAlert},
 *       or {@link TelemetryAlert.UrgentHealthWelfareAlert} at a tighter threshold for elderly/health-concern staff.</li>
 *   <li>During {@link EmployeeSpatialState.OnPersonalPrivateTime}, activity/camera surveillance and work notifications
 *       are strictly suspended; crossing outside/back into the dome records ONLY boundary timestamps.</li>
 * </ol>
 */
public final class VirtualDomeTrackingService implements SpatialPorts.EmployeePrivacyStatusPort {

    private static final double STATIONARY_RADIUS_METERS = 2.5;

    public record TelemetryPing(
            EmployeeId employeeId,
            GeoPoint location,
            IdentificationSignal signal,
            Instant timestamp
    ) {
        public TelemetryPing {
            Objects.requireNonNull(employeeId);
            Objects.requireNonNull(location);
            Objects.requireNonNull(signal);
            Objects.requireNonNull(timestamp);
        }
    }

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final VirtualDome virtualDome;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final SpatialPorts.ProfileLookupPort profilePort;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final DwellEscalationPolicy dwellPolicy;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final SpatialPorts.AuthorityAlertPort authorityAlertPort;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final SpatialPorts.WorkNotificationPort workNotificationPort;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final SpatialPorts.DomeCheckInBridgePort domeCheckInBridge;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap + per-employee synchronized compute")
    private final ConcurrentHashMap<EmployeeId, EmployeeSpatialState> currentStates = new ConcurrentHashMap<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap")
    private final ConcurrentHashMap<EmployeeId, PersonalTimeLedger> personalLedgers = new ConcurrentHashMap<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap")
    private final ConcurrentHashMap<EmployeeId, Boolean> checkedInToday = new ConcurrentHashMap<>();

    public VirtualDomeTrackingService(
            VirtualDome virtualDome,
            SpatialPorts.ProfileLookupPort profilePort,
            DwellEscalationPolicy dwellPolicy,
            SpatialPorts.AuthorityAlertPort authorityAlertPort,
            SpatialPorts.WorkNotificationPort workNotificationPort,
            SpatialPorts.DomeCheckInBridgePort domeCheckInBridge) {
        this.virtualDome = Objects.requireNonNull(virtualDome);
        this.profilePort = Objects.requireNonNull(profilePort);
        this.dwellPolicy = Objects.requireNonNull(dwellPolicy);
        this.authorityAlertPort = Objects.requireNonNull(authorityAlertPort);
        this.workNotificationPort = Objects.requireNonNull(workNotificationPort);
        this.domeCheckInBridge = Objects.requireNonNull(domeCheckInBridge);
    }

    public Result<EmployeeSpatialState, String> processPing(TelemetryPing ping) {
        Objects.requireNonNull(ping);
        var profileOpt = profilePort.findProfile(ping.employeeId());
        if (profileOpt.isEmpty()) {
            return Result.err("Unknown employee profile: " + ping.employeeId());
        }
        SpatialPorts.SpatialEmployeeProfile profile = profileOpt.get();
        boolean insideDome = virtualDome.isInsideDome(ping.location());

        EmployeeSpatialState updated = currentStates.compute(ping.employeeId(), (empId, prev) -> {
            if (prev instanceof EmployeeSpatialState.OnPersonalPrivateTime pt) {
                return handlePingDuringPersonalTime(empId, pt, insideDome, ping.timestamp());
            }

            if (!insideDome) {
                if (prev != null && !(prev instanceof EmployeeSpatialState.OutsideDome)) {
                    authorityAlertPort.notifyAuthority(new TelemetryAlert.OutOfAssignedZoneAlert(
                            AlertId.next(), empId, profile.assignedWorkZoneId(), null, ping.timestamp()));
                }
                return new EmployeeSpatialState.OutsideDome(ping.timestamp());
            }

            // Inside Virtual Dome: auto-identify and check in on first detection
            if (checkedInToday.putIfAbsent(empId, Boolean.TRUE) == null) {
                domeCheckInBridge.onFirstDomeIdentification(empId, ping.signal(), ping.timestamp());
            }

            Optional<CampusZone> zoneOpt = virtualDome.locateZone(ping.location());
            ZoneId observedZoneId = zoneOpt.map(CampusZone::zoneId).orElse(null);

            if (profile.assignedWorkZoneId().equals(observedZoneId)) {
                return handleInAssignedWorkZone(empId, profile, prev, observedZoneId, ping);
            }
            return handleOutOfAssignedWorkZone(empId, profile, prev, observedZoneId, ping);
        });

        return Result.ok(updated);
    }

    private EmployeeSpatialState handlePingDuringPersonalTime(
            EmployeeId empId,
            EmployeeSpatialState.OnPersonalPrivateTime pt,
            boolean insideDome,
            Instant timestamp) {
        // Privacy Shield: NEVER record zone coordinates or pace; ONLY boundary crossing timestamps!
        if (!insideDome && !pt.currentlyOutsideDome()) {
            authorityAlertPort.notifyAuthority(new TelemetryAlert.PersonalBoundaryTimingNote(
                    AlertId.next(), empId, "DOME_EXIT", timestamp));
            return new EmployeeSpatialState.OnPersonalPrivateTime(
                    pt.startedAt(), pt.allowanceEndsAt(), true, timestamp, pt.domeReEnteredAt());
        }
        if (insideDome && pt.currentlyOutsideDome()) {
            authorityAlertPort.notifyAuthority(new TelemetryAlert.PersonalBoundaryTimingNote(
                    AlertId.next(), empId, "DOME_RE_ENTRY", timestamp));
            return new EmployeeSpatialState.OnPersonalPrivateTime(
                    pt.startedAt(), pt.allowanceEndsAt(), false, pt.domeExitedAt(), timestamp);
        }
        return pt;
    }

    private EmployeeSpatialState handleInAssignedWorkZone(
            EmployeeId empId,
            SpatialPorts.SpatialEmployeeProfile profile,
            EmployeeSpatialState prev,
            ZoneId workZoneId,
            TelemetryPing ping) {
        if (prev instanceof EmployeeSpatialState.InAssignedWorkZone prevWork) {
            boolean moved = prevWork.lastPoint().distanceMetersTo(ping.location()) > STATIONARY_RADIUS_METERS;
            Instant lastMovedAt = moved ? ping.timestamp() : prevWork.lastMovedAt();
            GeoPoint anchor = moved ? ping.location() : prevWork.lastPoint();

            // Even inside work zone, check elderly/health-concern immobility safety!
            if (profile.elderlyOrHealthConcern()) {
                long stationaryMins = Math.max(0L, Duration.between(lastMovedAt, ping.timestamp()).toMinutes());
                dwellPolicy.evaluateStationaryDwell(empId, true, stationaryMins, ping.timestamp())
                        .ifPresent(authorityAlertPort::notifyAuthority);
            }
            return new EmployeeSpatialState.InAssignedWorkZone(workZoneId, prevWork.enteredZoneAt(), anchor, lastMovedAt);
        }
        return new EmployeeSpatialState.InAssignedWorkZone(workZoneId, ping.timestamp(), ping.location(), ping.timestamp());
    }

    private EmployeeSpatialState handleOutOfAssignedWorkZone(
            EmployeeId empId,
            SpatialPorts.SpatialEmployeeProfile profile,
            EmployeeSpatialState prev,
            ZoneId observedZoneId,
            TelemetryPing ping) {
        if (!(prev instanceof EmployeeSpatialState.InNonWorkZone nonWork)) {
            authorityAlertPort.notifyAuthority(new TelemetryAlert.OutOfAssignedZoneAlert(
                    AlertId.next(), empId, profile.assignedWorkZoneId(), observedZoneId, ping.timestamp()));
            return new EmployeeSpatialState.InNonWorkZone(
                    observedZoneId, ping.location(), ping.timestamp(), ping.timestamp());
        }

        boolean moved = nonWork.stationaryAnchor().distanceMetersTo(ping.location()) > STATIONARY_RADIUS_METERS;
        GeoPoint anchor = moved ? ping.location() : nonWork.stationaryAnchor();
        Instant lastMovedAt = moved ? ping.timestamp() : nonWork.lastMovedAt();

        long stationaryMins = Math.max(0L, Duration.between(lastMovedAt, ping.timestamp()).toMinutes());
        dwellPolicy.evaluateStationaryDwell(empId, profile.elderlyOrHealthConcern(), stationaryMins, ping.timestamp())
                .ifPresent(authorityAlertPort::notifyAuthority);

        return new EmployeeSpatialState.InNonWorkZone(observedZoneId, anchor, nonWork.anchorSince(), lastMovedAt);
    }

    public Result<EmployeeSpatialState.OnPersonalPrivateTime, String> startPersonalPrivateTime(
            EmployeeId employeeId, Instant startedAt) {
        Objects.requireNonNull(employeeId);
        Objects.requireNonNull(startedAt);
        var profileOpt = profilePort.findProfile(employeeId);
        if (profileOpt.isEmpty()) {
            return Result.err("Unknown employee: " + employeeId);
        }
        SpatialPorts.SpatialEmployeeProfile profile = profileOpt.get();
        PersonalTimeLedger ledger = personalLedgers.computeIfAbsent(
                employeeId, id -> PersonalTimeLedger.fresh(profile.dailyPersonalAllowanceMinutes()));

        if (ledger.remainingMinutes() <= 0) {
            return Result.err("Personal time budget exhausted for " + employeeId);
        }
        EmployeeSpatialState current = currentStates.get(employeeId);
        if (current instanceof EmployeeSpatialState.OnPersonalPrivateTime) {
            return Result.err("Employee " + employeeId + " is already on personal private time");
        }
        boolean currentlyOutside = current instanceof EmployeeSpatialState.OutsideDome;
        Instant endsAt = startedAt.plus(Duration.ofMinutes(ledger.remainingMinutes()));
        var next = new EmployeeSpatialState.OnPersonalPrivateTime(startedAt, endsAt, currentlyOutside, null, null);
        currentStates.put(employeeId, next);
        return Result.ok(next);
    }

    public Result<PersonalTimeLedger, String> endPersonalPrivateTime(EmployeeId employeeId, Instant endedAt) {
        Objects.requireNonNull(employeeId);
        Objects.requireNonNull(endedAt);
        EmployeeSpatialState current = currentStates.get(employeeId);
        if (!(current instanceof EmployeeSpatialState.OnPersonalPrivateTime pt)) {
            return Result.err("Employee " + employeeId + " is not currently on personal private time");
        }
        PersonalTimeLedger updated = personalLedgers.compute(employeeId, (id, existing) -> {
            PersonalTimeLedger base = existing != null ? existing : PersonalTimeLedger.fresh(30);
            return base.consumeElapsed(pt.startedAt(), endedAt);
        });
        if (pt.currentlyOutsideDome()) {
            currentStates.put(employeeId, new EmployeeSpatialState.OutsideDome(endedAt));
        } else {
            currentStates.remove(employeeId); // re-classifies cleanly on next telemetry ping
        }
        return Result.ok(updated);
    }

    /**
     * Privacy-Shielded Work Notification Gate:
     * Strictly suppresses work-related messages while the employee is in {@link EmployeeSpatialState.OnPersonalPrivateTime}.
     *
     * @return {@code true} if dispatched, {@code false} if suppressed by personal privacy shield.
     */
    public boolean dispatchWorkNotificationIfPermitted(EmployeeId employeeId, String title, String body) {
        Objects.requireNonNull(employeeId);
        if (isOnPersonalPrivateTime(employeeId)) {
            return false; // Privacy Shield: zero work interruptions during personal private time!
        }
        workNotificationPort.sendWorkNotification(employeeId, title, body);
        return true;
    }

    @Override
    public boolean isOnPersonalPrivateTime(EmployeeId employeeId) {
        return currentStates.get(employeeId) instanceof EmployeeSpatialState.OnPersonalPrivateTime;
    }

    public Optional<EmployeeSpatialState> stateOf(EmployeeId employeeId) {
        return Optional.ofNullable(currentStates.get(employeeId));
    }

    public Optional<PersonalTimeLedger> ledgerOf(EmployeeId employeeId) {
        return Optional.ofNullable(personalLedgers.get(employeeId));
    }
}
