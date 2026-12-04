package com.klu.attendance.attendance.infrastructure;

import com.klu.attendance.attendance.domain.AttendanceRecord;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Versioned File Adapter (CO5 Annex C.2):
 * Publishes an explicit text schema contract ({@code SCHEMA=ATTENDANCE_AUDIT_V1}) using
 * {@code try-with-resources} instead of brittle Java {@code Serializable} object streams.
 */
public final class CsvAuditExportAdapter {

    public static final String SCHEMA_HEADER = "SCHEMA=ATTENDANCE_AUDIT_V1";
    public static final String COLUMN_HEADER = "record_id,employee_id,shift_id,date,state,net_worked_minutes,version";

    public record ExportedAuditRow(
            String recordId,
            String employeeId,
            String shiftId,
            String attendanceDate,
            String stateLabel,
            long netWorkedMinutes,
            long version
    ) {
    }

    public void exportToPath(Path target, List<AttendanceRecord> records) throws IOException {
        Objects.requireNonNull(target);
        Objects.requireNonNull(records);
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            writer.write(SCHEMA_HEADER);
            writer.newLine();
            writer.write(COLUMN_HEADER);
            writer.newLine();
            for (AttendanceRecord r : records) {
                writer.write(String.join(",",
                        sanitize(r.recordId().value()),
                        sanitize(r.employeeId().value()),
                        sanitize(r.shiftId().value()),
                        r.attendanceDate().toString(),
                        r.state().label(),
                        Long.toString(r.netWorkedMinutesOrZero()),
                        Long.toString(r.version())));
                writer.newLine();
            }
        }
    }

    public List<ExportedAuditRow> readFromPath(Path source) throws IOException {
        Objects.requireNonNull(source);
        try (BufferedReader reader = Files.newBufferedReader(source, StandardCharsets.UTF_8)) {
            String schema = reader.readLine();
            if (!SCHEMA_HEADER.equals(schema)) {
                throw new IllegalArgumentException("Unsupported or missing audit schema header: " + schema);
            }
            String columns = reader.readLine();
            if (!COLUMN_HEADER.equals(columns)) {
                throw new IllegalArgumentException("Unexpected audit column header: " + columns);
            }
            List<ExportedAuditRow> rows = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                String[] cols = line.split(",", -1);
                if (cols.length != 7) {
                    throw new IllegalArgumentException("Malformed audit row: " + line);
                }
                rows.add(new ExportedAuditRow(
                        cols[0], cols[1], cols[2], cols[3], cols[4],
                        Long.parseLong(cols[5]), Long.parseLong(cols[6])));
            }
            return List.copyOf(rows);
        }
    }

    private static String sanitize(String raw) {
        return raw.replace(",", "_").replace("\n", "").replace("\r", "");
    }
}
