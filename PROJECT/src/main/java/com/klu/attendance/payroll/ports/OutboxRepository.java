package com.klu.attendance.payroll.ports;

import com.klu.attendance.payroll.domain.OutboxMessage;
import com.klu.attendance.shared.domain.DomainIds.OutboxMessageId;
import com.klu.attendance.shared.domain.Result;

import java.util.List;

public interface OutboxRepository {
    void append(OutboxMessage message);
    List<OutboxMessage> findPending();
    List<OutboxMessage> findAll();
    void update(OutboxMessage updated);
    boolean exists(OutboxMessageId messageId);
}
