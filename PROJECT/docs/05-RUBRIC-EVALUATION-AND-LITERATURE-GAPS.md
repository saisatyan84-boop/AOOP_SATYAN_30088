# Project Evaluation Rubric Guide & Research Literature Comparison

**Course:** `25CS2205E` — Advanced Object Oriented Programming (`2026–2027 Even Sem`)  
**Institution:** K L Deemed to be University, Department of Computer Science and Engineering – 1 (`KLVZA`)  
**Project Title:** **Employee Attendance Management (Resilient Java 21 Modular Monolith)**  

This document directly addresses the four **10-mark review evaluation criteria** (`40 Marks Total`):
1. **Novelty of developed methodology (10)**
2. **Adaptability of Methodology (10)**
3. **Methodology Evaluation (10)**
4. **Dissemination and Accessibility (10)**

---

## Part A: Drawbacks of Existing Research Papers & How Our Project Overcomes Them

### 1. Drawbacks of Existing IEEE Smart Attendance Papers (Comparison Baseline)
Representative IEEE conference works—including **Srinidhi & Roy (2015, IEEE ICCCI)**, **Chen & Li (2021, IEEE ICICSE, DOI: `10.1109/ICICSE52190.2021.9404086`)**, **Sanath et al. (2021, IEEE ICCMC, DOI: `10.1109/ICCMC51019.2021.9418481`)**, and **Joshi et al. (2023, IEEE ICNTE, DOI: `10.1109/ICNTE56631.2023.10146718`)**—solve **physical capture and proxy-attendance prevention** using RFID cards, fingerprint modules, or OpenCV face recognition (LBPH / Haar Cascades). However, from an **Advanced Object-Oriented Software Architecture** perspective, they exhibit critical software engineering drawbacks:

| Drawback in IEEE Attendance Literature | Operational Consequence | How Our Project Eliminates It |
| :--- | :--- | :--- |
| **1. Hardware/ML-Centric Coupling (No Domain Isolation)** | Business logic is tied tightly to sensor drivers, Firebase/SQL CRUD scripts, or camera loops; changing capture hardware forces backend rewrites. | **Hexagonal Ports & ACLs (`CO3`, `CO6`):** `LegacyBiometricCsvAdapter` isolates raw terminal/RFID/vision frames into typed `PunchCommand` records before entering `AttendanceService`. |
| **2. Primitive Obsession & Boolean Flag Decay** | Raw `String` IDs get swapped silently; `double` hours/pay introduce rounding errors; boolean flags (`isPresent`, `isOnBreak`, `isLate`) permit illegal state combinations. | **Self-Enforcing Domain (`CO1`):** 10 typed ID records (`DomainIds`), exact `long` minor-unit `Money`, half-open `WorkWindow [start, end)`, and sealed `AttendanceState` typestates. |
| **3. No Network Timeout or Retry Idempotency** | IEEE IoT/cloud attendance prototypes assume reliable requests; Wi-Fi drops during morning gate rush trigger retries that double-log punches or stall queues. | **First-Class Resilience (`CO4`):** Models `UnknownTimeoutOutcome` as an explicit failure species and wraps core ingestion with striped `InMemoryIdempotencyStore`, jittered `RetryPolicy` budget, and `CircuitBreaker`. |
| **4. Blind to Concurrency & Write-Skew Anomalies** | Direct database `INSERT`/`UPDATE` statements ignore concurrent leave approvals and shift swaps, allowing simultaneous requests to violate minimum shift staffing or deadlock. | **Concurrency Design (`CO5`):** `DepartmentShiftRoster` Aggregate Root + optimistic CAS blocks Write Skew without `SERIALIZABLE`; `ShiftSwapCoordinator` enforces canonical lock ordering; `BiometricIngestionPipeline` applies bounded back-pressure. |
| **5. Missing Payroll Durability & Architecture Governance** | Payroll synchronization and architectural decay over time are out of scope; zero automated tests verify coupling boundaries or thread safety. | **End-to-End Governance (`CO4`–`CO6`):** `PayrollCycleClosingSaga` + `OutboxRelayService` + `IdempotentPayrollGatewayAdapter`, backed by reflection field audits and package-boundary architecture tests. |

