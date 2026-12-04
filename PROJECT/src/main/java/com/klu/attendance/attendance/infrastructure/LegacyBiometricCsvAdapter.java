package com.klu.attendance.attendance.infrastructure;

import com.klu.attendance.attendance.application.PunchCommand;
import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.IdempotencyKey;
import com.klu.attendance.shared.domain.Result;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Objects;

/**
 * ANTI-CORRUPTION LAYER (CO3 Adapter & CO6 ACL):
 * Translates raw hardware biometric vendor frames ({@code TERMINAL|BADGE_EMP|ISO_TS|OPCODE|EVENT_ID})
 * into strict, typed {@link PunchCommand} domain commands, isolating internal domain vocabulary
 * from vendor protocol quirks.
 */
public final class LegacyBiometricCsvAdapter {

    public Result<PunchCommand, AttendanceFailure> translateVendorFrame(String rawFrame) {
        if (rawFrame == null || rawFrame.isBlank()) {
            return Result.err(new AttendanceFailure.MalformedVendorPayload("Empty biometric frame"));
        }
        String[] parts = rawFrame.split("\\|", -1);
        if (parts.length != 5) {
            return Result.err(new AttendanceFailure.MalformedVendorPayload(
                    "Expected 5 pipe-delimited fields, found " + parts.length));
        }

        String terminal = parts[0].trim();
        String empRaw = parts[1].trim();
        String tsRaw = parts[2].trim();
        String opcode = parts[3].trim().toUpperCase();
        String vendorEventId = parts[4].trim();

        final Instant timestamp;
        try {
            timestamp = Instant.parse(tsRaw);
        } catch (DateTimeParseException ex) {
            return Result.err(new AttendanceFailure.MalformedVendorPayload("Invalid ISO timestamp: " + tsRaw));
        }

        PunchCommand.PunchType punchType = switch (opcode) {
            case "CLK_IN", "IN", "1" -> PunchCommand.PunchType.CLOCK_IN;
            case "BRK_S", "BREAK_IN", "2" -> PunchCommand.PunchType.BREAK_START;
            case "BRK_E", "BREAK_OUT", "3" -> PunchCommand.PunchType.BREAK_END;
            case "CLK_OUT", "OUT", "4" -> PunchCommand.PunchType.CLOCK_OUT;
            default -> null;
        };
        if (punchType == null) {
            return Result.err(new AttendanceFailure.MalformedVendorPayload("Unknown biometric opcode: " + opcode));
        }

        try {
            EmployeeId employeeId = EmployeeId.of(empRaw);
            IdempotencyKey key = IdempotencyKey.of(terminal + ":" + vendorEventId);
            return Result.ok(new PunchCommand(key, employeeId, timestamp, punchType, terminal));
        } catch (IllegalArgumentException ex) {
            return Result.err(new AttendanceFailure.MalformedVendorPayload(ex.getMessage()));
        }
    }

    public static String formatSampleFrame(
            String terminal, String empId, Instant ts, String opcode, String eventId) {
        Objects.requireNonNull(ts);
        return String.join("|", terminal, empId, ts.toString(), opcode, eventId);
    }
}
