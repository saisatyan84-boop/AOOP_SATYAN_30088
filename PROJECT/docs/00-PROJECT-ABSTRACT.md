# Project Abstract — Employee Attendance Management System

**Course:** `25CS2205E` — Advanced Object Oriented Programming (`L-T-P-S: 2-0-2-4`, `4 Credits`)  
**Academic Session:** 2026–2027, Even Semester  
**Institution:** K L Deemed to be University, Department of Computer Science and Engineering – 1 (`KLVZA`)  
**Course Coordinator:** D. Suresh Kumar  
**Project Title:** **Employee Attendance Management (Resilient Modular Monolith)**  

---

## 1. Abstract

Enterprise workforce operations rely on accurate, tamper-resistant, and fault-tolerant attendance tracking to govern shift compliance, leave capacity, and payroll settlement. Traditional attendance systems frequently collapse under real-world operational stress due to **anemic domain models**, **primitive obsession** (mixing `EmployeeId` and `ShiftId` strings, computing overtime pay using IEEE-754 `double`, and tracking shift status through overlapping boolean flags such as `isPresent`, `isOnBreak`, and `isRegularized`), **check-then-act race conditions** at peak morning check-in bursts, **write skew anomalies** during concurrent leave requests, and **dual-write corruption** when transmitting finalized hours to external payroll ERPs.

This project designs, implements, and verifies an **Employee Attendance Management Platform** in **Java 21** structured as a **Bounded-Context Modular Monolith** following the *Inside-Out* architectural pedagogy of **25CS2205E** across all six Course Outcomes (**CO1–CO6**):

1. **CO1 — Self-Enforcing Domain Modelling:** Models entities (`Employee`, `AttendanceRecord`, `DepartmentShiftRoster`) with enduring identity and zero public setters alongside immutable value objects (`Money` in exact integer `long` minor units, half-open `WorkWindow` intervals `[start, end)`, strongly-typed record IDs `EmployeeId`, `ShiftId`, `AttendanceRecordId`, `PayCycleId`, `IdempotencyKey`, and defensive copying). Illegal states (e.g., `clockOut` before `clockIn`, overlapping breaks, or negative monetary payouts) are rendered unrepresentable.
2. **CO2 — Design by Contract & Liskov Substitution:** Specifies explicit preconditions, postconditions, and invariants on the `ShiftEligibilityPolicy` role interface prior to implementation, verified across three polymorphic implementations (`StandardShiftPolicy`, `FlexibleWindowPolicy`, `StrictPlantShiftPolicy`) via one shared JUnit contract test suite that actively catches a `SaboteurPolicy` violating LSP.
3. **CO3 — Cost of Change, SOLID & Design Patterns:** Minimizes change blast radius via Hexagonal Architecture (ports inward, adapters outward), an explicit `CompositionRoot`, Builder (`ShiftSchedule.Builder`), Adapter (`LegacyBiometricCsvAdapter`), observable-order Decorators (`MetricsIngestionDecorator`, `RetryableIngestionDecorator`, `CircuitBreakingIngestionDecorator`, `IdempotentIngestionDecorator`), sealed State Machine (`AttendanceState`), Chain of Responsibility (`RegularizationApprovalChain`), Safe Observer (`InMemoryDomainEventBus`), Facade (`PayrollExportFacade`), and functional `@FunctionalInterface` `OvertimePolicy` strategies.
4. **CO4 — Failure as a First-Class Concern:** Replaces ad-hoc exception swallowing with a sealed 3-species failure taxonomy (`ExpectedDomainFailure`, `TransientInfrastructureFailure`, `ProgrammerErrorFailure`) and `Result<T, E>` control flow. Treats timeouts as `UnknownTimeoutOutcome` resolved via striped `IdempotencyStore` deduplication, bounded exponential backoff with jitter and a token-bucket `RetryPolicy` budget, `CLOSED/OPEN/HALF_OPEN` `CircuitBreaker`, `PayrollCycleClosingSaga` reverse compensations, and a `Transactional Outbox` paired with an `IdempotentPayrollGatewayAdapter` verified under a **30% fault-injection chaos test** across 3 failure modes with zero duplicate punches or double payouts.
5. **CO5 — Concurrency, JMM & Transaction Boundaries:** Audits every non-final or concurrent field with `@ThreadSafeState` (enforced via automated reflection build checks), eliminates check-then-act races via striped locking and optimistic aggregate versioning (`OptimisticVersionConflict`), resolves **Write Skew** on department minimum staffing invariants without `SERIALIZABLE` isolation by elevating `DepartmentShiftRoster` to an Aggregate Root, prevents AB-BA shift-swap deadlocks via canonical `EmployeeId.compareTo` lock ordering, applies bounded queue back-pressure (`BiometricIngestionPipeline`), publishes immutable snapshots via `volatile` happens-before (`RosterSnapshotPublisher`), and exports versioned audit CSVs with `try-with-resources` while prohibiting Java `Serializable`.
6. **CO6 — Architecture at Scale & HLD Dossier:** Decomposes the platform into six isolated bounded contexts (`workforce`, `attendance`, `compliance`, `payroll`, `spatial`, `vision`) wired solely through `bootstrap` ports and Anti-Corruption Layers (ACLs) — including a Smart Virtual Dome (`MobilePhoneSignal`, `RfidCardSignal`, `CompanyWearableSignal`), elderly/health-concern stationary escalation, Personal Private Time Privacy Shield, and a privacy-gated Edge/GPU AI camera framework (`YOLO26` or `RF-DETR` + `BoT-SORT` + `OSNet Re-ID` + optional `SAM 2`/`EdgeTAM` feeding cropped frames to `Qwen3-VL 4B`) — validated by automated architecture tests, **50× capacity arithmetic** (500,000 employees / ~1,667 peak burst RPS), degraded health probes, structured logs, UML models, and **12 ADRs**.

