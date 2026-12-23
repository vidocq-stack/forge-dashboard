package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.domain.ComponentMap;
import io.vidocq.tools.dashboard.forge.ForgeIssue;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rules of {@code status.py}, and the coverage and profiles the dashboard adds. */
class SecurityReportTest {

    private static final ComponentMap MAP = ComponentMap.parse("""
            {"components": [
              {"tag": "PARENT", "path": "vidocq-parent", "group": "build", "level": "stable"},
              {"tag": "RUNTIME", "path": "vidocq-runtime", "group": "runtime", "level": "stable"},
              {"tag": "CHAPPE", "path": "c/transport/chappe", "group": "transport", "level": "stable"},
              {"tag": "VAUBAN", "path": "c/core/vauban", "group": "jakartaee-core", "level": "stable"},
              {"tag": "CASSINI", "path": "c/core/cassini", "group": "jakartaee-core", "level": "stable"},
              {"tag": "FOY", "path": "c/web/foy", "group": "jakartaee-webprofile", "level": "stable"},
              {"tag": "NOETHER", "path": "p/web/noether", "group": "jakartaee-webprofile", "level": "preview"},
              {"tag": "RAVEL", "path": "c/micro/ravel", "group": "microprofile", "level": "stable"},
              {"tag": "TASSIS", "path": "i/tassis", "group": "jakartaee", "level": "incubator"}
            ]}""");
    private static final String EXT = "vidocq-runtime/vidocq-runtime-extensions/";
    private static final List<String> MODULES = List.of(EXT + "core/vidocq-runtime-cassini-rest-extension",
            EXT + "core/vidocq-runtime-cassini-rest-extension-dev", EXT + "web/vidocq-runtime-foy-servlet-extension");

    private static Finding finding(String ref, String severity, String file) {
        return new Finding(ref, severity, file, "title of " + ref);
    }

    /** The label {@code attack-surface} marks the issues of an attack surface analysis, whatever their state. */
    @Test
    void anIssueLabelledAttackSurfaceIsMarked() {
        List<Scan> scans = List.of(scan("CLAUDE-SECURITY-foy-20261213-230140", List.of(), "2026-12-13T23:01:40Z",
                "bbbb222", "c/web/foy"));
        List<ForgeIssue> issues = List.of(
                issue(1, "open", "## Evidence\n\nAttack surface analysis, the evidence record `%s`.".formatted(
                        "CLAUDE-SECURITY-attack-surface-20261220-212404/stage1-default-attack-surface-reduction/findings/F101.md"), "attack-surface", "scan/20261220", "component/foy", "severity/low"),
                issue(2, "closed", "from the analysis, fixed", "attack-surface", "component/foy", "severity/medium"),
                issue(3, "open", "found by a fix", "component/foy", "severity/low"));

        SecurityReport report = SecurityReport.of(scans, issues, MAP, MODULES, true);
        assertEquals(List.of(true, true, false),
                report.outside().stream().map(OutsideIssue::attackSurface).toList());
        assertEquals(IssueState.FIXED, report.outside().get(1).state());
        Counts foy = unit(report, "foy").counts();
        assertEquals(3, foy.findings());
        assertEquals(2, foy.open());
        assertEquals(1, foy.fixed());
        assertEquals("CLAUDE-SECURITY-attack-surface-20261220-212404/stage1-default-attack-surface-reduction/findings/F101.md", report.outside().getFirst().evidence());
        assertNull(report.outside().get(1).evidence(), "no evidence record in its body");
    }

    /** The label {@code fuzzing} marks the issues the fuzz targets found. */
    @Test
    void anIssueLabelledFuzzingIsMarked() {
        List<Scan> scans = List.of(scan("CLAUDE-SECURITY-foy-20261213-230140", List.of(), "2026-12-13T23:01:40Z",
                "bbbb222", "c/web/foy"));
        List<ForgeIssue> issues = List.of(
                issue(1, "open", "found by a fuzz target", "fuzzing", "component/foy", "severity/high"),
                issue(2, "open", "found by a fix", "component/foy", "severity/low"));

        SecurityReport report = SecurityReport.of(scans, issues, MAP, MODULES, true);

        assertEquals(List.of(true, false), report.outside().stream().map(OutsideIssue::fuzzing).toList());
        assertEquals(2, unit(report, "foy").counts().open());
    }

