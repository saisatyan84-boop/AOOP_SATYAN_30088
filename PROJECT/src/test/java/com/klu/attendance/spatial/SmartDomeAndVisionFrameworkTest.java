package com.klu.attendance.spatial;

import com.klu.attendance.bootstrap.CompositionRoot;
import com.klu.attendance.shared.domain.DomainIds.CameraId;
import com.klu.attendance.shared.domain.DomainIds.DepartmentId;
import com.klu.attendance.shared.domain.DomainIds.DeviceId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.DomainIds.ZoneId;
import com.klu.attendance.shared.domain.GeoPoint;
import com.klu.attendance.shared.domain.Money;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.spatial.application.VirtualDomeTrackingService;
import com.klu.attendance.spatial.domain.EmployeeSpatialState;
import com.klu.attendance.spatial.domain.IdentificationSignal;
import com.klu.attendance.spatial.domain.TelemetryAlert;
import com.klu.attendance.vision.domain.BoundingBox;
import com.klu.attendance.vision.domain.CameraFrameMetadata;
import com.klu.attendance.vision.domain.EdgeDetectionPipelineSpec;
import com.klu.attendance.vision.domain.VisualPaceAssessment;
import com.klu.attendance.vision.ports.VisionPorts;
import com.klu.attendance.workforce.domain.Employee;
import com.klu.attendance.workforce.domain.ShiftSchedule;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the Smart Virtual Dome, Multi-Signal Identification, Role-Zone Compliance,
 * Elderly/Health-Concern Stationary Escalation, Personal Private Time Privacy Shield,
 * and Future Open-Source Vision-Language Model (VLM) Monitoring Framework.
 */
class SmartDomeAndVisionFrameworkTest {

    private static void seedEmployees(CompositionRoot app) {
        ShiftId dayShift = ShiftId.of("SHIFT-DAY");
        app.workforceService.registerShift(ShiftSchedule.builder(dayShift, "Day Shift")
                .window(LocalTime.of(9, 0), LocalTime.of(17, 30))
                .graceMinutes(15)
                .maxBreakMinutes(45)
                .hourlyBaseRate(Money.rupees(500))
                .build());

        app.workforceService.registerEmployee(new Employee(
                EmployeeId.of("EMP-101"), "Alice Dev", DepartmentId.of("ENG"), dayShift,
                12, Set.of("BADGE-101"), "SOFTWARE_ENGINEER",
                ZoneId.of("ZONE-MAIN"), Employee.HealthRiskProfile.STANDARD, 30));

        app.workforceService.registerEmployee(new Employee(
                EmployeeId.of("EMP-103"), "Rao Senior", DepartmentId.of("ENG"), dayShift,
                15, Set.of("BADGE-103"), "LAB_INSPECTOR",
                ZoneId.of("ZONE-LAB-A"), Employee.HealthRiskProfile.ELDERLY_OR_HEALTH_CONCERN, 30));
    }

    @Test
    void multiSignalEntryTriggersAutomaticCheckInAndOutOfZoneNotifiesAuthorities() {
        try (CompositionRoot app = CompositionRoot.createDefault(false)) {
            seedEmployees(app);
            EmployeeId alice = EmployeeId.of("EMP-101");
            Instant t0905 = Instant.parse("2026-12-03T09:05:00Z");

            // 1. Mobile phone BLE detection inside assigned ZONE-MAIN auto-checks Alice in
            var s1 = app.smartDomeService.processPing(new VirtualDomeTrackingService.TelemetryPing(
                    alice, GeoPoint.of(10.0, 5.0),
                    new IdentificationSignal.MobilePhoneSignal(DeviceId.of("MOB-101"), "BLE-UUID-101"), t0905));
            assertTrue(s1.isOk());
            assertInstanceOf(EmployeeSpatialState.InAssignedWorkZone.class,
                    ((Result.Ok<EmployeeSpatialState, String>) s1).value());

            var att = app.attendanceRepository.findByEmployeeAndDate(alice, LocalDate.of(2026, 12, 3));
            assertTrue(att.isPresent());
            assertEquals("CHECKED_IN", att.get().state().label());

            // 2. Moving into ZONE-COURTYARD (outside ZONE-MAIN) notifies authorities
            var s2 = app.smartDomeService.processPing(new VirtualDomeTrackingService.TelemetryPing(
                    alice, GeoPoint.of(-200.0, 0.0),
                    new IdentificationSignal.RfidCardSignal(DeviceId.of("RFID-101"), "BADGE-101"),
                    t0905.plusSeconds(600)));
            assertTrue(s2.isOk());
            assertTrue(app.authorityAlertLog.stream()
                    .anyMatch(a -> a instanceof TelemetryAlert.OutOfAssignedZoneAlert));
        }
    }

