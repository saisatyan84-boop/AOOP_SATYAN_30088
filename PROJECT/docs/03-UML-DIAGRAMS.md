# UML Diagram Pack — Employee Attendance Management (`25CS2205E`)

Aligned with **Course Handout Annex D (UML as a Graded Deliverable: Class, Sequence, State, and Context Diagrams)**.

---

## 1. Bounded Context Map & Hexagonal Architecture (CO6)

```mermaid
flowchart LR
    BIO["Biometric Hardware / Kiosks"] -->|"Vendor Frame: TERM|EMP|TS|OP|EVT"| ACL1["LegacyBiometricCsvAdapter (ACL)"]
    ACL1 -->|"PunchCommand"| BOOT["bootstrap.CompositionRoot"]
    BOOT -->|"PunchIngestionPort"| ATT["attendance Context\n(AttendanceRecord, Policies, Resilience)"]
    ATT -->|"EmployeeShiftCatalogPort"| BOOT
    BOOT -->|"ShiftSnapshot"| WF["workforce Context\n(Employee, ShiftSchedule)"]
    BOOT --> COMP["compliance Context\n(DepartmentShiftRoster, ApprovalChain)"]
    BOOT --> PAY["payroll Context\n(PayrollSaga, Outbox, OvertimePolicy)"]
    BOOT --> SPATIAL["spatial Context\n(VirtualDome, Multi-Signal ID, Dwell/Health, Privacy Shield)"]
    CAM["Work-Zone Cameras on NVIDIA GPU / Edge\n(YOLO26 / RF-DETR + BoT-SORT + OSNet + SAM 2 / EdgeTAM)"] -->|"Cropped Frame ROI"| VISION["vision Context\n(PrivacyGatedVisualMonitoringProxy -> OpenSourceVlmHttpAclAdapter)"]
    VISION -->|"PrivacyCheck via Port"| BOOT
    VISION -->|"Cropped Frame Only"| VLM["Small VLM: Qwen3-VL 4B"]
    PAY -->|"OutboxMessage"| ACL2["IdempotentPayrollGatewayAdapter (ACL)"]
    ACL2 -->|"ERP_V2|EMP|CYCLE|CUR|PAISE"| ERP["External ERP Payroll"]
    ATT & WF & COMP & PAY & SPATIAL & VISION --> SHARED["shared Kernel\n(DomainIds, GeoPoint, Money, WorkWindow, Result, Observability)"]
```

---

## 2. Domain Class Diagram (CO1, CO2, CO3, CO5)

```mermaid
classDiagram
    class Employee {
        -EmployeeId employeeId
        -String fullName
        -DepartmentId departmentId
        -ShiftId primaryShiftId
        -int remainingLeaveDays
        -Status status
        -Set~String~ registeredBadgeTokens
        +reassignShift(ShiftId)
        +deductLeaveDays(int)
        +creditLeaveDays(int)
    }

    class ShiftSchedule {
        -ShiftId shiftId
        -LocalTime startTime
        -LocalTime endTime
        -int graceMinutes
        -int maxBreakMinutes
        -Money hourlyBaseRate
        +builder(ShiftId, String) Builder
    }

    class AttendanceRecord {
        -AttendanceRecordId recordId
        -EmployeeId employeeId
        -ShiftId shiftId
        -LocalDate attendanceDate
        -AttendanceState state
        -long version
        +clockIn(Instant, boolean) Result
        +startBreak(Instant) Result
        +endBreak(Instant) Result
        +clockOut(Instant) Result
        +regularize(WorkWindow, String, String, long) Result
    }

    class AttendanceState {
        <<sealed interface>>
        +label() String
    }
    AttendanceState <|.. Scheduled
    AttendanceState <|.. CheckedIn
    AttendanceState <|.. OnBreak
    AttendanceState <|.. CheckedOut
    AttendanceState <|.. Regularized
    AttendanceState <|.. AbsentMarked

    class ShiftEligibilityPolicy {
        <<interface>>
        +evaluate(EmployeeId, ShiftSnapshot, Instant, ZoneOffset) EligibilityDecision
    }
    ShiftEligibilityPolicy <|.. StandardShiftPolicy
    ShiftEligibilityPolicy <|.. FlexibleWindowPolicy
    ShiftEligibilityPolicy <|.. StrictPlantShiftPolicy

    class DepartmentShiftRoster {
        -String rosterKey
        -int minimumRequiredStaff
        -Set~EmployeeId~ activeAssignedEmployees
        -long version
        +tryGrantLeaveFor(EmployeeId) boolean
    }

    class Money {
        -long minorUnits
        -Currency currency
        +plus(Money) Money
        +minus(Money) Money
        +allocate(int) List~Money~
    }

    class WorkWindow {
        <<record>>
        +Instant start
        +Instant end
        +overlapsWith(WorkWindow) boolean
        +durationMinutes() long
    }

    AttendanceRecord *-- AttendanceState
    AttendanceRecord --> WorkWindow
    ShiftSchedule --> Money
    Employee "1" --> "1" ShiftSchedule : primaryShiftId
```