    private static ForgeIssue issue(int number, String state, String body, String... labels) {
        return new ForgeIssue(number, "issue " + number, state, List.of(labels), body,
                "https://codefloe.com/Vidocq/vidocq-security-scans/issues/" + number);
    }

    private static Scan scan(String folder, List<Finding> findings, String at, String commit, String... scope) {
        return new Scan(folder, findings, new ScanRevision(at == null ? null : Instant.parse(at), commit,
                List.of(scope)));
    }

    private static SecurityReport report(List<Scan> scans, List<ForgeIssue> issues) {
        return SecurityReport.of(scans, issues, MAP, MODULES);
    }

    private static UnitStatus unit(SecurityReport report, String name) {
        return report.profiles().stream().flatMap(p -> p.units().stream()).filter(u -> u.unit().name().equals(name))
                .findFirst().orElseThrow(() -> new AssertionError("no unit " + name));
    }

    private static ProfileStatus profile(SecurityReport report, Profile profile) {
        return report.profiles().stream().filter(p -> p.profile() == profile).findFirst().orElseThrow();
    }

    /**
     * As status.py: a second folder of the same date that reuses an id is read as {@code <date><time>-<id>}, the
     * oldest scan first; an issue names either form.
     */
    @Test
    void aSecondFolderOfTheSameDateKeepsItsFindings() {
        SecurityReport report = report(List.of(
                scan("CLAUDE-SECURITY-foy-20261213-230140",
                        List.of(finding("20261213-F1", "LOW", "c/web/foy/B.java")),
                        "2026-12-13T23:01:40Z", "bbbb222", "c/web/foy"),
                scan("CLAUDE-SECURITY-chappe-20261213-195954",
                        List.of(finding("20261213-F1", "HIGH", "c/transport/chappe/A.java")),
                        "2026-12-13T19:59:54Z", "aaaa111", "c/transport/chappe")),
                List.of(issue(1, "closed", "- `20261213-F1`"), issue(2, "open", "- `20261213230140-F1`")));

        assertEquals(2, report.total().findings());
        assertEquals(1, unit(report, "chappe").counts().fixed());
        assertEquals(1, unit(report, "foy").counts().findings());
        assertEquals(1, unit(report, "foy").counts().open());
        assertEquals(0, report.outsideIssues());
        assertEquals(List.of(), report.unknownRefs());
        assertEquals(List.of("20261213-F1", "20261213230140-F1"),
                report.findings().stream().map(t -> t.finding().ref()).toList());
    }

    /** The oldest scan keeps the short ref, whatever the modules in the folder's name. */
    @Test
    void theOldestScanOfADayKeepsTheShortRef() {
        SecurityReport report = report(List.of(
                scan("CLAUDE-SECURITY-foy-20261214-124236",
                        List.of(finding("20261214-F1", "LOW", "c/web/foy/B.java")),
                        "2026-12-14T12:42:36Z", "bbbb222", "c/web/foy"),
                scan("CLAUDE-SECURITY-kerckhoffs-20261214-094845",
                        List.of(finding("20261214-F1", "HIGH", "c/transport/chappe/A.java")),
                        "2026-12-14T09:48:45Z", "aaaa111", "c/transport/chappe")),
                List.of(issue(1, "closed", "- `20261214-F1`")));

        assertEquals(1, unit(report, "chappe").counts().fixed());
        assertEquals(0, unit(report, "foy").counts().fixed());
        assertEquals(List.of("20261214-F1", "20261214124236-F1"),
                report.findings().stream().map(t -> t.finding().ref()).toList());
    }