### 2. Trade-Offs & Limitations of Foundational Systems/OO Papers (Theoretical Reference)
Our design builds upon six foundational computer science papers while explicitly engineering safeguards for each paper's known limitations:

| Foundational Paper | Inherent Limitation / Trade-Off in Paper | Mitigation Built into Our System |
| :--- | :--- | :--- |
| **Meyer (1992)** — *Applying 'Design by Contract'*, *IEEE Computer* | Assumes native language support (Eiffel `require`/`ensure`/`invariant`); Java has no native DbC keywords, and DbC alone does not cover concurrency or distributed timeouts. | Combined Javadoc `@pre`/`@post`/`@invariant` contracts + `ShiftEligibilityPolicy.validateInputs` with JUnit shared contract suites (`CO2`) and resilience/concurrency layers (`CO4`–`CO5`). |
| **Liskov & Wing (1994)** — *A Behavioral Notion of Subtyping*, *ACM TOPLAS* | Formalizes single-object behavioral subtyping (`pre`/`post`/history rules), but does not enforce architectural module walls or detect violations automatically in CI unless tested. | Automated `Co2ContractAndLspTest` executes one shared suite across all 3 policy subtypes AND includes an explicit `SaboteurPolicy` test proving violation detection. |
| **Berenson et al. (1995)** — *A Critique of ANSI SQL Isolation Levels*, *ACM SIGMOD* | Exposes Snapshot Isolation **Write Skew (A5B)** and notes full `SERIALIZABLE` isolation introduces heavy lock contention / abort storms. | Avoided global `SERIALIZABLE` locks by elevating `DepartmentShiftRoster` to a versioned Aggregate Root serialized via optimistic CAS (`LeaveApprovalService`). |
| **Garcia-Molina & Salem (1987)** — *Sagas*, *ACM SIGMOD Record* | Sagas sacrifice global isolation (intermediate commits are visible) and require hand-written reverse compensating actions for every step. | `PayrollCycleClosingSaga` isolates pay-cycle freeze and budget reservation per cycle and explicitly tests reverse compensation (`COMPENSATE2` $\to$ `COMPENSATE1`) on remote failure. |
| **Helland (2007)** — *Life beyond Distributed Transactions*, *CIDR* | Dropping 2PC pushes duplicate-delivery and eventual-consistency complexity onto application engineers. | Encapsulated that complexity cleanly behind `OutboxRepository` + `OutboxRelayService` + `IdempotentPayrollGatewayAdapter` deduplicating by `OutboxMessageId`. |
| **Ghemawat et al. (2023)** — *Towards Modern Development of Cloud Applications*, *HotOS '23* | Logical modular monoliths still share single-process fate (one unhandled overload or memory exhaustion affects all modules) until split physically. | Protected shared process health via `BiometricIngestionPipeline` bounded queue back-pressure, `CircuitBreaker` isolation, `Co6ArchitectureAndObservabilityTest`, and numeric `50×` extraction triggers. |

---

## Part B: Detailed Alignment With the 4 Evaluation Rubric Criteria

### 1. Novelty of Developed Methodology (10 Marks)
- **End-to-End Integration of CO1–CO6 in One Unified Domain:** Rather than treating Employee Attendance Management as a CRUD database app, our methodology applies the *Inside-Out* engineering discipline across all six Course Outcomes in a single cohesive Java 21 Modular Monolith.
- **Make Illegal States Unrepresentable at Compile & Runtime:** Combines sealed typestate modeling (`AttendanceState`), compile-time typed record IDs (`DomainIds`), zero-float integer minor-unit `Money`, and half-open `WorkWindow` intervals so malformed timestamps, mixed IDs, or impossible flag combinations cannot exist.
- **Self-Verifying Architecture ("CI as a Design Instrument"):** Embeds executable design governance directly in the test suite—scanning bytecode/classes via reflection for unclassified mutable fields (`@ThreadSafeState`), enforcing zero cross-context imports across bounded contexts, banning `java.io.Serializable` and `parallelStream()`, and validating LSP conformance with a dedicated `SaboteurPolicy`.
- **Resilience + Write-Skew Safety + Privacy-Gated Edge AI Vision Together:** Bridges multi-signal Virtual Dome capture (`MobilePhoneSignal`, `RfidCardSignal`, `CompanyWearableSignal`), elderly/health stationary welfare escalation, Personal Private Time `PrivacyShield`, GPU/edge AI camera detection (`YOLO26` or `RF-DETR` + `BoT-SORT` + `OSNet Re-ID` + optional `SAM 2`/`EdgeTAM` -> **cropped frames** analyzed by **`Qwen3-VL 4B`**), idempotent timeout recovery (`UnknownTimeoutOutcome`), 30% chaos survivability, aggregate-level Write Skew elimination, and Saga + Outbox payroll settlement in one runnable system.

