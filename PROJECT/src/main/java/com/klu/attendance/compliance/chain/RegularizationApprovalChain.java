package com.klu.attendance.compliance.chain;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.PayCycleId;
import com.klu.attendance.shared.domain.DomainIds.RegularizationId;
import com.klu.attendance.shared.domain.WorkWindow;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * CHAIN OF RESPONSIBILITY (CO3): Multi-stage approval pipeline for missed-punch regularization requests.
 * Stages: {@code PayrollLockCheck -> TeamLeadApproval -> HrComplianceApproval}.
 */
public final class RegularizationApprovalChain {

    public record RegularizationCommand(
            RegularizationId requestId,
            EmployeeId employeeId,
            PayCycleId payCycleId,
            WorkWindow requestedWindow,
            String reason,
            boolean teamLeadSignedOff,
            boolean hrSignedOff
    ) {
        public RegularizationCommand {
            Objects.requireNonNull(requestId);
            Objects.requireNonNull(employeeId);
            Objects.requireNonNull(payCycleId);
            Objects.requireNonNull(requestedWindow);
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("Regularization reason cannot be blank");
            }
        }
    }

    public record ApprovalResult(boolean approved, List<String> auditTrail, String rejectionReason) {
        public ApprovalResult {
            auditTrail = List.copyOf(auditTrail);
        }

        public static ApprovalResult accept(List<String> trail) {
            return new ApprovalResult(true, trail, "");
        }

        public static ApprovalResult reject(List<String> trail, String reason) {
            return new ApprovalResult(false, trail, reason);
        }
    }

    public interface Step {
        ApprovalResult handle(RegularizationCommand cmd, List<String> trail);
    }

    private abstract static class BaseStep implements Step {
        @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
        private final Step next;

        protected BaseStep(Step next) {
            this.next = next;
        }

        protected ApprovalResult proceed(RegularizationCommand cmd, List<String> trail) {
            return next == null ? ApprovalResult.accept(trail) : next.handle(cmd, trail);
        }
    }

    public static final class PayrollFreezeGuardStep extends BaseStep {
        @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
        private final Set<PayCycleId> frozenCycles;

        public PayrollFreezeGuardStep(Set<PayCycleId> frozenCycles, Step next) {
            super(next);
            this.frozenCycles = Set.copyOf(Objects.requireNonNull(frozenCycles));
        }

        @Override
        public ApprovalResult handle(RegularizationCommand cmd, List<String> trail) {
            if (frozenCycles.contains(cmd.payCycleId())) {
                trail.add("REJECTED_BY_PAYROLL_FREEZE_GUARD");
                return ApprovalResult.reject(trail, "Pay cycle " + cmd.payCycleId() + " is already frozen");
            }
            trail.add("PASSED_PAYROLL_FREEZE_GUARD");
            return proceed(cmd, trail);
        }
    }

    public static final class TeamLeadApprovalStep extends BaseStep {
        public TeamLeadApprovalStep(Step next) {
            super(next);
        }

        @Override
        public ApprovalResult handle(RegularizationCommand cmd, List<String> trail) {
            if (!cmd.teamLeadSignedOff()) {
                trail.add("REJECTED_BY_TEAM_LEAD");
                return ApprovalResult.reject(trail, "Missing Team Lead sign-off");
            }
            trail.add("APPROVED_BY_TEAM_LEAD");
            return proceed(cmd, trail);
        }
    }

    public static final class HrComplianceStep extends BaseStep {
        private final long maxRegularizedMinutes;

        public HrComplianceStep(long maxRegularizedMinutes, Step next) {
            super(next);
            this.maxRegularizedMinutes = maxRegularizedMinutes;
        }

        @Override
        public ApprovalResult handle(RegularizationCommand cmd, List<String> trail) {
            if (cmd.requestedWindow().durationMinutes() > maxRegularizedMinutes && !cmd.hrSignedOff()) {
                trail.add("REJECTED_BY_HR_COMPLIANCE");
                return ApprovalResult.reject(trail,
                        "Requested window exceeds " + maxRegularizedMinutes + " minutes without HR sign-off");
            }
            trail.add("APPROVED_BY_HR_COMPLIANCE");
            return proceed(cmd, trail);
        }
    }

    @DomainAnnotations.ThreadSafeState(category = DomainAnnotations.StateCategory.IMMUTABLE)
    private final Step head;

    public RegularizationApprovalChain(Set<PayCycleId> frozenCycles, long hrThresholdMinutes) {
        Step hr = new HrComplianceStep(hrThresholdMinutes, null);
        Step lead = new TeamLeadApprovalStep(hr);
        this.head = new PayrollFreezeGuardStep(frozenCycles, lead);
    }

    public ApprovalResult evaluate(RegularizationCommand cmd) {
        Objects.requireNonNull(cmd);
        return head.handle(cmd, new ArrayList<>());
    }
}
