package com.klu.attendance.co5;

import com.klu.attendance.attendance.application.BiometricIngestionPipeline;
import com.klu.attendance.attendance.application.PunchCommand;
import com.klu.attendance.attendance.application.PunchOutcome;
import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.domain.AttendanceRecord;
import com.klu.attendance.attendance.infrastructure.CsvAuditExportAdapter;
import com.klu.attendance.attendance.infrastructure.InMemoryAttendanceRepository;
import com.klu.attendance.compliance.application.LeaveApprovalService;
import com.klu.attendance.compliance.application.ShiftSwapCoordinator;
import com.klu.attendance.compliance.domain.DepartmentShiftRoster;
import com.klu.attendance.compliance.infrastructure.InMemoryDepartmentRosterRepository;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;
import com.klu.attendance.shared.domain.DomainIds.DepartmentId;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.IdempotencyKey;
import com.klu.attendance.shared.domain.DomainIds.ShiftId;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.shared.domain.RosterSnapshotPublisher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CO5 Verification Suite: Field Safety Audit (Reflection), Optimistic Version Conflict,
 * Write-Skew Prevention without SERIALIZABLE, Deadlock-Free Lock Ordering,
 * Bounded Queue Back-Pressure, JMM Safe Publication, and Versioned File Export.
 */
class Co5ConcurrencyAndAuditTest {

    @Test
    void reflectionAuditVerifiesEveryMutableOrConcurrentFieldIsClassified() throws IOException, ClassNotFoundException {
        Path mainClassesRoot = Path.of("target", "classes", "com", "klu", "attendance");
        assertTrue(Files.exists(mainClassesRoot), "target/classes must exist during test run");

        List<String> unclassified = new ArrayList<>();
        try (var walk = Files.walk(mainClassesRoot)) {
            List<Path> classFiles = walk.filter(p -> p.toString().endsWith(".class")).toList();
            for (Path cf : classFiles) {
                String rel = Path.of("target", "classes").relativize(cf).toString()
                        .replace('/', '.').replace('\\', '.');
                String fqcn = rel.substring(0, rel.length() - ".class".length());
                Class<?> cls = Class.forName(fqcn);
                if (cls.isRecord() || cls.isEnum() || cls.isAnnotation() || cls.isInterface()) {
                    continue;
                }
                for (Field f : cls.getDeclaredFields()) {
                    if (f.isSynthetic()) continue;
                    boolean isFinal = Modifier.isFinal(f.getModifiers());
                    boolean isImmutableType = isKnownImmutableType(f.getType());
                    if (!isFinal || !isImmutableType) {
                        if (!f.isAnnotationPresent(DomainAnnotations.ThreadSafeState.class)) {
                            unclassified.add(cls.getSimpleName() + "." + f.getName()
                                    + " (final=" + isFinal + ", type=" + f.getType().getSimpleName() + ")");
                        }
                    }
                }
            }
        }
        assertTrue(unclassified.isEmpty(),
                "Unclassified mutable/non-immutable fields found (CO5 Three Safe States audit): " + unclassified);
    }

    private static boolean isKnownImmutableType(Class<?> t) {
        return t.isPrimitive()
                || t.isEnum()
                || t.isRecord()
                || t == String.class
                || t == Instant.class
                || t == LocalDate.class
                || t == java.time.LocalTime.class
                || t == java.time.ZoneOffset.class
                || t.isAnnotationPresent(DomainAnnotations.ValueObject.class);
    }

    @Test
    void optimisticConcurrencyPreventsLostUpdatesOnConcurrentPunchMutations() {
        InMemoryAttendanceRepository repo = new InMemoryAttendanceRepository();
        EmployeeId emp = EmployeeId.of("EMP-501");
        LocalDate date = LocalDate.of(2026, 12, 3);
        Instant t09 = Instant.parse("2026-12-03T09:00:00Z");
        Instant t17 = Instant.parse("2026-12-03T17:30:00Z");

        AttendanceRecord initial = AttendanceRecord.schedule(
                AttendanceRecordId.of("ATT-OCC"), emp, ShiftId.of("DAY"), date, t09, t17);
        initial.clockIn(t09, false);
        assertTrue(repo.saveWithExpectedVersion(initial, -1L).isOk());

        // Two callers load v1 concurrently
        AttendanceRecord callerA = repo.findById(initial.recordId()).orElseThrow();
        AttendanceRecord callerB = repo.findById(initial.recordId()).orElseThrow();
        assertEquals(1L, callerA.version());

        callerA.startBreak(Instant.parse("2026-12-03T12:00:00Z"));
        assertTrue(repo.saveWithExpectedVersion(callerA, 1L).isOk());

        callerB.clockOut(t17);
        var staleWrite = repo.saveWithExpectedVersion(callerB, 1L);
        assertTrue(staleWrite.isErr());
        assertInstanceOf(AttendanceFailure.OptimisticVersionConflict.class,
                ((Result.Err<AttendanceRecord, AttendanceFailure.ExpectedDomainFailure>) staleWrite).error());
    }

