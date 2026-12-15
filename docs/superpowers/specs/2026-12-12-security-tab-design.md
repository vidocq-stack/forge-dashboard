# Security tab — design

Date: 2026-12-12. Request: a « Security » tab that tracks the Claude Security scans of the Vidocq monorepo
components, from the private repository `Vidocq/vidocq-security-scans` and its issues. Display only.

## Decisions of Yann

- Every signed-in user sees everything, issue titles and links included.
- The scans repository is configuration (`DASHBOARD_SECURITY_REPO`, default `Vidocq/vidocq-security-scans`), not a
  constant; so is the monorepo (`DASHBOARD_SECURITY_MONOREPO`, default `Vidocq/vidocq`).
- The fixtures (the scans repository's reports and issues of 2026-12-12) may live in the dashboard repository.

## Source and semantics (`status.py` of the scans repository, ported)

- **Scan folders**: the root folders named `CLAUDE-SECURITY-<modules>-<YYYYMMDD>-<HHMMSS>`; the date is the
  second-to-last dash part. Findings come from `FINDINGS-TRIAGE.jsonl` (only `verdict == "valid"`) when the folder
  has one, else from `CLAUDE-SECURITY-RESULTS.jsonl`. A finding's ref is `<date>-<id>`, its severity in upper case;
  when a folder of the same date already holds that id (folders walked oldest first, by the date and time of their names), `<date><time>-<id>`.
- **Issues** of the scans repository (`state=all&type=issues`, every page): an issue tracks the refs its body lists
  as lines ``- `<date>-F<n>` `` or ``- `<date><time>-F<n>` `` (each ref once, body order). Issue state: open; closed with a label `wontfix`,
  `invalid` or `duplicate` = dismissed; any other closed one = fixed. Finding state: no issue; else open if one of
  its issues is open; else fixed if one is fixed; else dismissed.
- **Component of a finding**: the components.json entry with the longest folder holding its `file`.
- **Differences with `status.py`**, on purpose:
  - a file under `vidocq-runtime/` belongs to the **Runtime** row (its extension module when it is in one, else
    « vidocq-runtime, other modules »); `status.py` names it `other`. A file outside every tracked component
    (`vidocq-parent`, the incubator, the root) is « Other files », counted in the total only.
  - `status.py` stops on an id already held under both its refs, or that an issue names and no report holds;
    the dashboard keeps the first finding, skips the unknown ref and names it under the issues list.
  - The issues that list no ref (« found outside the scans ») are not counted by `STATUS.md`. The tab lists them
    with the others (a « outside the scans » pill, filter « Origin ») and offers a box that counts them: each then
    stands for a finding of its own, its severity from its `severity/*` label, its row from its `component/*` label
    (`runtime`: the rest of the runtime; a name with no row: « other »), its state from the issue. Unticked, the
    figures are those of `STATUS.md`. The box is for the view in front of the user; it is not remembered.

## Coverage (new)

- A component is **scanned** when the `scope` of a scan's `CLAUDE-SECURITY-REVISION-*.json` holds a path equal to its
  folder, under it, or above it. Last scan: the latest `generated_at` among those scans (the folder's timestamp
  when absent), and that scan's `revision.commit` (seven characters). The day links that scan's
  `CLAUDE-SECURITY-RESULTS.md` in the scans repository; the sha links the code as scanned, the component's folder at
  that commit (the whole tree for a profile), not the commit's diff. A triage revision has no scope and counts for
  nothing.
- **Profiles**, from components.json `group`: Core = `jakartaee-core`, Web = `jakartaee-webprofile` (preview level
  included: kerckhoffs, noether), Micro = `microprofile`, Transport = `transport` (chappe), Runtime = `runtime`.
  Excluded: `build` (vidocq-parent) and the incubator level (tassis).
- **Runtime**: its units are the extension modules, the folders two levels under
  `vidocq-runtime/vidocq-runtime-extensions/` on the monorepo's main branch, listed through the contents API (one
  call for the groups, one per group: six today, 53 modules). Chosen over « the scanned modules only » because it is
  cheap and is only read again when the monorepo's main branch moves. If the listing cannot be read, the row falls
  back to the modules some scope names, without a total.