---

### 2. Adaptability of Methodology (10 Marks)
Guided by the course principle *"Design is what you can change on a Tuesday"*, every changing business axis sits behind a narrow Role Interface or Anti-Corruption Layer:

| Axis of Change ("Tuesday Change") | Extension Mechanism in Codebase | Blast Radius |
| :--- | :--- | :--- |
| **New Shift / Grace Rule** (e.g., Night Shift or Remote Hybrid) | Implement `ShiftEligibilityPolicy`, register in `CompositionRoot`, and attach a `@Nested` subclass in `Co2ContractAndLspTest`. | **2 files** (`attendance.policy` only) |
| **New Biometric / RFID / Face Scanner Protocol** | Add or swap an adapter alongside `LegacyBiometricCsvAdapter` translating vendor frames into `PunchCommand`. | **1 file** (`attendance.infrastructure` only) |
| **New Overtime / Allowance Formula** | Supply a new `@FunctionalInterface OvertimePolicy` lambda (`OvertimePolicy.computePay`) without altering payroll outbox logic. | **1 file** (`payroll.domain` only) |
| **Additional Regularization Approval Gate** | Insert a new `RegularizationApprovalChain.Step` into the Chain of Responsibility. | **1–2 files** (`compliance.chain` only) |
| **Database / Message Broker Replacement** | Swap `InMemoryAttendanceRepository`, `InMemoryOutboxRepository`, or `InMemoryDomainEventBus` for PostgreSQL/Kafka adapters (`Delete-the-Infrastructure` ready). | **Infrastructure adapters only**; 0 domain lines changed |
| **New AI Detector / Tracker / Small VLM** (e.g., `YOLO26` <-> `RF-DETR`, `SAM 2`/`EdgeTAM`, or small VLM upgrade) | Configure `EdgeDetectionPipelineSpec` / swap `OpenSourceVlmHttpAclAdapter` endpoint without touching spatial privacy or payroll rules. | **1 context** (`vision` + `CompositionRoot` only) |
| **Scaling From Monolith to Microservices (`50×` Load)** | Extract `attendance`, `payroll`, or `vision` along existing bounded-context walls when numeric triggers fire (`>5,000` sustained RPS or `>3×` deploy cadence divergence). | **Zero domain rewrite** due to `ShiftSnapshot`, `PrivacyShieldCheckPort`, and `OutboxRepository` ports |

---

### 3. Methodology Evaluation (10 Marks)
Every architectural claim in the methodology is backed by **automated, deterministic verification** using Apache Maven `3.9.12` and Eclipse Temurin JDK `21.0.12.1` (`41/41` tests passing, `0` failures, `0` errors, `0` skipped):

