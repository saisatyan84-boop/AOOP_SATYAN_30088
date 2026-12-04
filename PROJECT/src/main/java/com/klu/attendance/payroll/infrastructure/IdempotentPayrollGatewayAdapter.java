package com.klu.attendance.payroll.infrastructure;

import com.klu.attendance.payroll.domain.OutboxMessage;
import com.klu.attendance.payroll.ports.PayrollGatewayPort;
import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.OutboxMessageId;
import com.klu.attendance.shared.domain.Money;
import com.klu.attendance.shared.domain.Result;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ANTI-CORRUPTION LAYER & IDEMPOTENT CONSUMER (CO4, CO5 & CO6):
 * Translates internal {@link OutboxMessage} into external ERP wire format ({@code ERP_V2|...})
 * and deduplicates deliveries by {@link OutboxMessageId} so crash-recovery replays never cause
 * double payroll disbursements.
 */
public final class IdempotentPayrollGatewayAdapter implements PayrollGatewayPort {

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap atomic putIfAbsent")
    private final ConcurrentHashMap<OutboxMessageId, String> processedReceipts = new ConcurrentHashMap<>();

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.GUARDED_BY, guardedBy = "ConcurrentHashMap")
    private final ConcurrentHashMap<OutboxMessageId, Money> disbursedLedger = new ConcurrentHashMap<>();

    @Override
    public Result<String, DispatchError> creditPayroll(OutboxMessage message) {
        Objects.requireNonNull(message);
        String erpPayload = toExternalErpPayload(message);
        String newReceipt = "ERP-RCPT-" + message.messageId().value();

        String existing = processedReceipts.putIfAbsent(message.messageId(), newReceipt);
        if (existing != null) {
            return Result.ok(existing); // Idempotent replay: zero duplicate credit!
        }
        disbursedLedger.put(message.messageId(), message.netPayable());
        return Result.ok(newReceipt + "::" + erpPayload);
    }

    public String toExternalErpPayload(OutboxMessage msg) {
        return "ERP_V2|"
                + msg.employeeId().value() + "|"
                + msg.payCycleId().value().replace("-", "") + "|"
                + msg.netPayable().currency().name() + "|"
                + msg.netPayable().minorUnits();
    }

    public int uniqueDisbursementCount() {
        return disbursedLedger.size();
    }

    public Map<OutboxMessageId, Money> disbursedLedgerSnapshot() {
        return Collections.unmodifiableMap(Map.copyOf(disbursedLedger));
    }
}
