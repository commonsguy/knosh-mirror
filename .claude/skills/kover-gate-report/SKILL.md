# KoverGate Report

A testing workflow for identifying and closing coverage gaps after modifying tests in a Gradle-based project.

## Workflow

**Step 1: Execute coverage analysis**

Run the coverage gate task for the target module:
```
./gradlew :<module>:koverGateReport
```
For the root aggregate (all modules except `koogler-agents`):
```
./gradlew koverGateReport
```

**Step 2: Review the gap report**

Read the JSON report at `<module>/build/reports/kover/gap-report.json` (or `build/reports/kover/gap-report.json` for the root aggregate). It contains:
- Coverage percentages and configured thresholds for each metric
- File-level lists of uncovered lines and branches

**Step 3: Analyze results**

If coverage requirements are met, the task succeeds. If not, the report shows exactly which lines and branches lack coverage.

**Step 4: Write targeted tests**

Write new tests addressing the specific lines and conditional branches identified in the gap report.

**Step 5: Validate**

Re-run the coverage gate task to verify all gaps are closed. Repeat as needed.

## Configuration reference

Thresholds are configured per-module in each `build.gradle.kts` via the `koverGate { }` block. See `docs/iverson/plans/2026-04-09-kovergate.md` for the initial setup context.
