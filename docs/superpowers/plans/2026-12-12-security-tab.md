# Security tab — plan

**Spec:** `docs/superpowers/specs/2026-12-12-security-tab-design.md`. Inline execution by Claude, TDD.

1. **`domain/ComponentMap`** keeps `group` and `level` of each entry. Test: `ComponentMapTest`.
2. **Forge port** — `listDirectory(owner, repo, ref, path)` (contents API, root when `path` is empty) and
   `listIssues(owner, repo)` (`state=all&type=issues`, every page); `readFile` takes a path from the root.
   `ForgejoClient`, `ForgejoJson.toEntries` / `toIssues` (real fixtures under `fixtures/security/`), `FakeForgeApi`.
3. **`security`** (pure, port of `status.py`) — `ScanReports` (folder date, findings of a jsonl, triage verdicts),
   `ScanRevision`, `IssueState` / `FindingState`, `Profile`, `SecurityReport.of(scans, issues, components, modules)`
   with units, coverage, counts and tracked issues. Tests: `ScanReportsTest`, `SecurityReportTest` (rules) and
   `SecurityReportFixtureTest` (the 2026-12-12 data reaches the totals of `STATUS.md`).
4. **`live/SecurityState`**, `SecuritySnapshot` (waiting, no access, ready), `ChangeEvent.SecurityChanged`.
5. **`collect/SecurityLoop`** — head-driven re-reads, issues each pass, monorepo map and modules on its head,
   no-access state. `CollectorScheduler`: the loop and its rescans. Tests: `SecurityLoopTest` (fake forge fed with
   the fixtures).
6. **UI** — `ui/model/SecurityModel` (rows with folding, not-scanned lists, issue rows and filters; tested without
   Vaadin), `SecurityPanel`, `ViewMode.SECURITY`, the rescan button on the tab, keys in the 7 languages.
   Tests: `SecurityModelTest`, `SecurityPanelTest` (built without the application), `MainViewIntegrationTest`.
7. README (tab, variables, cadences), full suite.
