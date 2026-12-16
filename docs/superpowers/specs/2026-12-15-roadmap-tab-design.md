# Roadmap tab — design

## Intent
The maintainers want to see, per version of the monorepo, what is done and what remains, how complete each version is,
and the versions already released. Where the sources disagree (milestones, tags, release plan), the dashboard says so,
so that the tickets or the file get fixed. Approved by the maintainer on 2026-12-15 ("code push merge").

## Goals
- A `Roadmap` view, the same for every org (org tabs hidden, like Security).
- Per version: state, completeness, date, plan content, issues done and remaining.
- A box of inconsistencies, each with a link to the milestone to fix.

## Non-goals
- Other repositories (only `Vidocq/vidocq` has milestones), per-component roadmaps, editing anything.

## Approaches
1. Milestones only. Simple, but no release date, and cannot tell a released version from a closed one.
2. **Milestones + tags (+ the release plan table for content and cross-checks)**. Chosen: the tag is the truth of a
   release, the milestone the truth of the work, the plan the intent; their gaps are exactly the warnings.
3. Parse every component `ROADMAP.md`. Rejected: free-form files, brittle.

## Design
- Source: `repos/<repo>/milestones`, `tags`, issues per milestone (re-read only when the milestone's counts or state
  change), and the `Release plan` table of the roadmap file on `main` (tolerant parser: no table, no comparison).
- Version status: `RELEASED` (tag `v<title>` or `<title>` exists), `COMPLETE` (all issues closed, no tag),
  `IN_PROGRESS`, `PLANNED`. `Backlog` is not a version.
- Completeness: closed / all issues, whole percent from 5 issues, counts only below.
- Upcoming: by version number ascending (a release candidate before its release, `1.0.x` after the releases of its
  line), not by due date. Released: by version number descending.
- Warnings: released milestone open; released with open issues; closed without tag (not for `-RC`); closed with open
  issues; open past its due date with open issues; milestone absent from the plan; plan version without milestone;
  plan says released without tag; tag without the plan saying released.
- Loop every 600 s (`dashboard.collect.roadmap.seconds`), Rescan button, snapshot in memory, push on `RoadmapChanged`.
