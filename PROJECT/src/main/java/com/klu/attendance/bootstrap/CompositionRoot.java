package com.klu.attendance.bootstrap;

import com.klu.attendance.attendance.application.AttendanceService;
import com.klu.attendance.attendance.application.BiometricIngestionPipeline;
import com.klu.attendance.attendance.application.CircuitBreaker;
import com.klu.attendance.attendance.application.CircuitBreakingIngestionDecorator;
import com.klu.attendance.attendance.application.IdempotentIngestionDecorator;
import com.klu.attendance.attendance.application.MetricsIngestionDecorator;
import com.klu.attendance.attendance.application.RetryPolicy;
import com.klu.attendance.attendance.application.RetryableIngestionDecorator;
import com.klu.attendance.attendance.domain.AttendanceEvents;
import com.klu.attendance.attendance.infrastructure.InMemoryAttendanceRepository;
import com.klu.attendance.attendance.infrastructure.InMemoryIdempotencyStore;
import com.klu.attendance.attendance.infrastructure.LegacyBiometricCsvAdapter;
import com.klu.attendance.attendance.policy.ShiftEligibilityPolicy;
import com.klu.attendance.attendance.policy.ShiftSnapshot;
import com.klu.attendance.attendance.policy.StandardShiftPolicy;
import com.klu.attendance.attendance.ports.AttendanceRepository;
import com.klu.attendance.attendance.ports.EmployeeShiftCatalogPort;
import com.klu.attendance.attendance.ports.IdempotencyStore;
import com.klu.attendance.attendance.ports.PunchIngestionPort;
import com.klu.attendance.compliance.application.LeaveApprovalService;
import com.klu.attendance.compliance.application.ShiftSwapCoordinator;
import com.klu.attendance.compliance.chain.RegularizationApprovalChain;
import com.klu.attendance.compliance.infrastructure.InMemoryDepartmentRosterRepository;
import com.klu.attendance.compliance.ports.DepartmentRosterRepository;
import com.klu.attendance.payroll.application.OutboxRelayService;
import com.klu.attendance.payroll.application.PayrollExportFacade;
import com.klu.attendance.payroll.domain.OvertimePolicy;
import com.klu.attendance.payroll.infrastructure.IdempotentPayrollGatewayAdapter;
import com.klu.attendance.payroll.infrastructure.InMemoryOutboxRepository;
import com.klu.attendance.payroll.ports.OutboxRepository;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.IdempotencyKey;
import com.klu.attendance.shared.domain.DomainIds.PayCycleId;
import com.klu.attendance.shared.domain.DomainIds.ZoneId;
import com.klu.attendance.shared.domain.GeoPoint;
import com.klu.attendance.shared.domain.InMemoryDomainEventBus;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.shared.observability.HealthRegistry;
import com.klu.attendance.shared.observability.MetricsRegistry;
import com.klu.attendance.shared.observability.StructuredLogger;
import com.klu.attendance.spatial.application.VirtualDomeTrackingService;
import com.klu.attendance.spatial.domain.CampusZone;
import com.klu.attendance.spatial.domain.CircularBoundary;
import com.klu.attendance.spatial.domain.TelemetryAlert;
import com.klu.attendance.spatial.domain.VirtualDome;
import com.klu.attendance.spatial.policy.DwellEscalationPolicy;
import com.klu.attendance.spatial.ports.SpatialPorts;
import com.klu.attendance.vision.application.PrivacyGatedVisualMonitoringProxy;
import com.klu.attendance.vision.infrastructure.OpenSourceVlmHttpAclAdapter;
import com.klu.attendance.vision.ports.VisionPorts;
import com.klu.attendance.workforce.application.WorkforceService;
import com.klu.attendance.workforce.domain.Employee;
import com.klu.attendance.workforce.infrastructure.InMemoryWorkforceRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * COMPOSITION ROOT (CO3 DIP & CO6 Modular Monolith Wiring):
 * Wires all bounded contexts, ports, adapters, decorators, and observability explicitly
 * via constructor injection with zero global Singletons or hidden static mutable state.
 */
