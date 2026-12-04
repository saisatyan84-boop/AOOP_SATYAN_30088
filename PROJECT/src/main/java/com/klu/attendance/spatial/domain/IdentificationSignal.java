package com.klu.attendance.spatial.domain;

import com.klu.attendance.shared.domain.DomainIds.DeviceId;

import java.util.Objects;

/**
 * Closed multi-signal identification hierarchy when an employee enters the Virtual Dome (CO1):
 * supports company wearable/special device, RFID/NFC ID card, or registered mobile phone.
 */
public sealed interface IdentificationSignal permits
        IdentificationSignal.CompanyWearableSignal,
        IdentificationSignal.RfidCardSignal,
        IdentificationSignal.MobilePhoneSignal {

    DeviceId deviceId();
    String channelName();

    record CompanyWearableSignal(DeviceId deviceId, int batteryPercent) implements IdentificationSignal {
        public CompanyWearableSignal {
            Objects.requireNonNull(deviceId);
            if (batteryPercent < 0 || batteryPercent > 100) {
                throw new IllegalArgumentException("batteryPercent must be in [0, 100]");
            }
        }

        @Override public String channelName() { return "COMPANY_WEARABLE"; }
    }

    record RfidCardSignal(DeviceId deviceId, String badgeToken) implements IdentificationSignal {
        public RfidCardSignal {
            Objects.requireNonNull(deviceId);
            if (badgeToken == null || badgeToken.isBlank()) {
                throw new IllegalArgumentException("badgeToken cannot be blank");
            }
        }

        @Override public String channelName() { return "RFID_ID_CARD"; }
    }

    record MobilePhoneSignal(DeviceId deviceId, String bleUuid) implements IdentificationSignal {
        public MobilePhoneSignal {
            Objects.requireNonNull(deviceId);
            if (bleUuid == null || bleUuid.isBlank()) {
                throw new IllegalArgumentException("bleUuid cannot be blank");
            }
        }

        @Override public String channelName() { return "MOBILE_BLE"; }
    }
}