    @Test
    void elderlyHealthConcernEmployeeTriggersUrgentHealthCheckOnShortStationaryDwell() {
        try (CompositionRoot app = CompositionRoot.createDefault(false)) {
            seedEmployees(app);
            EmployeeId senior = EmployeeId.of("EMP-103");
            Instant t1000 = Instant.parse("2026-12-03T10:00:00Z");

            // Stationary outside assigned ZONE-LAB-A (at courtyard -200,0) for 4 minutes (> 3m health threshold)
            app.smartDomeService.processPing(new VirtualDomeTrackingService.TelemetryPing(
                    senior, GeoPoint.of(-200.0, 0.0),
                    new IdentificationSignal.CompanyWearableSignal(DeviceId.of("WEAR-103"), 90), t1000));
            app.smartDomeService.processPing(new VirtualDomeTrackingService.TelemetryPing(
                    senior, GeoPoint.of(-200.5, 0.2),
                    new IdentificationSignal.CompanyWearableSignal(DeviceId.of("WEAR-103"), 89), t1000.plusSeconds(240)));

            assertTrue(app.authorityAlertLog.stream()
                            .anyMatch(a -> a instanceof TelemetryAlert.UrgentHealthWelfareAlert),
                    "Elderly/Health-concern employee stationary for 4 min must raise URGENT_HEALTH_CHECK");
        }
    }