    @Test
    void writeSkewIsPreventedUnderConcurrentDepartmentLeaveRequests() throws InterruptedException {
        InMemoryDepartmentRosterRepository rosterRepo = new InMemoryDepartmentRosterRepository();
        DepartmentId dept = DepartmentId.of("DEPT-SRE");
        LocalDate date = LocalDate.of(2026, 12, 3);
        ShiftId shift = ShiftId.of("ONCALL");

        Set<EmployeeId> staff = new HashSet<>();
        for (int i = 1; i <= 8; i++) {
            staff.add(EmployeeId.of("EMP-" + i));
        }
        // Minimum required staff = 2 -> at most 6 of 8 can be granted leave concurrently!
        rosterRepo.saveNew(DepartmentShiftRoster.create(dept, date, shift, 2, staff));
        LeaveApprovalService service = new LeaveApprovalService(rosterRepo, 16);

        CountDownLatch startGate = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(8);
        List<CompletableFuture<LeaveApprovalService.LeaveDecision>> futures = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            EmployeeId emp = EmployeeId.of("EMP-" + i);
            futures.add(CompletableFuture.supplyAsync(() -> {
                try {
                    startGate.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return service.requestLeave(dept, date, shift, emp);
            }, pool));
        }
        startGate.countDown();

        long approvedCount = futures.stream()
                .map(CompletableFuture::join)
                .filter(d -> d instanceof LeaveApprovalService.LeaveApproved)
                .count();
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));

        DepartmentShiftRoster finalRoster = rosterRepo.find(dept, date, shift).orElseThrow();
        assertEquals(6L, approvedCount);
        assertEquals(2, finalRoster.activeCount(), "Write skew must NEVER reduce active staff below 2");
    }

    @Test
    void orderedLockAcquisitionPreventsDeadlockDuringCrossSwaps() throws InterruptedException {
        ShiftSwapCoordinator coordinator = new ShiftSwapCoordinator();
        EmployeeId a = EmployeeId.of("EMP-A");
        EmployeeId b = EmployeeId.of("EMP-B");
        coordinator.registerAssignment(a, ShiftId.of("MORNING"));
        coordinator.registerAssignment(b, ShiftId.of("NIGHT"));

        var pool = Executors.newFixedThreadPool(4);
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            boolean flip = (i % 2 == 0);
            tasks.add(CompletableFuture.runAsync(
                    () -> coordinator.swapShifts(flip ? a : b, flip ? b : a), pool));
        }
        CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).join();
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        assertNotNull(coordinator.shiftOf(a));
        assertNotNull(coordinator.shiftOf(b));
    }

    @Test
    void boundedPipelineEnforcesBackpressureUnderOverload() throws Exception {
        CountDownLatch blockWorkers = new CountDownLatch(1);
        try (BiometricIngestionPipeline pipeline = new BiometricIngestionPipeline(cmd -> {
            try {
                blockWorkers.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return Result.ok(new PunchOutcome(AttendanceRecordId.of("ATT-BP"), "CHECKED_IN", false, 1L, false));
        }, 1, 1)) {
            PunchCommand c1 = new PunchCommand(IdempotencyKey.of("BP-1"), EmployeeId.of("EMP-1"),
                    Instant.parse("2026-12-03T09:00:00Z"), PunchCommand.PunchType.CLOCK_IN, "G1");
            PunchCommand c2 = new PunchCommand(IdempotencyKey.of("BP-2"), EmployeeId.of("EMP-2"),
                    Instant.parse("2026-12-03T09:00:00Z"), PunchCommand.PunchType.CLOCK_IN, "G1");
            PunchCommand c3 = new PunchCommand(IdempotencyKey.of("BP-3"), EmployeeId.of("EMP-3"),
                    Instant.parse("2026-12-03T09:00:00Z"), PunchCommand.PunchType.CLOCK_IN, "G1");

            var f1 = pipeline.submit(c1);
            var f2 = pipeline.submit(c2);
            var f3 = pipeline.submit(c3); // Exceeds 1 worker + 1 queued slot -> backpressure!
            var f4 = pipeline.submit(c3);

            boolean anySaturated = List.of(f3.join(), f4.join()).stream()
                    .anyMatch(r -> r instanceof Result.Err<PunchOutcome, AttendanceFailure> err
                            && err.error() instanceof AttendanceFailure.BackpressureQueueSaturated);
            blockWorkers.countDown();
            f1.join();
            f2.join();
            assertTrue(anySaturated, "Bounded queue must shed excess load with BackpressureQueueSaturated");
        }
    }

    @Test
    void jmmSafePublicationAndVersionedFileExportRoundTrip(@TempDir Path tempDir) throws IOException {
        RosterSnapshotPublisher<EmployeeId, ShiftId> publisher = new RosterSnapshotPublisher<>();
        publisher.publishSnapshot(Map.of(EmployeeId.of("EMP-1"), ShiftId.of("DAY")));
        assertEquals(ShiftId.of("DAY"), publisher.readSnapshot().get(EmployeeId.of("EMP-1")));

        AttendanceRecord rec = AttendanceRecord.schedule(
                AttendanceRecordId.of("ATT-FILE"), EmployeeId.of("EMP-1"), ShiftId.of("DAY"),
                LocalDate.of(2026, 12, 3),
                Instant.parse("2026-12-03T09:00:00Z"),
                Instant.parse("2026-12-03T18:00:00Z"));
        rec.clockIn(Instant.parse("2026-12-03T09:00:00Z"), false);
        rec.clockOut(Instant.parse("2026-12-03T18:00:00Z"));

        Path csv = tempDir.resolve("audit.csv");
        CsvAuditExportAdapter adapter = new CsvAuditExportAdapter();
        adapter.exportToPath(csv, List.of(rec));
        var rows = adapter.readFromPath(csv);
        assertEquals(1, rows.size());
        assertEquals(540L, rows.get(0).netWorkedMinutes());
        assertEquals("CHECKED_OUT", rows.get(0).stateLabel());
    }
}
