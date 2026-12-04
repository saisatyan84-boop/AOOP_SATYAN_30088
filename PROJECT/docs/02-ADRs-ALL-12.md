# Architecture Decision Records (12 ADRs) — Employee Attendance Management

Aligned with **25CS2205E (CO3 & CO6)**: Each ADR states the **Context**, **Decision**, **Rejected Alternative**, and **Explicit Cost**.

---

### ADR-001: Strongly-Typed Record Identifiers (`EmployeeId`, `ShiftId`, `AttendanceRecordId`, `PayCycleId`)
- **Context:** Daily attendance ingestion, leave approvals, and payroll aggregation exchange multiple identifiers across method signatures. Using raw `String` or `long` allows silent parameter swaps (`findShift(employeeId)` compiling cleanly).
- **Decision:** Model every identifier as a validated Java `record` inside `DomainIds` enforcing non-blank and format invariants (`PayCycleId` matches `YYYY-MM`).
- **Rejected Alternative:** Plain `String` IDs validated inside service methods or database column lengths.
- **Stated Cost:** Slight wrapper verbosity when crossing external boundaries (e.g., CSV parsing in `LegacyBiometricCsvAdapter`), plus minimal per-object allocation on JVM.

### ADR-002: Integer Minor-Unit `Money` (`long minorUnits` + `Currency`) Instead of `double`/`BigDecimal` Everywhere
- **Context:** Overtime (1.5×) and late-deduction calculations accumulate fractional rupee errors over monthly payroll batches.
- **Decision:** Store exact minor units (`long paise`) paired with closed `Currency` enum, enforcing overflow-checked `Math.*Exact` arithmetic and remainder-preserving `allocate(int parts)`.
- **Rejected Alternative:** IEEE-754 `double` (binary expansion drift: `0.1 + 0.2 != 0.3`) or unbounded `BigDecimal` without explicit currency pairing.
- **Stated Cost:** Requires integer division/remainder reasoning (e.g., `hourlyMinor * minutes * 3 / 120` in `OvertimePolicy`) and explicit rounding awareness at sub-paise boundaries.

### ADR-003: Half-Open `WorkWindow` `[start, end)` Interval Semantics
- **Context:** Shift schedules, completed breaks, and regularization windows require overlap and adjacency checks. Closed intervals `[start, end]` falsely flag consecutive segments sharing a boundary timestamp (break 13:00–13:30 followed by work 13:30–17:30) as overlaps.
- **Decision:** Represent all time intervals as half-open `[start, end)` via `WorkWindow(Instant start, Instant end)` with constructor guard `start.isBefore(end)`.
- **Rejected Alternative:** Closed intervals `[start, end]` or separate loose `LocalDateTime start`/`end` fields on `AttendanceRecord`.
- **Stated Cost:** Developers must remember `contains(end)` returns `false` and reject zero-minute windows by design.

### ADR-004: Sealed `AttendanceState` Machine Over Boolean Status Flags
- **Context:** Attendance lifecycles previously tracked `isPresent`, `isOnBreak`, `isCheckedOut`, `isRegularized`, and `isAbsent` flags — yielding $2^5 = 32$ flag combinations when only 6 states are legal.
- **Decision:** Replace flags with a `sealed interface AttendanceState` permitting strictly `Scheduled`, `CheckedIn`, `OnBreak`, `CheckedOut`, `Regularized`, and `AbsentMarked`, where state-specific fields (e.g., `breakStartedAt`, `WorkWindow`) exist ONLY in legal states.
- **Rejected Alternative:** Single mutable `AttendanceRecord` with nullable fields and an `enum Status` + boolean flags.
- **Stated Cost:** Pattern-matching `switch` boilerplate when projecting views, and explicit state object reconstruction on each transition.

### ADR-005: Design-by-Contract Role Interfaces (`ShiftEligibilityPolicy`) With Shared Contract Suite
- **Context:** Multiple business units (Corporate Standard, Flexible Hybrid, Plant Floor) need distinct arrival grace rules without breaking callers.
- **Decision:** Define a narrow role interface `ShiftEligibilityPolicy` with formal `@pre`/`@post`/`@invariant` Javadoc contracts and verify every implementation (plus a `SaboteurPolicy`) against one abstract contract suite (`Co2ContractAndLspTest`).
- **Rejected Alternative:** Inheritance hierarchy (`BaseShiftPolicy` subclassed with `super.evaluate()` overrides) or `if/else` switch inside `AttendanceService`.
- **Stated Cost:** Adding a new policy requires wiring it into the shared contract suite, and every implementation must handle all valid non-null timestamps without strengthening preconditions.

### ADR-006: Hexagonal Ports-and-Adapters With Explicit `CompositionRoot` (Zero Service Locators / Singletons)
- **Context:** Coupling `AttendanceService` to biometric file parsing, global static singletons, or storage implementation inflates test setup and blast radius.
- **Decision:** Keep domain & application layers dependent solely on narrow ports (`AttendanceRepository`, `EmployeeShiftCatalogPort`, `PunchIngestionPort`, `OutboxRepository`), wiring concrete adapters exclusively in `CompositionRoot`.
- **Rejected Alternative:** Static `Singleton.getInstance()` registries or framework field-injection (`@Autowired` on private fields).
- **Stated Cost:** Constructor parameter lists grow modestly in `CompositionRoot`, requiring explicit assembly code when adding a new dependency.

