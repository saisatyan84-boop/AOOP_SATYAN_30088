# CO1–CO6 Traceability & Evidence Pack — Employee Attendance Management

**Course:** `25CS2205E` — Advanced Object Oriented Programming (`2026–2027 Even Sem`)  
**Institution:** K L Deemed to be University, Dept. of CSE – 1 (`KLVZA`)  

---

## 1. Course Outcome (CO1–CO6) Implementation & Verification Matrix

| CO | Course Outcome Statement (from Handout) | BTL | Concrete Implementations in `PROJECT` | Executable JUnit Verification Suite |
| :--- | :--- | :---: | :--- | :--- |
| **CO1** | Model a domain as objects that enforce their own invariants, distinguishing entities from values and eliminating illegal states. | 3 | `DomainIds` (10 typed ID records), `Money` (exact minor units `long`), `WorkWindow` (`[start, end)`), `Employee` (zero setters, defensive copies), `AttendanceRecord` & `AttendanceState` sealed typestates | `Co1DomainInvariantsTest` (`7/7` passed) |
| **CO2** | Specify and verify behavioural contracts — preconditions, postconditions, invariants — and detect substitutability violations. | 4 | `ShiftEligibilityPolicy` (`@pre`/`@post`/`@invariant` Javadoc), `StandardShiftPolicy`, `FlexibleWindowPolicy`, `StrictPlantShiftPolicy`, narrow role interfaces (`PunchIngestionPort`, `AttendanceRepository`) | `Co2ContractAndLspTest` (`10/10` passed across 3 policies + `SaboteurPolicy` caught) |
| **CO3** | Measure and reduce the blast radius of change, and justify each abstraction by a named axis and a stated cost. | 5 | Hexagonal ports/adapters, `CompositionRoot`, `ShiftSchedule.Builder`, `LegacyBiometricCsvAdapter`, ordered Decorators (`Metrics -> Retry -> CircuitBreaker -> Idempotency`), `RegularizationApprovalChain`, `InMemoryDomainEventBus`, `PayrollExportFacade`, functional `OvertimePolicy` | `Co3PatternsAndBlastRadiusTest` (`5/5` passed) |
| **CO4** | Design systems that survive failure — classifying failures, applying idempotency, retries, breakers and compensation. | 6 | `AttendanceFailure` sealed 3-species taxonomy, `Result<T, E>`, `UnknownTimeoutOutcome`, `InMemoryIdempotencyStore`, `RetryPolicy` (backoff+jitter+budget), `CircuitBreaker`, `PayrollCycleClosingSaga` (reverse compensation), `OutboxRelayService` | `Co4ResilienceAndChaosTest` (`5/5` passed, incl. **30% fault-injection chaos test** over 100 punches with 0 duplicates) |
| **CO5** | Reason about correctness under concurrency and across processes, choosing a contention regime from evidence. | 4 | `@ThreadSafeState` field audit (`IMMUTABLE`, `THREAD_CONFINED`, `GUARDED_BY`), optimistic versioning (`OptimisticVersionConflict`), `DepartmentShiftRoster` aggregate eliminating **Write Skew**, `ShiftSwapCoordinator` deadlock-free lock ordering, `BiometricIngestionPipeline` bounded queue, `RosterSnapshotPublisher` (JMM), `CsvAuditExportAdapter` (`try-with-resources`, no `Serializable`) | `Co5ConcurrencyAndAuditTest` (`6/6` passed, incl. reflection audit across all classes) |
| **CO6** | Compose a system from bounded modules, derive its architecture from capacity estimates, and defend it under questioning. | 6 | 4 isolated Bounded Contexts (`workforce`, `attendance`, `compliance`, `payroll`) + `shared` + `bootstrap`, ACLs, `StructuredLogger`, `MetricsRegistry`, `HealthRegistry` (`UP`/`DEGRADED`), 6-artefact HLD Dossier, 12 ADRs, UML Pack, 50× capacity arithmetic | `Co6ArchitectureAndObservabilityTest` (`3/3` passed) |

---

## 2. Live Maven Test Execution Evidence (`mvn test`)

Executed with **Apache Maven `3.9.12`** and **Eclipse Temurin JDK `21.0.12.1`**:

| Test Class | Tests Run | Failures | Errors | Skipped | Elapsed |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `com.klu.attendance.co1.Co1DomainInvariantsTest` | 7 | 0 | 0 | 0 | 0.877 s |
| `com.klu.attendance.co2.Co2ContractAndLspTest` (incl. 3 nested policy contracts + Saboteur check) | 10 | 0 | 0 | 0 | 0.138 s |
| `com.klu.attendance.co3.Co3PatternsAndBlastRadiusTest` | 5 | 0 | 0 | 0 | 0.185 s |
| `com.klu.attendance.co4.Co4ResilienceAndChaosTest` | 5 | 0 | 0 | 0 | 0.213 s |
| `com.klu.attendance.co5.Co5ConcurrencyAndAuditTest` | 6 | 0 | 0 | 0 | 0.453 s |
| `com.klu.attendance.co6.Co6ArchitectureAndObservabilityTest` | 3 | 0 | 0 | 0 | 0.088 s |
| `com.klu.attendance.spatial.SmartDomeAndVisionFrameworkTest` | 5 | 0 | 0 | 0 | 0.047 s |
| **TOTAL** | **41** | **0** | **0** | **0** | **9.107 s (full build)** |

---

## 3. Live `AttendanceSystemDemo` Console Walkthrough Evidence

Running `.\run-demo.cmd` (`java -ea -cp target/classes com.klu.attendance.bootstrap.AttendanceSystemDemo`) produces:

```text
[CO1/CO4] First Check-In      : Ok[value=PunchOutcome[recordId=EMP-101@2026-12-03, resultingState=CHECKED_IN, lateArrival=true, version=1, idempotentReplay=false]]
[CO4]     Idempotent Replay   : Ok[value=PunchOutcome[recordId=EMP-101@2026-12-03, resultingState=CHECKED_IN, lateArrival=true, version=1, idempotentReplay=true]]
[CO1/CO3] Check-Out Outcome   : Ok[value=PunchOutcome[recordId=EMP-101@2026-12-03, resultingState=CHECKED_OUT, lateArrival=true, version=4, idempotentReplay=false]]
[CO5]     Leave #1 (Alice)    : LeaveApproved[employeeId=EMP-101, date=2026-12-03, remainingRosterStaff=1, rosterVersion=1]
[CO5]     Leave #2 (Bob)      : LeaveRejected[employeeId=EMP-102, date=2026-12-03, reason=Minimum staffing (1) or membership rule prevents granting leave]  <-- Write Skew blocked!
[CO3]     Regularization Chain: ApprovalResult[approved=true, auditTrail=[PASSED_PAYROLL_FREEZE_GUARD, APPROVED_BY_TEAM_LEAD, APPROVED_BY_HR_COMPLIANCE], rejectionReason=]
[CO1/CO6] Payroll Statement   : AttendancePayStatement[payCycleId=2026-12, employeeId=EMP-101, totalWorkedMinutes=550, grossPay=?5700.00]
[CO4/CO5] Outbox Relayed Count: 1 | Unique ERP Credits: 1
[CO6]     Health Status       : UP {attendance_circuit_breaker=ComponentHealth[component=attendance_circuit_breaker, status=UP, detail=closed], payroll_outbox=ComponentHealth[component=payroll_outbox, status=UP, detail=healthy]}
[CO6]     Metrics Snapshot    : {attendance.ingest.replay=1, attendance.ingest.ok=5, attendance.late_arrivals=1, outbox.dispatched=1, attendance.ingest.calls=5, attendance.ingest.count=5}
[DOME]    Authority Alerts    : 2 (latest=URGENT_HEALTH_CHECK)
[PRIVACY] Work Msg During Break: sent=false | VLM Personal=Ok[value=PrivacyRedactedFrame[employeeId=EMP-101, reason=PERSONAL_TIME_PRIVACY_SHIELD_ACTIVE, ...]]
[VISION]  Future VLM Active   : Ok[value=IdentifiedWorkPace[employeeId=EMP-101, paceLevel=ACTIVE_STEADY, confidenceBasisPoints=9400, vlmModelId=Qwen/Qwen3-VL-4B-Instruct, pipelineDescriptor=YOLO26+BOT_SORT+OSNET (NVIDIA_GPU) -> Qwen/Qwen3-VL-4B-Instruct, observedActivitySummary=Active workstation execution in cropped frame, ...]]
```