---

## 3. Attendance Lifecycle State Machine (CO1 & CO3)

```mermaid
stateDiagram-v2
    [*] --> Scheduled : schedule(recordId, empId, shiftId, date)
    Scheduled --> CheckedIn : clockIn(t, late) [eligible]
    Scheduled --> AbsentMarked : markAbsent(reason)
    CheckedIn --> OnBreak : startBreak(t) [t > clockIn]
    OnBreak --> CheckedIn : endBreak(t) [t > breakStart]
    CheckedIn --> CheckedOut : clockOut(t) [t > clockIn, breaks <= gross]
    Scheduled --> Regularized : regularize(window, approver, reason)
    CheckedOut --> Regularized : regularize(window, approver, reason)
    AbsentMarked --> Regularized : regularize(window, approver, reason)
    CheckedOut --> [*]
    Regularized --> [*]
    AbsentMarked --> [*]
```

---

## 4. Sequence Diagram A: Resilient Idempotent Punch Ingestion & Timeout Recovery (CO4)

```mermaid
sequenceDiagram
    actor Kiosk as Biometric Terminal
    participant ACL as LegacyBiometricCsvAdapter
    participant Metrics as MetricsDecorator
    participant Retry as RetryableDecorator
    participant CB as CircuitBreakerDecorator
    participant Idem as IdempotentDecorator
    participant Core as AttendanceService
    participant Repo as AttendanceRepository

    Kiosk->>ACL: Raw frame (TERM|EMP|TS|CLK_IN|EVT-1)
    ACL-->>Kiosk: PunchCommand(IdempotencyKey="TERM:EVT-1")
    Kiosk->>Metrics: ingest(cmd)
    Metrics->>Retry: ingest(cmd)
    Retry->>CB: ingest(cmd)
    CB->>Idem: ingest(cmd)
    Idem->>Core: execute once under striped lock
    Core->>Repo: saveWithExpectedVersion(rec, -1)
    Repo-->>Core: Ok(v1)
    Core-->>Idem: Ok(CHECKED_IN, v1)
    Idem-->>CB: Ok (cached by IdempotencyKey)
    Note over CB,Retry: Simulated post-commit transport timeout -> UnknownTimeoutOutcome
    Retry->>CB: Retry attempt 2 (consumes RetryBudget token)
    CB->>Idem: ingest(cmd)
    Idem-->>CB: Ok(CHECKED_IN, v1, idempotentReplay=true) [Zero DB re-write!]
    CB-->>Retry: Ok
    Retry-->>Metrics: Ok
    Metrics-->>Kiosk: Ok(idempotentReplay=true)
```

---

## 5. Sequence Diagram B: Concurrent Leave Requests & Write-Skew Prevention (CO5)

```mermaid
sequenceDiagram
    participant T1 as Thread 1 (Alice)
    participant T2 as Thread 2 (Bob)
    participant Svc as LeaveApprovalService
    participant Repo as DepartmentRosterRepository

    Note over Repo: Roster (DEPT-SRE, min=1, staff={Alice, Bob}, version=0)
    par Concurrent Requests
        T1->>Svc: requestLeave(Alice)
        T2->>Svc: requestLeave(Bob)
    end
    Svc->>Repo: find() -> Roster(v0, count=2) [T1]
    Svc->>Repo: find() -> Roster(v0, count=2) [T2]
    T1->>Svc: tryGrantLeave(Alice) -> ok (count=1 >= min 1)
    T2->>Svc: tryGrantLeave(Bob) -> ok (count=1 >= min 1)
    T1->>Repo: saveWithExpectedVersion(v0)
    Repo-->>T1: Ok(Roster v1, count=1)
    T2->>Repo: saveWithExpectedVersion(v0)
    Repo-->>T2: Err(VersionConflict: expected v0, actual v1)
    Note over T2,Svc: T2 retries optimistically against v1
    T2->>Repo: find() -> Roster(v1, count=1)
    T2->>Svc: tryGrantLeave(Bob): 1 - 1 < min(1) -> FALSE
    Svc-->>T2: LeaveRejected("Minimum staffing rule")
```