| Evaluation Dimension | Test Suite & Method | Observed Verified Result |
| :--- | :--- | :--- |
| **Domain Invariants & Money Precision (`CO1`)** | `Co1DomainInvariantsTest` (`7` tests) | `10` paise summed `100×` equals `₹10.00`; `allocate(3)` sums strictly to `₹100.00`; reflection confirms **0 public `set*` methods** on entities. |
| **Contract & LSP Substitutability (`CO2`)** | `Co2ContractAndLspTest` (`10` tests) | All 3 policies pass identical `@pre`/`@post`/`@invariant` contract tests; `SaboteurPolicy` (Sunday precondition throw + null return) is reliably caught. |
| **Pattern & Blast Radius Discipline (`CO3`)** | `Co3PatternsAndBlastRadiusTest` (`5` tests) | Proves decorator layer order is measurable (`1` vs `2` metric calls); blocks `clockOut` while `OnBreak`; isolates failing event observers from siblings. |
| **30% Fault-Injection Chaos Survival (`CO4`)** | `Co4ResilienceAndChaosTest` (`5` tests) | Injects **30% failures across 3 modes** (`10%` transient 503, `10%` post-commit timeout, `10%` relay drop) over `100` requests $\to$ **`100` commits, `0` duplicate punches, `0` double payouts**; verifies Saga undo. |
| **Concurrency, Write Skew & Reflection Audit (`CO5`)** | `Co5ConcurrencyAndAuditTest` (`6` tests) | Reflection scan finds **0 unclassified mutable fields**; 8 concurrent leave threads (`minStaff = 2`) produce **6 approved, 2 rejected (`activeCount = 2`)**; 400 cross-swaps finish with **0 deadlocks**; bounded queue sheds overload cleanly. |
| **Architecture Boundaries & Degraded Health (`CO6`)** | `Co6ArchitectureAndObservabilityTest` (`3` tests) | Source scan confirms **0 cross-context imports**, **0 `Serializable`**, **0 `parallelStream()`**, **0 float/double in Money**; tripped breaker flips health `UP -> DEGRADED`. |
| **Smart Dome & Edge Camera AI Pipeline (`Spatial` + `Vision`)** | `SmartDomeAndVisionFrameworkTest` (`5` tests) | Verifies BLE/Wi-Fi + RFID + QR fusion, dwell/health alerts, PrivacyShield opt-out blocking, GPU/edge `YOLO26`/`RF-DETR` + `BoT-SORT` + `OSNet` + optional `SAM 2`/`EdgeTAM` crop extraction, and cropped-frame `Qwen3-VL 4B` ACL enforcement. |
| **End-to-End Walkthrough Execution** | `AttendanceSystemDemo.main` | Demonstrates live idempotent replay (`idempotentReplay=true`), blocked Write Skew, approval audit trail, exact `₹5700.00` pay (`550` net mins), and `1` unique ERP credit. |

---

### 4. Dissemination and Accessibility (10 Marks)
The project is packaged for immediate review, grading, reproduction, and onboarding by faculty, peers, and downstream teams:

- **Executive & Academic Documentation (`PROJECT/docs/` & `PROJECT/deliverables/`):**
  - Printable **Project Abstract** (`Project_Abstract_Employee_Attendance_Management.docx` & `00-PROJECT-ABSTRACT.md`).
  - **18-Slide Technical Review Presentation** (`Employee_Attendance_Management_Review.pptx`), **9-Slide Idea Pitch Deck** (`Employee_Attendance_Idea_Pitch.pptx`), and **3-Slide Literature Novelty Deck** (`Research_Papers_Comparison_And_Novelty.pptx`) with high-resolution diagrams visually inspected for clarity.
  - **6-Artefact HLD Dossier** (`01-HLD-DOSSIER.md`), **12 ADRs** (`02-ADRs-ALL-12.md`), **Mermaid UML Pack** (`03-UML-DIAGRAMS.md`), **CO1–CO6 Evidence Pack** (`04-CO1-TO-CO6-EVIDENCE-PACK.md`), **Rubric & Literature Gaps** (`05-RUBRIC-EVALUATION-AND-LITERATURE-GAPS.md`), and **Smart Dome & Edge Vision Spec** (`06-SMART-DOME-AND-VISION-FRAMEWORK.md`).
- **Zero-Friction Developer Execution & Tooling:**
  - Standard **Maven (`pom.xml`)** build + turnkey `.\run-tests.cmd` and `.\run-demo.cmd` requiring no external database, broker, or Docker setup — anyone with JDK 21 can run all 41 tests in seconds.
  - Pre-configured **VS Code workspace** (`.vscode/settings.json`, `tasks.json`, `launch.json` with `-ea` assertions enabled) matching the course lab workflow, plus clear entry-point instructions in `README.md`.
- **Operational & Audit Accessibility:**
  - Machine-parsable structured JSON logs (`StructuredLogger`), real-time health & metrics inspection (`HealthRegistry`, `MetricsRegistry`), and human-readable UTF-8 audit exports (`CsvAuditExportAdapter` with explicit `SCHEMA=ATTENDANCE_AUDIT_V1` header and CSV-injection sanitization).