### ADR-007: Ordered Decorator Stack Around `PunchIngestionPort`
- **Context:** Cross-cutting concerns (metrics timing, retries, circuit breaking, idempotency) obscure core attendance transition logic when intertwined in one service method.
- **Decision:** Compose `Metrics -> Retry -> CircuitBreaker -> Idempotency -> AttendanceService` as independent decorators over `PunchIngestionPort`.
- **Rejected Alternative:** Monolithic `AttendanceService.ingest()` mixing try/retry loops, hash maps, and metric counters inline.
- **Stated Cost:** Increases small-class count by 4 and makes wrapper ordering in `CompositionRoot` critical (e.g., `Idempotency` inside `Retry` prevents duplicate execution on post-commit timeout).

### ADR-008: Sealed 3-Species Failure Taxonomy & `Result<T, E>` Instead of Exceptions for Business Flow
- **Context:** Throwing `RuntimeException` for expected business rejections (e.g., already checked in, shift gate closed) forces callers to parse stack traces and makes retry logic fragile.
- **Decision:** Separate failures into `ExpectedDomainFailure`, `TransientInfrastructureFailure` (including `UnknownTimeoutOutcome`), and `ProgrammerErrorFailure`, returning `Result<T, E>` for domain and operational outcomes.
- **Rejected Alternative:** Checked exceptions everywhere or catch-all `try/catch (Exception e)` blocks that blindly retry `InvalidStateTransition`.
- **Stated Cost:** Callers must handle `Result` via `switch`/`fold`/`flatMap` instead of relying on implicit stack unwinding.

### ADR-009: Striped Idempotency + Bounded Retry Budget + `CircuitBreaker` for Biometric Ingestion
- **Context:** Peak morning punches over flaky campus Wi-Fi produce timeout (`UnknownTimeoutOutcome`) retries; naive infinite retries amplify partial DB/network slowdowns into total outages.
- **Decision:** Enforce striped per-`IdempotencyKey` deduplication (`InMemoryIdempotencyStore`), bounded exponential backoff with jitter + token-bucket retry budget (`RetryPolicy`), and a `CLOSED/OPEN/HALF_OPEN` `CircuitBreaker`.
- **Rejected Alternative:** Unbounded immediate retries or trusting client terminals not to re-send timed-out frames.
- **Stated Cost:** Requires maintaining an idempotency store sized for the deduplication window and managing retry-token replenishment under normal traffic.

### ADR-010: Elevate `DepartmentShiftRoster` to Aggregate Root to Eliminate Write Skew Without `SERIALIZABLE`
- **Context:** Minimum staffing rules ("keep $\ge K$ engineers on shift") span multiple employees. Concurrent leave requests checking individual employee rows under Read Committed / Snapshot Isolation cause **Write Skew**, dropping staffing below $K$.
- **Decision:** Model `DepartmentShiftRoster(DepartmentId, LocalDate, ShiftId)` as the versioned Aggregate Root serialized via `saveWithExpectedVersion` and optimistic retry in `LeaveApprovalService`.
- **Rejected Alternative:** Running the entire database under `SERIALIZABLE` isolation (high lock contention / serialization abort storms) or ignoring cross-employee invariants at leave approval time.
- **Stated Cost:** Concentrates leave-approval write contention on one roster row per `(department, date, shift)`, mitigated by bounded optimistic retries (sufficient for typical department sizes of 10–100 staff).

### ADR-011: Transactional Outbox + Idempotent Consumer + Reverse-Order Saga Compensation for Payroll Closing
- **Context:** Updating local pay statements and calling an external ERP payroll API across a network boundary creates a Dual-Write failure window; mid-batch failures risk lost disbursements or double salary credits.
- **Decision:** Persist `OutboxMessage` atomically alongside settled statements, relay asynchronously via `OutboxRelayService` to `IdempotentPayrollGatewayAdapter` (deduplicating on `OutboxMessageId`), and guard multi-step cycle closing with `PayrollCycleClosingSaga` reverse compensations.
- **Rejected Alternative:** Distributed 2-Phase Commit (2PC/XA) across external SaaS ERP or synchronous direct REST calls inside the closing transaction.
- **Stated Cost:** Payroll ERP sees eventual consistency (seconds of outbox relay lag) rather than synchronous commit, and requires an outbox table + deduplication receipt ledger.

### ADR-012: Six-Context Modular Monolith With Architecture Tests, Edge-Cropped AI Vision Isolation & Versioned Audit Export (No Java `Serializable`)
- **Context:** Premature microservices multiply network latency and ops overhead, while unguarded monolith packages decay into Big Ball of Mud coupling. Likewise, integrating Smart Dome spatial sensing and AI camera surveillance risks leaking VLM JSON/GPU pipelines directly into HR attendance entities, while `java.io.Serializable` introduces deserialization vulnerabilities and brittle class-evolution coupling.
- **Decision:** Partition codebase into six strict contexts (`workforce`, `attendance`, `compliance`, `payroll`, `spatial`, `vision`) wired solely in `bootstrap`, enforce zero cross-context imports via `Co6ArchitectureAndObservabilityTest`, isolate edge/GPU camera detection (`YOLO26`/`RF-DETR` + `BoT-SORT` + `OSNet` + optional `SAM 2`/`EdgeTAM`) and cropped-frame `Qwen3-VL 4B` inference behind `PrivacyGatedVisualMonitoringProxy` + `OpenSourceVlmHttpAclAdapter`, and use explicit `SCHEMA=ATTENDANCE_AUDIT_V1` CSV export via `try-with-resources` (`CsvAuditExportAdapter`).
- **Rejected Alternative:** Deploying 6 separate microservices on Day 1 OR using `ObjectOutputStream` for audit snapshots OR streaming full raw camera frames directly to cloud VLMs.
- **Stated Cost:** Cross-context queries require port adapters or snapshot DTOs in `bootstrap`, trading minor mapping boilerplate and edge-crop ROI preparation for clean extraction readiness at 50× load and hard privacy isolation.
