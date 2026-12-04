package com.klu.attendance.payroll.ports;

import com.klu.attendance.payroll.domain.OutboxMessage;
import com.klu.attendance.shared.domain.Result;

/**
 * Port to external ERP Payroll disbursement service (CO3 DIP & CO4 Resilience).
 */
public interface PayrollGatewayPort {

    sealed interface DispatchError permits
            DispatchError.TransientFailure,
            DispatchError.TimeoutUnknown,
            DispatchError.PermanentRejection {
        String detail();

        record TransientFailure(String detail) implements DispatchError {}
        record TimeoutUnknown(String detail) implements DispatchError {}
        record PermanentRejection(String detail) implements DispatchError {}
    }

    Result<String, DispatchError> creditPayroll(OutboxMessage message);
}