public final class CompositionRoot implements AutoCloseable {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final StructuredLogger logger;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final MetricsRegistry metrics;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final HealthRegistry health;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final InMemoryDomainEventBus eventBus;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final WorkforceService workforceService;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final AttendanceRepository attendanceRepository;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final PunchIngestionPort punchIngestion;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final BiometricIngestionPipeline asyncPipeline;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final LegacyBiometricCsvAdapter biometricAcl;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final DepartmentRosterRepository rosterRepository;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final LeaveApprovalService leaveApprovalService;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final ShiftSwapCoordinator shiftSwapCoordinator;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final RegularizationApprovalChain regularizationChain;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final OutboxRepository outboxRepository;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final IdempotentPayrollGatewayAdapter payrollGateway;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final PayrollExportFacade payrollFacade;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final CircuitBreaker ingestionBreaker;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final VirtualDome virtualDome;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final VirtualDomeTrackingService smartDomeService;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "CopyOnWriteArrayList")
    public final List<TelemetryAlert> authorityAlertLog = new CopyOnWriteArrayList<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "CopyOnWriteArrayList")
    public final List<String> deliveredWorkNotifications = new CopyOnWriteArrayList<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    public final VisionPorts.VisualMonitoringPort futureVisualMonitoring;

    private CompositionRoot(
            boolean echoLogs,
            ShiftEligibilityPolicy eligibilityPolicy,
            Set<PayCycleId> frozenCycles,
            Clock clock,
            VirtualDome customDome,
            OpenSourceVlmHttpAclAdapter.VlmInferenceTransport vlmTransport) {
        this.logger = new StructuredLogger(echoLogs);
        this.metrics = new MetricsRegistry();
        this.health = new HealthRegistry();
        this.eventBus = new InMemoryDomainEventBus(logger);

        // Context 1: Workforce
        this.workforceService = new WorkforceService(new InMemoryWorkforceRepository());

        // Cross-context Port Adapter bridging Workforce -> Attendance without leaking internal entities
        EmployeeShiftCatalogPort shiftCatalogPort = employeeId -> workforceService.findEmployee(employeeId)
                .filter(emp -> emp.isActive())
                .flatMap(emp -> workforceService.findShift(emp.primaryShiftId()))
                .map(shift -> new ShiftSnapshot(
                        shift.shiftId(), shift.startTime(), shift.endTime(), shift.graceMinutes()));

        // Context 2: Attendance
        this.attendanceRepository = new InMemoryAttendanceRepository();
        IdempotencyStore idempotencyStore = new InMemoryIdempotencyStore();
        this.biometricAcl = new LegacyBiometricCsvAdapter();
        this.ingestionBreaker = new CircuitBreaker("attendance-ingestion", 5, Duration.ofSeconds(15), clock);
        RetryPolicy retryPolicy = new RetryPolicy(
                3, Duration.ofMillis(5), Duration.ofMillis(50), 0.2, 20, Thread::sleep);

        PunchIngestionPort core = new AttendanceService(
                attendanceRepository, shiftCatalogPort, eligibilityPolicy, eventBus, logger, ZoneOffset.UTC);
        PunchIngestionPort idempotent = new IdempotentIngestionDecorator(core, idempotencyStore);
        PunchIngestionPort guarded = new CircuitBreakingIngestionDecorator(idempotent, ingestionBreaker);
        PunchIngestionPort retryable = new RetryableIngestionDecorator(guarded, retryPolicy);
        this.punchIngestion = new MetricsIngestionDecorator(retryable, metrics, "attendance.ingest");

        this.asyncPipeline = new BiometricIngestionPipeline(punchIngestion, 4, 64);

        // Context 3: Compliance
        this.rosterRepository = new InMemoryDepartmentRosterRepository();
        this.leaveApprovalService = new LeaveApprovalService(rosterRepository, 8);
        this.shiftSwapCoordinator = new ShiftSwapCoordinator();
        this.regularizationChain = new RegularizationApprovalChain(frozenCycles, 540L);

        // Context 4: Payroll
        this.outboxRepository = new InMemoryOutboxRepository();
        this.payrollGateway = new IdempotentPayrollGatewayAdapter();
        OutboxRelayService relayService = new OutboxRelayService(outboxRepository, payrollGateway, metrics, 3);
        this.payrollFacade = new PayrollExportFacade(
                OvertimePolicy.timeAndHalfOvertime(), outboxRepository, relayService);

        // Safe Event Observer + Health Probes
        eventBus.subscribe(AttendanceEvents.EmployeeCheckedInEvent.class, evt -> {
            if (evt.lateArrival()) {
                metrics.increment("attendance.late_arrivals");
                logger.warn("late_arrival_detected", Map.of(
                        "employeeId", evt.employeeId().value(),
                        "date", evt.attendanceDate().toString()));
            }
        });

        health.register("attendance_circuit_breaker", () -> switch (ingestionBreaker.state()) {
            case CLOSED -> new HealthRegistry.ComponentHealth("attendance_circuit_breaker", HealthRegistry.Status.UP, "closed");
            case HALF_OPEN -> new HealthRegistry.ComponentHealth("attendance_circuit_breaker", HealthRegistry.Status.DEGRADED, "probing");
            case OPEN -> new HealthRegistry.ComponentHealth("attendance_circuit_breaker", HealthRegistry.Status.DEGRADED, "open_fail_fast");
        });

        health.register("payroll_outbox", () -> {
            long deadLetters = outboxRepository.findAll().stream()
                    .filter(m -> m.status() == com.klu.attendance.payroll.domain.OutboxMessage.OutboxStatus.DEAD_LETTER)
                    .count();
            return deadLetters > 0
                    ? new HealthRegistry.ComponentHealth("payroll_outbox", HealthRegistry.Status.DEGRADED, "dead_letters=" + deadLetters)
                    : new HealthRegistry.ComponentHealth("payroll_outbox", HealthRegistry.Status.UP, "healthy");
        });

        // Context 5: Spatial Virtual Dome, Health-Concern Dwell Escalation & Privacy Shield
        this.virtualDome = customDome != null ? customDome : defaultCampusDome();

        SpatialPorts.ProfileLookupPort profilePort = employeeId -> workforceService.findEmployee(employeeId)
                .filter(Employee::isActive)
                .map(emp -> new SpatialPorts.SpatialEmployeeProfile(
                        emp.employeeId(),
                        emp.workRole(),
                        emp.assignedWorkZoneId(),
                        emp.healthRiskProfile() == Employee.HealthRiskProfile.ELDERLY_OR_HEALTH_CONCERN,
                        emp.dailyPersonalTimeMinutes()));

        SpatialPorts.AuthorityAlertPort authorityAlertPort = alert -> {
            authorityAlertLog.add(alert);
            metrics.increment("spatial.alert." + alert.severity().name().toLowerCase());
            logger.info("spatial_authority_alert", Map.of(
                    "employeeId", alert.employeeId().value(),
                    "severity", alert.severity().name(),
                    "summary", alert.summary()));
        };

        SpatialPorts.WorkNotificationPort workNotificationPort = (empId, title, msg) -> {
            deliveredWorkNotifications.add(empId.value() + ":" + title);
            metrics.increment("spatial.work_notifications.sent");
        };

        SpatialPorts.DomeCheckInBridgePort domeBridge = (empId, signal, ts) -> {
            var cmd = new com.klu.attendance.attendance.application.PunchCommand(
                    IdempotencyKey.of("DOME-" + empId.value() + "-" + ts.atZone(ZoneOffset.UTC).toLocalDate()),
                    empId,
                    ts,
                    com.klu.attendance.attendance.application.PunchCommand.PunchType.CLOCK_IN,
                    signal.channelName() + ":" + signal.deviceId().value());
            punchIngestion.ingest(cmd);
        };

        this.smartDomeService = new VirtualDomeTrackingService(
                this.virtualDome,
                profilePort,
                new DwellEscalationPolicy.RiskAwareDwellPolicy(15L, 3L),
                authorityAlertPort,
                workNotificationPort,
                domeBridge);

        // Context 6: Future AI Camera Surveillance Pipeline (YOLO26/RF-DETR + BoT-SORT + OSNet -> Cropped Qwen3-VL 4B)
        OpenSourceVlmHttpAclAdapter.VlmInferenceTransport effectiveTransport = vlmTransport != null
                ? vlmTransport
                : (modelId, prompt, croppedUri) -> Result.ok(
                        "{\"employeeId\":\"EMP-101\",\"pace\":\"ACTIVE_STEADY\",\"confidenceBps\":9400,\"activity\":\"Active workstation execution in cropped frame\"}");

        VisionPorts.OpenSourceVlmModelPort vlmPort = new OpenSourceVlmHttpAclAdapter(
                "Qwen/Qwen3-VL-4B-Instruct", effectiveTransport);
        this.futureVisualMonitoring = new PrivacyGatedVisualMonitoringProxy(
                smartDomeService::isOnPersonalPrivateTime,
                vlmPort,
                3,
                Duration.ofSeconds(15),
                clock);
    }

    private static VirtualDome defaultCampusDome() {
        return new VirtualDome(
                "KL-TechCampus-VirtualDome",
                new CircularBoundary(GeoPoint.of(0.0, 0.0), 500.0),
                List.of(
                        new CampusZone(ZoneId.of("ZONE-MAIN"), "Main Engineering Block",
                                CampusZone.ZoneKind.WORK_PREMISES,
                                new CircularBoundary(GeoPoint.of(0.0, 0.0), 120.0)),
                        new CampusZone(ZoneId.of("ZONE-LAB-A"), "Robotics & IoT Lab",
                                CampusZone.ZoneKind.WORK_PREMISES,
                                new CircularBoundary(GeoPoint.of(180.0, 40.0), 60.0)),
                        new CampusZone(ZoneId.of("ZONE-COURTYARD"), "Central Rest Courtyard",
                                CampusZone.ZoneKind.REST_LOUNGE,
                                new CircularBoundary(GeoPoint.of(-200.0, 0.0), 50.0))));
    }

    public static CompositionRoot createDefault(boolean echoLogs) {
        return new CompositionRoot(echoLogs, new StandardShiftPolicy(), Set.of(), Clock.systemUTC(), null, null);
    }

    public static CompositionRoot createWithCustomVision(
            boolean echoLogs, OpenSourceVlmHttpAclAdapter.VlmInferenceTransport transport, Clock clock) {
        return new CompositionRoot(echoLogs, new StandardShiftPolicy(), Set.of(), clock, null, transport);
    }

    @Override
    public void close() {
        asyncPipeline.close();
    }
}