- The total line counts the components of Core, Web, Micro and Transport; the runtime counts its modules apart.

## What the tab shows

- A flat grid, one summary row per profile (Core, Web, Micro, Transport, Runtime) that unfolds into its components
  (Runtime: the modules scanned or with findings, then « other modules » when it has findings), then « Other files »
  when there are any, then the total. Columns: last scan and commit (or a « not scanned » pill), « N of M (%) »
  scanned, % fixed, per severity (critical, high, medium, low) the fixed findings with the open ones and those
  without an issue under them, no issue, open, fixed, dismissed, issues (count, open, closed). On a phone: name,
  last scan, scanned, % fixed.
- % fixed (2026-12-13): the fixed share of the findings times the share of the components scanned
  (`security/Coverage`), so what no scan covered counts as not fixed; 100 only when everything is scanned and every
  finding fixed. A component's own row keeps the share of its findings: 100 and « no finding » under it when its
  scan found none, no figure when it was never scanned (even with a finding of another scan in its folder). The total counts the components and the
  runtime modules. « Partial » scans (researchers that did not return) are not marked yet: no file says so.
- « Not scanned yet »: per profile, the components (or modules) no scan covers.
- « Issues »: number (link to the issue), state, highest severity of its findings, components, title, refs;
  filters by profile, component, state and origin (from a scan, outside the scans). On a phone: number, state, title.
- States: « reading… » until the first pass, « no access » when the token cannot read the repository (Forgejo
  answers 404 for a private repository it hides), and the data otherwise. A failed pass keeps the last data; the
  freshness badge says the loop is late.

## Colour of a name (2026-12-12, second request)

Each name (component, runtime module, profile, total) takes the colour of the worst severity still **remaining**: a
finding remains while it is open or has no issue; fixed and dismissed ones do not. A high or critical left: red; a
medium: orange; only lows: a lighter, yellower green; nothing left on a scanned row: green with a tick ✓. A row never
scanned stays neutral and keeps its « not scanned » pill, whatever its findings (humboldt). A profile, and the total,
take the worst of their scanned rows, and are green only when all of them were scanned (else neutral, `PARTIAL`).
The tooltip gives the reason, worst first: « 2 medium, 5 low remaining »,
« nothing remaining », in the 7 languages. The decision is `security/Remaining` (`UnitStatus`, `ProfileStatus` and
`SecurityReport.remaining()`), the colours are `--dash-remaining-*` and `--dash-clean` on `:root`.

Contrast: the dashboard has only its light, high-contrast theme (option A; a dark theme is out of its scope). Every
colour keeps 4.5:1 on a white row and on the total's tint `#eef0f3` (`ThemeTest`). That leaves no room for a much
lighter green: the « only lows » green `#4b7718` is as dark as the clean `#0a7a3d` but yellower, and the clean one
has the tick. The medium orange is `#a64b07`, darker than Lumo's warning `#b45309`, which falls to 4.4:1 on the tint.

## Collection

- `SecurityLoop`, every 10 min (`dashboard.collect.security.seconds`), on its own scheduler like the other loops
  (backoff, Retry-After). Each pass: the newest commit of the scans repository's `main` (one call); the folders and
  their files are read again only when it changed, at that commit (root listing, one listing per folder, the jsonl
  and revision files). The issues are read at every pass (four pages today): closing an issue does not move `main`.
  The monorepo's newest commit too; components.json and the runtime modules are read again when it changed. An
  unreadable components.json or module listing keeps the last one read; a 429 ends the pass.
- In memory only (`live/SecurityState`), rebuilt at start; `ChangeEvent.SecurityChanged` refreshes the open tabs.
- The « Rescan » button of the header shows on this tab too and runs a pass now (same guards: one at a time, one
  per 30 s, none during a rate limit).
- The production token (`FORGEJO_TOKEN`) must be able to read the private scans repository.

## Out of scope

Writing to the scans repository, regenerating `STATUS.md`, alerts, per-severity history.
