package com.klu.attendance.attendance.ports;

import com.klu.attendance.attendance.application.PunchCommand;
import com.klu.attendance.attendance.application.PunchOutcome;
import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.shared.domain.Result;

/**
 * Role Interface at the punch ingestion seam (CO2 ISP & CO3 Decorator seam).
 */
public interface PunchIngestionPort {
    Result<PunchOutcome, AttendanceFailure> ingest(PunchCommand command);
}
