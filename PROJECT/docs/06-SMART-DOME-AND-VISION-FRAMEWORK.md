# Smart Virtual Dome, Privacy Shield & Edge AI Camera Surveillance Framework

This specification documents how your **Smart Employee Attendance Management Vision** connects to our **CO1–CO6 Java 21 Modular Monolith**, how close the baseline project was before integration, and how the new `spatial` and `vision` bounded contexts bring the complete vision to life using rigorous Object-Oriented Programming.

---

## 1. Gap & Alignment Assessment ("How Close Was Our Baseline?")

Before integrating the Smart Dome vision, our baseline CO1–CO6 implementation already covered **~40–45%** of the architectural backbone, while **~55–60%** of the domain-specific spatial, health-safety, privacy-shield, and visual-LLM capabilities were newly designed and built:

| Vision Requirement | Baseline State (Before) | Integrated State (Now Built in `PROJECT`) |
| :--- | :--- | :--- |
| **Virtual Dome & Multi-Signal Identification** | Only `LegacyBiometricCsvAdapter` gate frames. | **`VirtualDome` + `IdentificationSignal` (`spatial`):** Supports `MobilePhoneSignal`, `RfidCardSignal`, and `CompanyWearableSignal`; auto-triggers idempotent check-in via `DomeCheckInBridgePort`. |
| **Role-Assigned Work Premises & Zone Alerts** | No coordinate geometry or work-zone mapping. | **`CampusZone` + `Employee.assignedWorkZoneId` (`workforce`/`spatial`):** Detects when an employee moves outside their assigned zone and emits `OutOfAssignedZoneAlert`. |
| **Stationary Dwell + Elderly/Health Escalation** | Not modeled. | **`DwellEscalationPolicy.RiskAwareDwellPolicy` (`CO2`):** Triggers `ProlongedStationaryAlert` after `15m` for standard staff, and escalates `ELDERLY_OR_HEALTH_CONCERN` staff after `3m` with `UrgentHealthWelfareAlert` (`URGENT_HEALTH_CHECK`). |
| **Personal Private Time & Privacy Shield** | Only generic `OnBreak` work state. | **`OnPersonalPrivateTime` + `PersonalTimeLedger`:** Fixed daily allowance; strictly suppresses work notifications and camera/VLM monitoring while recording ONLY boundary `DOME_EXIT` / `DOME_RE_ENTRY` timestamps. |
| **Future AI Camera Surveillance Pipeline** | Not modeled. | **`PrivacyGatedVisualMonitoringProxy` + `OpenSourceVlmHttpAclAdapter` (`vision`):** Real-time `YOLO26 / RF-DETR + BoT-SORT + OSNet Re-ID` (+ optional `SAM 2 / EdgeTAM` arbitrary-object masks) on NVIDIA GPU / edge devices feeding **cropped frames** to **`Qwen3-VL 4B`**, strictly gated OFF on Personal Time and protected by a Circuit Breaker. |

---

## 2. End-to-End Smart Dome Flowchart

```mermaid
flowchart TD
    A["Employee Equipped with Mobile BLE / RFID Card / Company Wearable"] --> B{"Inside VirtualDome\nBoundary?"}
    B -- No --> OUT["State: OutsideDome"]
    B -- Yes --> CI["First Entry Today?\nAuto Check-In via DomeCheckInBridgePort"]
    CI --> PS{"Personal Private Time\nActive? (Privacy Shield)"}

    PS -- YES --> SH["Privacy Shield ON:\n1. Suspend Qwen3-VL 4B & Edge Cameras (0 calls)\n2. Suppress Work Notifications (0 sent)"]
    SH --> BD{"Crossed Virtual\nDome Boundary?"}
    BD -- Exit / Re-Entry --> NOTE["Record ONLY PersonalBoundaryTimingNote\n(DOME_EXIT / DOME_RE_ENTRY)"]
    BD -- Stayed --> KEEP_PT["Keep OnPersonalPrivateTime\n(Zero activity tracking)"]

    PS -- NO (Duty Mode) --> WZ{"Inside Employee's\nAssigned Work Zone?"}
    WZ -- YES --> WORK["State: InAssignedWorkZone"]
    WORK --> H1{"Elderly / Health Concern\n& Stationary >= 3 min?"}
    H1 -- YES --> URG["Emit UrgentHealthWelfareAlert\n(URGENT_HEALTH_CHECK)"]
    H1 -- NO --> OK["Normal Active Duty"]

    WZ -- NO --> NON["State: InNonWorkZone\nEmit OutOfAssignedZoneAlert"]
    NON --> DWELL{"Stationary Outside\nZone >= Threshold?"}
    DWELL -- "Standard >= 15m" --> WARN["Emit ProlongedStationaryAlert (WARNING)"]
    DWELL -- "Health Concern >= 3m" --> URG
    DWELL -- "Moved > 2.5m" --> RST["Reset Stationary Anchor"]
```

---

## 3. Object-Oriented Class Design (`spatial` & `vision`)