    /**
     * An issue that lists no ref was found outside the scans: it is kept apart, with the severity and component of its
     * labels, and counted as a finding of its own only when asked.
     */
    @Test
    void issuesFoundOutsideTheScansCanBeCounted() {
        List<Scan> scans = List.of(scan("CLAUDE-SECURITY-foy-20261213-230140", List.of(), "2026-12-13T23:01:40Z",
                "bbbb222", "c/web/foy"));
        List<ForgeIssue> issues = List.of(
                issue(1, "open", "found by a fix", "component/foy", "severity/low"),
                issue(2, "closed", "found by a fix", "component/foy", "severity/medium", "wontfix"),
                issue(3, "open", "no scan row", "component/zzz", "severity/high"),
                issue(4, "open", "no severity", "component/foy"));

        SecurityReport apart = SecurityReport.of(scans, issues, MAP, MODULES);
        assertEquals(4, apart.outsideIssues());
        assertEquals(0, apart.total().findings(), "not counted");
        OutsideIssue first = apart.outside().getFirst();
        assertEquals("foy", first.unit().name());
        assertEquals("LOW", first.severity());
        assertEquals(IssueState.OPEN, first.state());
        assertEquals(IssueState.DISMISSED, apart.outside().get(1).state());
        assertNull(apart.outside().get(2).unit(), "no row of that name");
        assertEquals("zzz", apart.outside().get(2).component());
        assertEquals("LOW", apart.outside().get(3).severity(), "no severity label: low");

        SecurityReport counted = SecurityReport.of(scans, issues, MAP, MODULES, true);
        assertEquals(4, counted.outsideIssues());
        assertEquals(4, counted.total().findings());
        Counts foy = unit(counted, "foy").counts();
        assertEquals(3, foy.findings());
        assertEquals(2, foy.open());
        assertEquals(1, foy.dismissed());
        assertEquals(2, foy.severity("LOW").open(), "the one with a low label, and the one without a severity");
        assertEquals(1, foy.severity("MEDIUM").findings());
        assertEquals(3, foy.issues());
        assertEquals(1, counted.other().findings(), "the one whose component has no row");
        assertEquals(1, counted.other().high());
    }

    @Test
    void theRefsOfAnIssueAreItsListLinesEachOnce() {
        assertEquals(List.of("20261201-F7", "20261202-F9"), SecurityReport.refs("""
                Covers:
                - `20261201-F7` the first
                - `20261202-F9`
                - `20261201-F7` again
                See `20261201-F8` and  - `20261201-F10` inline: not counted.
                """));
        assertEquals(List.of(), SecurityReport.refs(""));
        assertEquals(List.of("20261213220652-F1", "20261213-F2"), SecurityReport.refs("""
                - `20261213220652-F1` a second folder of the day, with its time
                - `20261213-F2`
                - `2026121322-F3` neither a date nor a date and a time
                """), "status.py: \\d{8}(?:\\d{6})?-F\\d+");
    }

    /** Open; closed with wontfix, invalid or duplicate: dismissed; any other closed one: fixed. */
    @Test
    void theStateOfAnIssue() {
        assertEquals(IssueState.OPEN, IssueState.of(issue(1, "open", "", "wontfix")));
        assertEquals(IssueState.FIXED, IssueState.of(issue(2, "closed", "", "severity/high")));
        assertEquals(IssueState.DISMISSED, IssueState.of(issue(3, "closed", "", "duplicate")));
        assertEquals(IssueState.DISMISSED, IssueState.of(issue(4, "closed", "", "invalid")));
    }

    /** No issue; else open before fixed, fixed before dismissed. */
    @Test
    void theStateOfAFinding() {
        assertEquals(FindingState.NO_ISSUE, FindingState.of(List.of()));
        assertEquals(FindingState.OPEN, FindingState.of(List.of(IssueState.FIXED, IssueState.OPEN)));
        assertEquals(FindingState.FIXED, FindingState.of(List.of(IssueState.DISMISSED, IssueState.FIXED)));
        assertEquals(FindingState.DISMISSED, FindingState.of(List.of(IssueState.DISMISSED)));
    }

