package com.klu.attendance.attendance.ports;

import com.klu.attendance.attendance.application.PunchOutcome;
import com.klu.attendance.attendance.domain.AttendanceFailure;
import com.klu.attendance.shared.domain.DomainIds.IdempotencyKey;
import com.klu.attendance.shared.domain.Result;

import java.util.function.Supplier;

/**
 * Idempotency store preventing duplicate attendance transitions across network retries and timeouts (CO4).
 */
public interface IdempotencyStore {
    Result<PunchOutcome, AttendanceFailure> executeIdempotently(
            IdempotencyKey key,
            String payloadFingerprint,
            Supplier<Result<PunchOutcome, AttendanceFailure>> action);
}