---

## 2. Scope & Key Deliverables

| Deliverable | Purpose | Artifact Path |
| :--- | :--- | :--- |
| **Java 21 Maven Codebase** | Full modular monolith (`workforce`, `attendance`, `compliance`, `payroll`, `spatial`, `vision`, `shared`, `bootstrap`) | `PROJECT/src/main/java/...` |
| **CO1–CO6 & Smart Dome Suites** | 41 JUnit tests: Invariants, LSP Saboteur, Layer Order, 30% Chaos, Reflection Audit, Write Skew, Arch Boundaries, AI Vision Proxy | `PROJECT/src/test/java/...` |
| **Project Abstract (DOCX & MD)** | Formal academic submission abstract ready for faculty sign-off | `PROJECT/deliverables/Project_Abstract_Employee_Attendance_Management.docx` |
| **Review Presentation PPTX** | 18-slide technical architecture & implementation review deck with custom visuals | `PROJECT/deliverables/Employee_Attendance_Management_Review.pptx` |
| **Idea Pitch & Research PPTXs** | 9-slide Idea & Vision Pitch deck + 3-slide 5-paper Comparison & Novelty deck | `PROJECT/deliverables/` |
| **HLD Dossier (6 Artifacts)** | Context, Bounded Contexts, Blast Radius, Resilience, 50× Capacity Math, Observability & Walkthrough | `PROJECT/docs/01-HLD-DOSSIER.md` |
| **12 ADRs** | All 12 formal decisions naming context, rejected alternatives, and quantified/stated costs | `PROJECT/docs/02-ADRs-ALL-12.md` |
| **UML & Smart Dome Specs** | UML diagrams + Smart Dome flowchart, Privacy Shield & Edge AI surveillance blueprint | `PROJECT/docs/03-UML-DIAGRAMS.md`, `06-SMART-DOME-AND-VISION-FRAMEWORK.md` |
| **Evidence & Rubric Packs** | Cohesion/Coupling metrics, live test/demo outputs, and 4-criterion rubric evaluation guide | `PROJECT/docs/04-CO1-TO-CO6-EVIDENCE-PACK.md`, `05-RUBRIC-EVALUATION-AND-LITERATURE-GAPS.md` |
