# Employee Attendance Management — 25CS2205E AOOP Capstone Project

**University:** K L Deemed to be University, Dept. of CSE – 1 (`KLVZA`)  
**Course:** `25CS2205E` — Advanced Object Oriented Programming (`L-T-P-S: 2-0-2-4`, `4 Credits`, `2026–2027 Even Sem`)  
**Course Coordinator:** D. Suresh Kumar  

---

## Project Structure

```text
PROJECT/
├── pom.xml                                        # Maven Java 21 + JUnit Jupiter build
├── .vscode/                                       # VS Code launch, settings, tasks
├── deliverables/
│   ├── Project_Abstract_Employee_Attendance_Management.docx
│   ├── Project_Rubric_Evaluation_Guide.docx           # 4-criterion rubric & literature gap dossier
│   ├── Employee_Attendance_Idea_Pitch.pptx            # 9-slide clean Idea & Vision pitch deck
│   ├── Research_Papers_Comparison_And_Novelty.pptx    # 3-slide 5-paper comparison, usage & novelty deck
│   └── Employee_Attendance_Management_Review.pptx     # 18-slide deep technical CO1–CO6 review deck
├── docs/
│   ├── 00-PROJECT-ABSTRACT.md                     # Formal academic abstract
│   ├── 01-HLD-DOSSIER.md                          # Complete 6-artefact HLD Dossier
│   ├── 02-ADRs-ALL-12.md                          # 12 Architecture Decision Records
│   ├── 03-UML-DIAGRAMS.md                         # Mermaid Class, State, Sequence, Context diagrams
│   ├── 04-CO1-TO-CO6-EVIDENCE-PACK.md             # CO1–CO6 traceability & live verification logs
│   ├── 05-RUBRIC-EVALUATION-AND-LITERATURE-GAPS.md # Novelty, Adaptability, Evaluation, Accessibility & paper gaps
│   └── 06-SMART-DOME-AND-VISION-FRAMEWORK.md      # Smart Dome, Privacy Shield & Edge AI Camera (YOLO26/RF-DETR -> Qwen3-VL 4B)
└── src/
    ├── main/java/com/klu/attendance/
    │   ├── shared/                                # DomainIds, GeoPoint, Money, WorkWindow, Result, Observability
    │   ├── workforce/                             # Employee (Role, WorkZone, HealthRiskProfile), ShiftSchedule
    │   ├── attendance/                            # AttendanceRecord, AttendanceState, Policies, Decorators, ACLs
    │   ├── compliance/                            # DepartmentShiftRoster (Write Skew guard), RegularizationChain, ShiftSwap
    │   ├── payroll/                               # OvertimePolicy, Outbox, Saga Compensation, PayrollExportFacade
    │   ├── spatial/                               # VirtualDome, Multi-Signal ID, Dwell/Health Escalation, Privacy Shield
    │   ├── vision/                                # Edge YOLO26/RF-DETR + BoT-SORT + OSNet + SAM 2/EdgeTAM -> Cropped Qwen3-VL 4B ACL & Privacy Proxy
    │   └── bootstrap/                             # CompositionRoot & AttendanceSystemDemo
    └── test/java/com/klu/attendance/
        ├── co1/Co1DomainInvariantsTest.java
        ├── co2/Co2ContractAndLspTest.java
        ├── co3/Co3PatternsAndBlastRadiusTest.java
        ├── co4/Co4ResilienceAndChaosTest.java
        ├── co5/Co5ConcurrencyAndAuditTest.java
        ├── co6/Co6ArchitectureAndObservabilityTest.java
        └── spatial/SmartDomeAndVisionFrameworkTest.java
```

---

## How to Build, Test & Run

### 1. Run All CO1–CO6, Smart Dome & Edge Vision Tests (41 Tests)
From Windows PowerShell or Command Prompt inside `C:\COLLEGE\AOOP-2,1\PROJECT`:
```powershell
.\run-tests.cmd
```
*(Automatically uses `mvn` if on PATH, or your cached Apache Maven 3.9.12 wrapper.)*  
Expected result: **41 tests run, 0 failures, 0 errors**.

### 2. Run Live End-to-End Walkthrough Demo
```powershell
.\run-demo.cmd
```
Or open `C:\COLLEGE\AOOP-2,1\PROJECT` in **VS Code**, open `AttendanceSystemDemo.java`, and press **`F5`** (or click **Run** above `main`).