    /**
     * A finding belongs to the longest folder that holds its file: a component, a runtime extension module, the rest
     * of the runtime; a file elsewhere (vidocq-parent, the incubator) is « other ».
     */
    @Test
    void theUnitOfAFinding() {
        SecurityReport report = report(List.of(new Scan("CLAUDE-SECURITY-x-20261201-000000", List.of(
                finding("20261201-F1", "HIGH", "c/core/cassini/cassini-core/A.java"),
                finding("20261201-F2", "LOW", EXT + "core/vidocq-runtime-cassini-rest-extension-dev/B.java"),
                finding("20261201-F3", "LOW", "vidocq-runtime/vidocq-runtime-core/C.java"),
                finding("20261201-F4", "LOW", "vidocq-parent/pom.xml"),
                finding("20261201-F5", "LOW", "i/tassis/D.java")), null)), List.of());

        List<String> units = report.findings().stream()
                .map(f -> f.unit() == null ? "other" : f.unit().name()).toList();
        assertEquals(List.of("cassini", "vidocq-runtime-cassini-rest-extension-dev", "vidocq-runtime", "other",
                "other"), units);
        assertEquals(5, report.total().findings());
        assertEquals(2, report.other().findings());
        assertEquals(2, profile(report, Profile.RUNTIME).counts().findings());
    }

    /** Core, Web (preview included), Micro, Transport and Runtime; build and incubator aside. */
    @Test
    void theProfilesAndTheirComponents() {
        SecurityReport report = report(List.of(), List.of());
        assertEquals(List.of(Profile.CORE, Profile.WEB, Profile.MICRO, Profile.TRANSPORT, Profile.RUNTIME),
                report.profiles().stream().map(ProfileStatus::profile).toList());
        assertEquals(List.of("vauban", "cassini"), names(profile(report, Profile.CORE)));
        assertEquals(List.of("foy", "noether"), names(profile(report, Profile.WEB)));
        assertEquals(List.of("chappe"), names(profile(report, Profile.TRANSPORT)));
        assertEquals(List.of("vidocq-runtime-cassini-rest-extension", "vidocq-runtime-cassini-rest-extension-dev",
                "vidocq-runtime-foy-servlet-extension", "vidocq-runtime"), names(profile(report, Profile.RUNTIME)));
        assertEquals(6, report.componentsTotal(), "the four profiles, not the runtime");
        assertEquals(0, report.componentsScanned());
    }

    private static List<String> names(ProfileStatus profile) {
        return profile.units().stream().map(u -> u.unit().name()).toList();
    }

    /**
     * Scanned when a scope holds its folder; the latest scan gives the date and the commit; a triage (no scope)
     * counts for nothing. The runtime counts its extension modules.
     */
    @Test
    void coverageFromTheScopes() {
        SecurityReport report = report(List.of(
                scan("CLAUDE-SECURITY-chappe-foy-20261201-200637", List.of(), "2026-12-02T09:47:13Z", "aaaa111",
                        "c/transport/chappe", "c/web/foy"),
                scan("CLAUDE-SECURITY-chappe-foy-20261202-111211", List.of(), null, "aaaa111"),
                scan("CLAUDE-SECURITY-cassini-foy-20261203-124738", List.of(), "2026-12-04T06:12:25Z", "bbbb222",
                        "c/core/cassini", "c/web/foy/foy-core", EXT + "core/vidocq-runtime-cassini-rest-extension")),
                List.of());

        UnitStatus foy = unit(report, "foy");
        assertTrue(foy.scanned());
        assertEquals(Instant.parse("2026-12-04T06:12:25Z"), foy.lastScan());
        assertEquals("bbbb222", foy.commit());
        assertEquals("aaaa111", unit(report, "chappe").commit());
        assertEquals("CLAUDE-SECURITY-cassini-foy-20261203-124738", foy.folder());
        assertFalse(unit(report, "vauban").scanned());
        assertNull(unit(report, "vauban").lastScan());

        ProfileStatus core = profile(report, Profile.CORE);
        assertEquals(1, core.scanned());
        assertEquals(2, core.total());
        assertEquals(List.of("vauban"), core.notScanned());
        assertEquals(Instant.parse("2026-12-04T06:12:25Z"), core.lastScan());
        ProfileStatus runtime = profile(report, Profile.RUNTIME);
        assertEquals(1, runtime.scanned());
        assertEquals(3, runtime.total());
        assertEquals(3, report.componentsScanned());
        assertEquals(6, report.componentsTotal());
    }