    @Test
    void personalPrivateTimeEnforcesZeroSurveillanceZeroWorkAlertsAndLogsBoundaryExitReEntryTimes() {
        AtomicInteger vlmCalls = new AtomicInteger();
        var fixedClock = Clock.fixed(Instant.parse("2026-12-03T13:05:00Z"), ZoneOffset.UTC);

        try (CompositionRoot app = CompositionRoot.createWithCustomVision(false, (modelId, prompt, uri) -> {
            vlmCalls.incrementAndGet();
            return Result.ok("{\"employeeId\":\"EMP-101\",\"pace\":\"ACTIVE_STEADY\",\"confidenceBps\":9500,\"activity\":\"Coding\"}");
        }, fixedClock)) {
            seedEmployees(app);
            EmployeeId alice = EmployeeId.of("EMP-101");

            // Start Personal Private Time (30m daily budget)
            var started = app.smartDomeService.startPersonalPrivateTime(alice, Instant.parse("2026-12-03T13:00:00Z"));
            assertTrue(started.isOk());

            // 1. Work notifications MUST be suppressed
            boolean notified = app.smartDomeService.dispatchWorkNotificationIfPermitted(
                    alice, "Code Review", "Please review PR #42");
            assertFalse(notified);
            assertTrue(app.deliveredWorkNotifications.isEmpty());

            // 2. Future VLM visual monitoring MUST redact frame and NEVER invoke the VLM model
            var vlmResult = app.futureVisualMonitoring.inspectWorkZoneFrame(new CameraFrameMetadata(
                    CameraId.of("CAM-MAIN-1"), ZoneId.of("ZONE-MAIN"),
                    Instant.parse("2026-12-03T13:05:00Z"), "rtsp://cam/frame1", alice));
            assertTrue(vlmResult.isOk());
            assertInstanceOf(VisualPaceAssessment.PrivacyRedactedFrame.class,
                    ((Result.Ok<VisualPaceAssessment, VisionPorts.VisionFailure>) vlmResult).value());
            assertEquals(0, vlmCalls.get(), "Open-source VLM must NEVER run during Personal Private Time");

            // 3. Employee walks outside dome (800m > 500m radius) & re-enters -> ONLY timing notes recorded!
            app.smartDomeService.processPing(new VirtualDomeTrackingService.TelemetryPing(
                    alice, GeoPoint.of(800.0, 0.0),
                    new IdentificationSignal.MobilePhoneSignal(DeviceId.of("MOB-101"), "BLE-101"),
                    Instant.parse("2026-12-03T13:06:00Z")));
            app.smartDomeService.processPing(new VirtualDomeTrackingService.TelemetryPing(
                    alice, GeoPoint.of(5.0, 5.0),
                    new IdentificationSignal.MobilePhoneSignal(DeviceId.of("MOB-101"), "BLE-101"),
                    Instant.parse("2026-12-03T13:18:00Z")));

            long exitNotes = app.authorityAlertLog.stream()
                    .filter(a -> a instanceof TelemetryAlert.PersonalBoundaryTimingNote n && "DOME_EXIT".equals(n.direction()))
                    .count();
            long entryNotes = app.authorityAlertLog.stream()
                    .filter(a -> a instanceof TelemetryAlert.PersonalBoundaryTimingNote n && "DOME_RE_ENTRY".equals(n.direction()))
                    .count();
            long violationAlerts = app.authorityAlertLog.stream()
                    .filter(a -> !(a instanceof TelemetryAlert.PersonalBoundaryTimingNote))
                    .count();

            assertEquals(1, exitNotes);
            assertEquals(1, entryNotes);
            assertEquals(0, violationAlerts, "No surveillance or zone violation alerts allowed during personal time");

            // 4. End personal time -> budget drops from 30 -> 10m; VLM resumes working-pace verification!
            var ledger = app.smartDomeService.endPersonalPrivateTime(alice, Instant.parse("2026-12-03T13:20:00Z"));
            assertTrue(ledger.isOk());
            assertEquals(10, ((Result.Ok<com.klu.attendance.spatial.domain.PersonalTimeLedger, String>) ledger).value().remainingMinutes());

            var activeVlm = app.futureVisualMonitoring.inspectWorkZoneFrame(new CameraFrameMetadata(
                    CameraId.of("CAM-MAIN-1"), ZoneId.of("ZONE-MAIN"),
                    Instant.parse("2026-12-03T13:25:00Z"), "rtsp://cam/frame2", alice));
            assertTrue(activeVlm.isOk());
            var pace = assertInstanceOf(VisualPaceAssessment.IdentifiedWorkPace.class,
                    ((Result.Ok<VisualPaceAssessment, VisionPorts.VisionFailure>) activeVlm).value());
            assertEquals(VisualPaceAssessment.WorkPaceLevel.ACTIVE_STEADY, pace.paceLevel());
            assertEquals("Qwen/Qwen3-VL-4B-Instruct", pace.vlmModelId());
            assertTrue(pace.pipelineDescriptor().contains("YOLO26+BOT_SORT+OSNET"));
            assertEquals(1, vlmCalls.get());
        }
    }

