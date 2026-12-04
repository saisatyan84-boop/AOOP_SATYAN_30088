package com.klu.attendance.bootstrap;

import com.klu.attendance.attendance.application.PunchCommand;
import com.klu.attendance.attendance.application.PunchOutcome;
import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.infrastructure.LegacyBiometricCsvAdapter;
import com.klu.attendance.compliance.application.LeaveApprovalService;
import com.klu.attendance.compliance.chain.RegularizationApprovalChain;
import com.klu.attendance.compliance.domain.DepartmentShiftRoster;
import com.klu.attendance.payroll.domain.AttendancePayStatement;
import com.klu.attendance.shared.domain.DomainIds.CameraId;
import com.klu.attendance.shared.domain.DomainIds.DepartmentId;
import com.klu.attendance.shared.domain.DomainIds.DeviceId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.PayCycleId;
import com.klu.attendance.shared.domain.DomainIds.RegularizationId;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.DomainIds.ZoneId;
import com.klu.attendance.shared.domain.GeoPoint;
import com.klu.attendance.shared.domain.Money;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.shared.domain.WorkWindow;
import com.klu.attendance.spatial.application.VirtualDomeTrackingService;
import com.klu.attendance.spatial.domain.IdentificationSignal;
import com.klu.attendance.vision.domain.BoundingBox;
import com.klu.attendance.vision.domain.CameraFrameMetadata;
import com.klu.attendance.vision.domain.EdgeDetectionPipelineSpec;
import com.klu.attendance.workforce.domain.Employee;
import com.klu.attendance.workforce.domain.ShiftSchedule;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * End-to-End Live Demonstration covering CO1 through CO6 for Faculty Defence (25CS2205E).
 */
public final class AttendanceSystemDemo {

