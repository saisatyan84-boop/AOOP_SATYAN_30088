package com.klu.attendance.spatial.ports;

import com.klu.attendance.shared.domain.DomainAnnotations;
import com.klu.attendance.shared.domain.DomainIds.EmployeeId;
import com.klu.attendance.shared.domain.DomainIds.ZoneId;
import com.klu.attendance.spatial.domain.IdentificationSignal;
import com.klu.attendance.spatial.domain.TelemetryAlert;

import java.time.Instant;
import java.util.Optional;

public final class SpatialPorts {
    private SpatialPorts() {
    }

    @DomainAnnotations.ValueObject
    public record SpatialEmployeeProfile(
            EmployeeId employeeId,
            String workRole,
            ZoneId assignedWorkZoneId,
            boolean elderlyOrHealthConcern,
            int dailyPersonalAllowanceMinutes
    ) {
    }

    public interface ProfileLookupPort {
        Optional<SpatialEmployeeProfile> findProfile(EmployeeId employeeId);
    }

    public interface AuthorityAlertPort {
        void notifyAuthority(TelemetryAlert alert);
    }

    public interface WorkNotificationPort {
        void sendWorkNotification(EmployeeId employeeId, String title, String message);
    }

    public interface DomeCheckInBridgePort {
        void onFirstDomeIdentification(EmployeeId employeeId, IdentificationSignal signal, Instant timestamp);
    }

    public interface EmployeePrivacyStatusPort {
        boolean isOnPersonalPrivateTime(EmployeeId employeeId);
    }
}