    @Test
    void croppedFramePipelineSupportsRfDetrSam2ArbitraryObjectTrackingAndBoxInvariants() {
        assertThrows(IllegalArgumentException.class, () -> new BoundingBox(-1, 0, 100, 100));
        assertThrows(IllegalArgumentException.class, () -> new BoundingBox(0, 0, 0, 100));

        var fixedClock = Clock.fixed(Instant.parse("2026-12-03T15:10:00Z"), ZoneOffset.UTC);
        final String[] capturedUri = new String[1];
        final String[] capturedPrompt = new String[1];

        try (CompositionRoot app = CompositionRoot.createWithCustomVision(false, (modelId, prompt, croppedUri) -> {
            capturedUri[0] = croppedUri;
            capturedPrompt[0] = prompt;
            return Result.ok("{\"objectLabel\":\"SAFETY_FORKLIFT\",\"activity\":\"Moving pallet inside Robotics Lab\"}");
        }, fixedClock)) {
            seedEmployees(app);
            var arbitrarySpec = EdgeDetectionPipelineSpec.withArbitraryObjectTracking(
                    EdgeDetectionPipelineSpec.DetectorEngine.RF_DETR,
                    EdgeDetectionPipelineSpec.ArbitraryObjectTracker.SAM_2,
                    EdgeDetectionPipelineSpec.ComputeTarget.EDGE_DEVICE);

            CameraFrameMetadata cropFrame = new CameraFrameMetadata(
                    CameraId.of("CAM-EDGE-04"),
                    ZoneId.of("ZONE-LAB-A"),
                    Instant.parse("2026-12-03T15:10:00Z"),
                    "rtsp://cam-edge-04/full-scene",
                    null,
                    "TRK-SAM2-99",
                    new BoundingBox(320, 140, 192, 192),
                    "rtsp://cam-edge-04/crop-99",
                    arbitrarySpec);

            var res = app.futureVisualMonitoring.inspectWorkZoneFrame(cropFrame);
            assertTrue(res.isOk());
            var tracked = assertInstanceOf(VisualPaceAssessment.ArbitraryObjectTracked.class,
                    ((Result.Ok<VisualPaceAssessment, VisionPorts.VisionFailure>) res).value());
            assertEquals("SAFETY_FORKLIFT", tracked.objectLabel());
            assertEquals(EdgeDetectionPipelineSpec.ArbitraryObjectTracker.SAM_2, tracked.segmentationEngine());
            assertEquals("rtsp://cam-edge-04/crop-99", capturedUri[0],
                    "Small VLM Qwen3-VL 4B must receive ONLY the cropped frame URI, not raw full scene");
            assertTrue(capturedPrompt[0].contains("RF_DETR+BOT_SORT+OSNET+SAM_2"));
        }
    }

    @Test
    void vlmCircuitBreakerProtectsCameraPipelineWhenModelTimesOut() {
        var fixedClock = Clock.fixed(Instant.parse("2026-12-03T15:00:00Z"), ZoneOffset.UTC);
        AtomicInteger calls = new AtomicInteger();

        try (CompositionRoot app = CompositionRoot.createWithCustomVision(false, (modelId, prompt, uri) -> {
            calls.incrementAndGet();
            return Result.err(new VisionPorts.VisionFailure.ModelTimeoutUnknown("vLLM GPU node timed out"));
        }, fixedClock)) {
            seedEmployees(app);
            CameraFrameMetadata frame = new CameraFrameMetadata(
                    CameraId.of("CAM-02"), ZoneId.of("ZONE-MAIN"),
                    Instant.parse("2026-12-03T15:00:00Z"), "rtsp://cam/f3", EmployeeId.of("EMP-101"));

            // Threshold = 3 consecutive timeouts -> 4th call short-circuits immediately
            for (int i = 0; i < 3; i++) {
                assertTrue(app.futureVisualMonitoring.inspectWorkZoneFrame(frame).isErr());
            }
            var fastFail = app.futureVisualMonitoring.inspectWorkZoneFrame(frame);
            assertTrue(fastFail.isErr());
            assertInstanceOf(VisionPorts.VisionFailure.ModelCircuitOpen.class,
                    ((Result.Err<VisualPaceAssessment, VisionPorts.VisionFailure>) fastFail).error());
            assertEquals(3, calls.get());
        }
    }
}