    public static void main(String[] args) {
        System.out.println("==========================================================================");
        System.out.println("  K L UNIVERSITY | 25CS2205E AOOP CAPSTONE PROJECT DEMONSTRATION          ");
        System.out.println("  EMPLOYEE ATTENDANCE MANAGEMENT (MODULAR MONOLITH, CO1 - CO6)            ");
        System.out.println("==========================================================================\n");

        try (CompositionRoot app = CompositionRoot.createDefault(false)) {
            ShiftId dayShiftId = ShiftId.of("SHIFT-DAY");
            DepartmentId engDept = DepartmentId.of("DEPT-ENG");
            EmployeeId alice = EmployeeId.of("EMP-101");
            EmployeeId bob = EmployeeId.of("EMP-102");

            // CO1 & CO3: Builder enforcing cross-field shift rules & exact Money in minor units
            ShiftSchedule dayShift = ShiftSchedule.builder(dayShiftId, "General Engineering Shift")
                    .window(LocalTime.of(9, 0), LocalTime.of(17, 30))
                    .graceMinutes(15)
                    .maxBreakMinutes(45)
                    .hourlyBaseRate(Money.rupees(600))
                    .build();
            app.workforceService.registerShift(dayShift);
            app.workforceService.registerEmployee(new Employee(
                    alice, "Alice Sharma", engDept, dayShiftId, 12, Set.of("BADGE-101")));
            app.workforceService.registerEmployee(new Employee(
                    bob, "Bob Reddy", engDept, dayShiftId, 10, Set.of("BADGE-102")));

            // CO6 ACL: Translate hardware biometric vendor frames into domain commands
            Instant tIn = Instant.parse("2026-12-03T09:20:00Z"); // 20 mins late (> 15m grace)
            Instant tBreakStart = Instant.parse("2026-12-03T13:00:00Z");
            Instant tBreakEnd = Instant.parse("2026-12-03T13:30:00Z");
            Instant tOut = Instant.parse("2026-12-03T19:00:00Z"); // includes overtime

            String rawInFrame = LegacyBiometricCsvAdapter.formatSampleFrame(
                    "GATE-A", "EMP-101", tIn, "CLK_IN", "EVT-1");
            PunchCommand cmdIn = app.biometricAcl.translateVendorFrame(rawInFrame)
                    .unwrapOrThrow(err -> new IllegalStateException(err.message()));

            // CO4 Idempotency: send the same request twice (simulating timeout replay)
            Result<PunchOutcome, AttendanceFailure> r1 = app.punchIngestion.ingest(cmdIn);
            Result<PunchOutcome, AttendanceFailure> r2 = app.punchIngestion.ingest(cmdIn);
            System.out.println("[CO1/CO4] First Check-In      : " + r1);
            System.out.println("[CO4]     Idempotent Replay   : " + r2);

            // CO3 State Machine + CO5 Bounded Executor Pipeline
            CompletableFuture<Result<PunchOutcome, AttendanceFailure>> breakOut = app.asyncPipeline.submit(
                    new PunchCommand(com.klu.attendance.shared.domain.DomainIds.IdempotencyKey.of("REQ-2"),
                            alice, tBreakStart, PunchCommand.PunchType.BREAK_START, "GATE-A"));
            breakOut.join();
            app.punchIngestion.ingest(new PunchCommand(
                    com.klu.attendance.shared.domain.DomainIds.IdempotencyKey.of("REQ-3"),
                    alice, tBreakEnd, PunchCommand.PunchType.BREAK_END, "GATE-A"));
            Result<PunchOutcome, AttendanceFailure> checkedOut = app.punchIngestion.ingest(new PunchCommand(
                    com.klu.attendance.shared.domain.DomainIds.IdempotencyKey.of("REQ-4"),
                    alice, tOut, PunchCommand.PunchType.CLOCK_OUT, "GATE-A"));
            System.out.println("[CO1/CO3] Check-Out Outcome   : " + checkedOut);

            // CO5 Write Skew Prevention via Aggregate Boundary
            LocalDate date = LocalDate.of(2026, 12, 3);
            app.rosterRepository.saveNew(DepartmentShiftRoster.create(
                    engDept, date, dayShiftId, 1, Set.of(alice, bob)));
            LeaveApprovalService.LeaveDecision d1 = app.leaveApprovalService.requestLeave(engDept, date, dayShiftId, alice);
            LeaveApprovalService.LeaveDecision d2 = app.leaveApprovalService.requestLeave(engDept, date, dayShiftId, bob);
            System.out.println("[CO5]     Leave #1 (Alice)    : " + d1);
            System.out.println("[CO5]     Leave #2 (Bob)      : " + d2 + "  <-- Write Skew blocked!");

            // CO3 Chain of Responsibility
            var chainRes = app.regularizationChain.evaluate(new RegularizationApprovalChain.RegularizationCommand(
                    RegularizationId.next(),
                    bob,
                    PayCycleId.of("2026-12"),
                    WorkWindow.of(Instant.parse("2026-12-03T09:00:00Z"), Instant.parse("2026-12-03T17:30:00Z")),
                    "Biometric terminal offline during morning sync",
                    true,
                    false));
            System.out.println("[CO3]     Regularization Chain: " + chainRes);

            // CO1 Exact Money + CO4/CO5 Transactional Outbox & Idempotent Payroll Relay
            var rec = app.attendanceRepository.findByEmployeeAndDate(alice, date).orElseThrow();
            AttendancePayStatement stmt = app.payrollFacade.settleAndStage(
                    PayCycleId.of("2026-12"), alice, rec.netWorkedMinutesOrZero(),
                    dayShift.expectedShiftMinutes(), dayShift.hourlyBaseRate(), Instant.now());
            int relayed = app.payrollFacade.flushPendingDisbursements();
            System.out.println("[CO1/CO6] Payroll Statement   : " + stmt);
            System.out.println("[CO4/CO5] Outbox Relayed Count: " + relayed
                    + " | Unique ERP Credits: " + app.payrollGateway.uniqueDisbursementCount());

            // CO6 Observability & Health
            System.out.println("[CO6]     Health Status       : " + app.health.aggregateStatus()
                    + " " + app.health.evaluateAll());
            System.out.println("[CO6]     Metrics Snapshot    : " + app.metrics.snapshotCounters());

            // Smart Dome + Health Concern + Privacy Shield + Future VLM Visual Monitoring Demo
            EmployeeId seniorStaff = EmployeeId.of("EMP-103");
            app.workforceService.registerEmployee(new Employee(
                    seniorStaff, "Rao Senior Engineer", engDept, dayShiftId, 15, Set.of("BADGE-103"),
                    "LAB_INSPECTOR", ZoneId.of("ZONE-LAB-A"), Employee.HealthRiskProfile.ELDERLY_OR_HEALTH_CONCERN, 30));

            Instant p1 = Instant.parse("2026-12-03T09:05:00Z");
            app.smartDomeService.processPing(new VirtualDomeTrackingService.TelemetryPing(
                    seniorStaff, GeoPoint.of(-200.0, 0.0),
                    new IdentificationSignal.CompanyWearableSignal(DeviceId.of("WEAR-103"), 88), p1));
            app.smartDomeService.processPing(new VirtualDomeTrackingService.TelemetryPing(
                    seniorStaff, GeoPoint.of(-200.5, 0.0),
                    new IdentificationSignal.CompanyWearableSignal(DeviceId.of("WEAR-103"), 87), p1.plusSeconds(240)));

            app.smartDomeService.startPersonalPrivateTime(alice, Instant.parse("2026-12-03T13:00:00Z"));
            boolean workMsgSent = app.smartDomeService.dispatchWorkNotificationIfPermitted(
                    alice, "Sprint Standup", "Join standup now");
            var vlmDuringPersonal = app.futureVisualMonitoring.inspectWorkZoneFrame(new CameraFrameMetadata(
                    CameraId.of("CAM-01"), ZoneId.of("ZONE-MAIN"), Instant.parse("2026-12-03T13:05:00Z"),
                    "rtsp://cam-01/frame-88", alice));
            app.smartDomeService.endPersonalPrivateTime(alice, Instant.parse("2026-12-03T13:20:00Z"));
            var vlmActiveWork = app.futureVisualMonitoring.inspectWorkZoneFrame(new CameraFrameMetadata(
                    CameraId.of("CAM-01"),
                    ZoneId.of("ZONE-MAIN"),
                    Instant.parse("2026-12-03T14:00:00Z"),
                    "rtsp://cam-01/frame-99",
                    alice,
                    "TRK-BOTSORT-101",
                    new BoundingBox(120, 80, 224, 384),
                    "rtsp://cam-01/frame-99#crop=120,80,224,384",
                    EdgeDetectionPipelineSpec.defaultGpu()));

            System.out.println("[DOME]    Authority Alerts    : " + app.authorityAlertLog.size()
                    + " (latest=" + app.authorityAlertLog.get(app.authorityAlertLog.size() - 1).severity() + ")");
            System.out.println("[PRIVACY] Work Msg During Break: sent=" + workMsgSent
                    + " | VLM Personal=" + vlmDuringPersonal);
            System.out.println("[VISION]  Future VLM Active   : " + vlmActiveWork);

            System.out.println("\n[DONE] End-to-End Employee Attendance Management Walkthrough Completed.");
        }
    }
}