    /** Without the list of the modules, the runtime knows the modules its scopes name, and no total. */
    @Test
    void runtimeModulesUnknown() {
        SecurityReport report = SecurityReport.of(List.of(scan("CLAUDE-SECURITY-cassini-20261203-124738", List.of(),
                "2026-12-04T06:12:25Z", "bbbb222", EXT + "core/vidocq-runtime-cassini-rest-extension")), List.of(),
                MAP, null);
        ProfileStatus runtime = profile(report, Profile.RUNTIME);
        assertNull(runtime.total());
        assertEquals(1, runtime.scanned());
        assertEquals(List.of("vidocq-runtime-cassini-rest-extension", "vidocq-runtime"), names(runtime));
    }

    /** Counts, states and issues of a component, and the tracked issues with their highest severity. */
    @Test
    void countsOfAComponent() {
        List<Finding> found = List.of(
                finding("20261201-F1", "HIGH", "c/core/cassini/A.java"),
                finding("20261201-F2", "MEDIUM", "c/core/cassini/B.java"),
                finding("20261201-F3", "LOW", "c/core/cassini/C.java"),
                finding("20261201-F4", "CRITICAL", "c/core/cassini/D.java"),
                finding("20261201-F5", "LOW", "c/core/vauban/E.java"));
        List<ForgeIssue> issues = List.of(
                issue(3, "open", "- `20261201-F2`\n- `20261201-F1`"),
                issue(1, "closed", "- `20261201-F1`"),
                issue(2, "closed", "- `20261201-F4`", "wontfix"),
                issue(4, "open", "noticed while fixing"),
                issue(5, "closed", "- `20261299-F1`"));
        SecurityReport report = report(List.of(new Scan("CLAUDE-SECURITY-cassini-20261201-000000", found, null)),
                issues);

        Counts cassini = unit(report, "cassini").counts();
        assertEquals(4, cassini.findings());
        assertEquals(List.of(1, 1, 1, 1), List.of(cassini.critical(), cassini.high(), cassini.medium(), cassini.low()));
        assertEquals(1, cassini.noIssue());
        assertEquals(2, cassini.open(), "F1 has an open and a fixed issue: open");
        assertEquals(0, cassini.fixed());
        assertEquals(1, cassini.dismissed());
        assertEquals(3, cassini.issues());
        assertEquals(1, cassini.issuesOpen());
        assertEquals(2, cassini.issuesClosed());
        assertEquals(0, cassini.fixedPercent());
        assertEquals(new Tally(1, 0, 0, 1), cassini.severity("LOW"), "F3 has no issue");
        assertEquals(new Tally(1, 0, 1, 0), cassini.severity("HIGH"));
        assertEquals(new Tally(1, 0, 0, 0), cassini.severity("CRITICAL"), "dismissed");

        assertEquals(List.of(1, 2, 3, 5), report.issues().stream().map(i -> i.issue().number()).toList(),
                "the issues that name a finding, by number; #5 names one that no report holds");
        assertEquals(List.of(), report.issues().get(3).units());
        TrackedIssue third = report.issues().get(2);
        assertEquals(IssueState.OPEN, third.state());
        assertEquals(List.of("20261201-F2", "20261201-F1"), third.refs());
        assertEquals("HIGH", third.severity());
        assertEquals(List.of("cassini"), third.units().stream().map(SecurityUnit::name).toList());
        assertEquals(1, report.outsideIssues());
        assertEquals(List.of("20261299-F1"), report.unknownRefs());
    }

