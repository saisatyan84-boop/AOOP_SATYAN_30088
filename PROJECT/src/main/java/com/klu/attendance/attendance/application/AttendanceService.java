package com.klu.attendance.attendance.application;

import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.attendance.domain.AttendanceRecord;
import com.klu.attendance.attendance.domain.AttendanceState;
import com.klu.attendance.attendance.policy.ShiftEligibilityPolicy;
import com.klu.attendance.attendance.policy.ShiftSnapshot;
import com.klu.attendance.attendance.ports.AttendanceRepository;
import com.klu.attendance.attendance.ports.EmployeeShiftCatalogPort;
import com.klu.attendance.attendance.ports.PunchIngestionPort;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainEvent;
import com.klu.attendance.shared.domain.DomainEventPublisher;
import com.klu.attendance.shared.domain.DomainIds.AttendanceRecordId;
import com.klu.attendance.shared.domain.Result;
import com.klu.attendance.shared.observability.StructuredLogger;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Core Application Service for daily attendance state transitions (CO2, CO3, CO5).
 *
 * <p>Uses per-employee lock striping or optimistic version checking on repository writes,
 * and publishes domain events strictly AFTER persistence commits successfully.
 */
public final class AttendanceService implements PunchIngestionPort {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final AttendanceRepository repository;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final EmployeeShiftCatalogPort shiftCatalog;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final ShiftEligibilityPolicy eligibilityPolicy;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final DomainEventPublisher eventPublisher;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final StructuredLogger logger;

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final ZoneOffset zoneOffset;

    public AttendanceService(
            AttendanceRepository repository,
            EmployeeShiftCatalogPort shiftCatalog,
            ShiftEligibilityPolicy eligibilityPolicy,
            DomainEventPublisher eventPublisher,
            StructuredLogger logger,
            ZoneOffset zoneOffset) {
        this.repository = Objects.requireNonNull(repository);
        this.shiftCatalog = Objects.requireNonNull(shiftCatalog);
        this.eligibilityPolicy = Objects.requireNonNull(eligibilityPolicy);
        this.eventPublisher = Objects.requireNonNull(eventPublisher);
        this.logger = Objects.requireNonNull(logger);
        this.zoneOffset = Objects.requireNonNull(zoneOffset);
    }

    @Override
    public Result<PunchOutcome, AttendanceFailure> ingest(PunchCommand command) {
        Objects.requireNonNull(command, "command cannot be null");

        var shiftOpt = shiftCatalog.findActiveShiftFor(command.employeeId());
        if (shiftOpt.isEmpty()) {
            return Result.err(new AttendanceFailure.EmployeeNotFound(command.employeeId()));
        }
        ShiftSnapshot shift = shiftOpt.get();
        LocalDate date = command.timestamp().atZone(zoneOffset).toLocalDate();

        var existingOpt = repository.findByEmployeeAndDate(command.employeeId(), date);
        final AttendanceRecord record;
        final long expectedVersion;
        boolean lateArrival = false;

        if (existingOpt.isEmpty()) {
            if (command.punchType() != PunchCommand.PunchType.CLOCK_IN) {
                return Result.err(new AttendanceFailure.InvalidStateTransition(
                        "NONE", command.punchType().name()));
            }
            var decision = eligibilityPolicy.evaluate(command.employeeId(), shift, command.timestamp(), zoneOffset);
            if (!decision.eligible()) {
                return Result.err(new AttendanceFailure.ShiftNotEligible(decision.reason()));
            }
            lateArrival = decision.lateArrival();
            Instant scheduledStart = date.atTime(shift.startTime()).toInstant(zoneOffset);
            Instant scheduledEnd = shift.endTime().isAfter(shift.startTime())
                    ? date.atTime(shift.endTime()).toInstant(zoneOffset)
                    : date.plusDays(1).atTime(shift.endTime()).toInstant(zoneOffset);

            AttendanceRecordId newId = AttendanceRecordId.of(command.employeeId().value() + "@" + date);
            record = AttendanceRecord.schedule(
                    newId, command.employeeId(), shift.shiftId(), date, scheduledStart, scheduledEnd);
            expectedVersion = -1L;
        } else {
            record = existingOpt.get();
            expectedVersion = record.version();
            if (command.punchType() == PunchCommand.PunchType.CLOCK_IN
                    && record.state() instanceof AttendanceState.Scheduled) {
                var decision = eligibilityPolicy.evaluate(command.employeeId(), shift, command.timestamp(), zoneOffset);
                if (!decision.eligible()) {
                    return Result.err(new AttendanceFailure.ShiftNotEligible(decision.reason()));
                }
                lateArrival = decision.lateArrival();
            }
        }

        var transitionResult = applyTransition(record, command, lateArrival);
        if (transitionResult.isErr()) {
            AttendanceFailure.ExpectedDomainFailure err = switch (transitionResult) {
                case Result.Err<AttendanceState, AttendanceFailure.ExpectedDomainFailure> e -> e.error();
                case Result.Ok<AttendanceState, AttendanceFailure.ExpectedDomainFailure> ok ->
                        throw new IllegalStateException("Unreachable");
            };
            return Result.err(err);
        }

        List<DomainEvent> events = record.drainPendingEvents();
        var saveResult = repository.saveWithExpectedVersion(record, expectedVersion);
        if (saveResult.isErr()) {
            AttendanceFailure.ExpectedDomainFailure saveErr = switch (saveResult) {
                case Result.Err<AttendanceRecord, AttendanceFailure.ExpectedDomainFailure> e -> e.error();
                case Result.Ok<AttendanceRecord, AttendanceFailure.ExpectedDomainFailure> ok ->
                        throw new IllegalStateException("Unreachable");
            };
            return Result.err(saveErr);
        }

        AttendanceRecord saved = switch (saveResult) {
            case Result.Ok<AttendanceRecord, AttendanceFailure.ExpectedDomainFailure> ok -> ok.value();
            case Result.Err<AttendanceRecord, AttendanceFailure.ExpectedDomainFailure> e ->
                    throw new IllegalStateException("Unreachable");
        };

        // Post-commit event publication (CO3 Observer safety)
        eventPublisher.publishAll(events);
        logger.info("punch_ingested", Map.of(
                "employeeId", command.employeeId().value(),
                "recordId", saved.recordId().value(),
                "state", saved.state().label(),
                "version", String.valueOf(saved.version())
        ));

        boolean isLate = saved.state() instanceof AttendanceState.CheckedIn ci && ci.lateArrival()
                || saved.state() instanceof AttendanceState.CheckedOut co && co.lateArrival()
                || saved.state() instanceof AttendanceState.OnBreak ob && ob.lateArrival();

        return Result.ok(new PunchOutcome(
                saved.recordId(),
                saved.state().label(),
                isLate,
                saved.version(),
                false));
    }

    private Result<AttendanceState, AttendanceFailure.ExpectedDomainFailure> applyTransition(
            AttendanceRecord record, PunchCommand command, boolean lateArrival) {
        return switch (command.punchType()) {
            case CLOCK_IN -> record.clockIn(command.timestamp(), lateArrival).map(s -> (AttendanceState) s);
            case BREAK_START -> record.startBreak(command.timestamp()).map(s -> (AttendanceState) s);
            case BREAK_END -> record.endBreak(command.timestamp()).map(s -> (AttendanceState) s);
            case CLOCK_OUT -> record.clockOut(command.timestamp()).map(s -> (AttendanceState) s);
        };
    }
}