```mermaid
classDiagram
    class VirtualDome {
        -String domeName
        -CircularBoundary domeBoundary
        -Map~ZoneId, CampusZone~ zonesById
        +isInsideDome(GeoPoint) boolean
        +locateZone(GeoPoint) Optional~CampusZone~
    }

    class IdentificationSignal {
        <<sealed interface>>
        +deviceId() DeviceId
        +channelName() String
    }
    IdentificationSignal <|.. CompanyWearableSignal
    IdentificationSignal <|.. RfidCardSignal
    IdentificationSignal <|.. MobilePhoneSignal

    class EmployeeSpatialState {
        <<sealed interface>>
        +label() String
    }
    EmployeeSpatialState <|.. OutsideDome
    EmployeeSpatialState <|.. InAssignedWorkZone
    EmployeeSpatialState <|.. InNonWorkZone
    EmployeeSpatialState <|.. OnPersonalPrivateTime

    class DwellEscalationPolicy {
        <<interface>>
        +evaluateStationaryDwell(EmployeeId, boolean, long, Instant) Optional~TelemetryAlert~
    }
    DwellEscalationPolicy <|.. RiskAwareDwellPolicy

    class BoundingBox {
        +int x
        +int y
        +int width
        +int height
    }
    class EdgeDetectionPipelineSpec {
        +DetectorEngine detector
        +TrackerEngine tracker
        +ReIdEngine reId
        +ArbitraryObjectTracker arbitraryTracker
        +ComputeTarget computeTarget
    }
    class VisualMonitoringPort {
        <<interface>>
        +inspectWorkZoneFrame(CameraFrameMetadata) Result
    }
    class PrivacyGatedVisualMonitoringProxy {
        -PrivacyShieldCheckPort privacyShieldPort
        -OpenSourceVlmModelPort vlmModelPort
        +inspectWorkZoneFrame(CameraFrameMetadata) Result
    }
    class OpenSourceVlmHttpAclAdapter {
        -String openSourceModelId
        -VlmInferenceTransport transport
        +analyzeFrame(CameraFrameMetadata) Result
    }

    VisualMonitoringPort <|.. PrivacyGatedVisualMonitoringProxy
    PrivacyGatedVisualMonitoringProxy --> OpenSourceVlmModelPort
    OpenSourceVlmModelPort <|.. OpenSourceVlmHttpAclAdapter
    PrivacyGatedVisualMonitoringProxy ..> EdgeDetectionPipelineSpec : crops via YOLO26 / RF-DETR + BoT-SORT + OSNet
    PrivacyGatedVisualMonitoringProxy ..> BoundingBox : crop ROI + optional SAM 2 / EdgeTAM
    VirtualDome "1" *-- "*" CampusZone
```

---

## 4. Future Implementation Blueprint: Edge AI Camera Surveillance + Cropped Qwen3-VL 4B

Instead of streaming full uncropped CCTV feeds to external cloud APIs or coupling vendor SDKs inside domain services, the **`vision` Bounded Context** structures an on-premise **NVIDIA GPU / Edge Device** surveillance pipeline behind clean OO ports:

1. **Detection, Multi-Object Tracking & Re-ID (`EdgeDetectionPipelineSpec`):**
   - **Detector (`DetectorEngine`):** `YOLO26` or `RF-DETR` locates people and workspace objects in real time on NVIDIA GPU / edge hardware.
   - **Tracker + Re-ID (`BoT-SORT` + `OSNet`):** Maintains stable `trackId`s across occlusions and re-identifies employees across camera zones.
   - **Arbitrary Object / Mask Tracking (`SAM 2` or `EdgeTAM`):** Optional segmentation stage when arbitrary tools, pallets, PPE, or equipment must be tracked (`ArbitraryObjectTracked`).
   - **Cropping (`BoundingBox` + `CameraFrameMetadata`):** Extracts compact `croppedFrameUri` patches rather than sending full raw frames downstream.
2. **Hard Privacy Gate (`PrivacyGatedVisualMonitoringProxy` — Proxy Pattern):**
   - Queries `PrivacyShieldCheckPort.isSurveillanceSuspended(employeeId)` **before** any VLM inference.
   - If the employee is in `OnPersonalPrivateTime`, returns `VisualPaceAssessment.PrivacyRedactedFrame("PERSONAL_TIME_PRIVACY_SHIELD_ACTIVE")` and **drops the crop without calling `Qwen3-VL 4B`**.
3. **Small VLM Semantic Reasoning on Cropped Frames (`OpenSourceVlmHttpAclAdapter` — ACL Pattern):**
   - Runs a compact, on-premise Vision-Language Model (**`Qwen/Qwen3-VL-4B-Instruct`**) exclusively on the cropped frame (`frame.croppedFrameUri()`) to describe what is happening and classify `WorkPaceLevel` (`HIGH_PACE`, `ACTIVE_STEADY`, `LOW_PACE`, `STATIONARY`).
   - Defensively validates structured JSON (`{"employeeId":"EMP-101","pace":"ACTIVE_STEADY","confidenceBps":9400,"activity":"..."}`) into sealed `VisualPaceAssessment` outcomes.
4. **Resilience Isolation:** Protected by a 3-failure `ModelCircuitOpen` Circuit Breaker so GPU/inference spikes never degrade attendance check-ins or elderly welfare alerts.