    /** What remains is open or has no issue; fixed and dismissed findings do not remain. */
    @Test
    void remainingFindingsBySeverity() {
        List<Finding> found = List.of(
                finding("20261201-F1", "HIGH", "c/core/cassini/A.java"),
                finding("20261201-F2", "MEDIUM", "c/core/cassini/B.java"),
                finding("20261201-F3", "LOW", "c/core/cassini/C.java"),
                finding("20261201-F4", "CRITICAL", "c/core/cassini/D.java"),
                finding("20261201-F5", "LOW", "c/core/cassini/E.java"));
        List<ForgeIssue> issues = List.of(
                issue(1, "closed", "- `20261201-F1`"),
                issue(2, "open", "- `20261201-F2`"),
                issue(3, "closed", "- `20261201-F4`", "wontfix"));
        Counts cassini = unit(report(List.of(new Scan("CLAUDE-SECURITY-cassini-20261201-000000", found, null)),
                issues), "cassini").counts();
        assertEquals(List.of(0, 0, 1, 2), List.of(cassini.remainingCritical(), cassini.remainingHigh(),
                cassini.remainingMedium(), cassini.remainingLow()));
    }

    /**
     * The worst severity remaining decides: high or critical, then medium, then low; nothing left on a scanned unit
     * is clean; a unit never scanned is neutral whatever its findings. A profile takes the worst of its scanned units.
     */
    @Test
    void theWorstSeverityRemainingDecides() {
        List<Finding> found = List.of(
                finding("20261201-F1", "CRITICAL", "c/core/cassini/A.java"),
                finding("20261201-F2", "LOW", "c/core/vauban/B.java"),
                finding("20261201-F3", "HIGH", "c/web/foy/C.java"),
                finding("20261201-F4", "MEDIUM", "c/web/noether/D.java"),
                finding("20261201-F5", "LOW", "c/micro/ravel/E.java"));
        List<ForgeIssue> issues = List.of(issue(1, "closed", "- `20261201-F3`"));
        SecurityReport report = report(List.of(scan("CLAUDE-SECURITY-x-20261201-000000", found,
                "2026-12-02T09:47:13Z", "aaaa111", "c/core/cassini", "c/core/vauban", "c/web/foy",
                "c/micro/ravel", "c/transport/chappe")), issues);

        assertEquals(Remaining.REMAINING_CRITICAL, unit(report, "cassini").remaining(), "a critical is not a high");
        assertEquals(Remaining.REMAINING_LOW, unit(report, "vauban").remaining());
        assertEquals(Remaining.CLEAN, unit(report, "foy").remaining(), "its high is fixed");
        assertEquals(Remaining.NOT_SCANNED, unit(report, "noether").remaining(), "never scanned: neutral");
        assertEquals(Remaining.CLEAN, unit(report, "chappe").remaining(), "scanned, no finding");
        assertEquals(Remaining.REMAINING_CRITICAL, profile(report, Profile.CORE).remaining());
        assertEquals(Remaining.PARTIAL, profile(report, Profile.WEB).remaining(), "noether is not scanned: not clean");
        assertEquals(Remaining.NOT_SCANNED, profile(report, Profile.RUNTIME).remaining());
        assertEquals(Remaining.REMAINING_CRITICAL, report.remaining());
        assertEquals(new Remainder(0, 0, 0, 0), profile(report, Profile.WEB).remainder(),
                "the profile's remainder leaves the unscanned units out");
        assertEquals(new Remainder(1, 0, 0, 2), report.remainder());
    }

    /**
     * A share fixed is over the whole profile: what no scan covered counts as not fixed, so two components of five,
     * all fixed, make 40 %, not 100 %, and the profile is not clean.
     */
    @Test
    void theShareFixedCountsTheUnscannedComponents() {
        ComponentMap five = ComponentMap.parse("""
                {"components": [
                  {"tag": "FOY", "path": "w/foy", "group": "jakartaee-webprofile", "level": "stable"},
                  {"tag": "KERCKHOFFS", "path": "w/kerckhoffs", "group": "jakartaee-webprofile", "level": "stable"},
                  {"tag": "PEANO", "path": "w/peano", "group": "jakartaee-webprofile", "level": "stable"},
                  {"tag": "IBARRA", "path": "w/ibarra", "group": "jakartaee-webprofile", "level": "stable"},
                  {"tag": "BODONI", "path": "w/bodoni", "group": "jakartaee-webprofile", "level": "stable"},
                  {"tag": "RAVEL", "path": "m/ravel", "group": "microprofile", "level": "stable"}
                ]}""");
        List<Finding> found = List.of(finding("20261201-F1", "HIGH", "w/foy/A.java"),
                finding("20261201-F2", "LOW", "w/kerckhoffs/B.java"));
        SecurityReport report = SecurityReport.of(List.of(scan("CLAUDE-SECURITY-x-20261201-000000", found,
                "2026-12-02T09:47:13Z", "aaaa111", "w/foy", "w/kerckhoffs")),
                List.of(issue(1, "closed", "- `20261201-F1`\n- `20261201-F2`")), five, List.of());

        ProfileStatus web = profile(report, Profile.WEB);
        assertEquals(40, web.fixedPercent());
        assertEquals(Remaining.PARTIAL, web.remaining());
        assertEquals(100, web.counts().fixedPercent(), "of its findings alone");
        assertEquals(0, profile(report, Profile.MICRO).fixedPercent(), "never scanned: nothing fixed");
        assertEquals(2, report.scanned());
        assertEquals(6, report.units());
        assertEquals(33, report.fixedPercent());
        assertEquals(Remaining.PARTIAL, report.remaining());
    }

    /** 100 % only when everything is scanned and everything fixed: rounding never gets there early. */
    @Test
    void almostEverythingFixedIsNotOneHundred() {
        assertEquals(99, Coverage.fixedPercent(999, 1000, 1, 1));
        assertEquals(99, Coverage.fixedPercent(1, 1, 999, 1000));
        assertEquals(100, Coverage.fixedPercent(3, 3, 2, 2));
        assertEquals(50, Coverage.fixedPercent(0, 0, 1, 2), "scanned without a finding");
        assertNull(Coverage.fixedPercent(0, 0, 0, null), "the number of modules is not known");
    }

    /** As status.py writes it: « {:.0f} », half to even. */
    @Test
    void percentagesRoundHalfToEven() {
        assertEquals(12, Counts.percent(1, 8));
        assertEquals(38, Counts.percent(3, 8));
        assertEquals(59, Counts.percent(115, 194));
        assertNull(Counts.percent(0, 0));
    }

    /** The short ref and the one with the time both taken: status.py stops; here the first ones keep them. */
    @Test
    void aRefIsKeptOnce() {
        SecurityReport report = report(List.of(
                new Scan("CLAUDE-SECURITY-a-20261201-000000",
                        List.of(finding("20261201-F1", "HIGH", "c/web/foy/A")), null),
                new Scan("CLAUDE-SECURITY-b-20261201-000000",
                        List.of(finding("20261201-F1", "MEDIUM", "c/web/foy/B")), null),
                new Scan("CLAUDE-SECURITY-c-20261201-000000",
                        List.of(finding("20261201-F1", "LOW", "c/web/foy/C")), null)),
                List.of());
        assertEquals(List.of("20261201-F1", "20261201000000-F1"),
                report.findings().stream().map(t -> t.finding().ref()).toList());
        assertEquals(0, report.total().low());
    }
}
