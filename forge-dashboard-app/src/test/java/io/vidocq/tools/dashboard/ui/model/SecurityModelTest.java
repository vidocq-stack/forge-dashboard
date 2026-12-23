package io.vidocq.tools.dashboard.ui.model;

import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.security.Finding;
import io.vidocq.tools.dashboard.security.IssueState;
import io.vidocq.tools.dashboard.security.Profile;
import io.vidocq.tools.dashboard.security.Remainder;
import io.vidocq.tools.dashboard.security.Remaining;
import io.vidocq.tools.dashboard.security.Scan;
import io.vidocq.tools.dashboard.security.ScanRevision;
import io.vidocq.tools.dashboard.security.SecurityFixtures;
import io.vidocq.tools.dashboard.security.SecurityReport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rows of the security tab from the report of 2026-12-12, in English and French. */
class SecurityModelTest {

    private static final String REPO = "https://codefloe.com/Vidocq/vidocq";
    private static final String SCANS = REPO + "-security-scans";
    private static final SecurityModel.ScanLinks LINKS = SecurityModel.ScanLinks.of(SCANS, REPO);
    private static final Messages EN = Messages.forLocale(Locale.ENGLISH);
    private static SecurityReport report;

    @BeforeAll
    static void read() {
        report = SecurityReport.of(SecurityFixtures.scans(), SecurityFixtures.issues(), SecurityFixtures.components(),
                SecurityFixtures.runtimeModules());
    }

    private static List<SecurityModel.Row> rows(Set<Profile> unfolded) {
        return SecurityModel.rows(report, unfolded, LINKS, EN);
    }

    /** Folded: one row per profile, then the total; each profile row says it unfolds. */
    @Test
    void foldedThereIsOneRowPerProfileAndTheTotal() {
        List<SecurityModel.Row> rows = rows(Set.of());
        assertEquals(List.of("Core", "Web", "Micro", "Transport", "Runtime", "Total"),
                rows.stream().map(SecurityModel.Row::name).toList());
        SecurityModel.Row core = rows.getFirst();
        assertEquals(SecurityModel.Kind.PROFILE, core.kind());
        assertTrue(core.unfoldable());
        assertFalse(core.unfolded());
        assertEquals("2 of 3 (67 %)", core.coverage());
        assertEquals("2026-12-04", core.lastScan());
        assertEquals("6af4348", core.commit());
        assertEquals(REPO + "/src/commit/6af4348fd3e483c41f9fddd2d309028ff37544d3", core.codeUrl());
        assertTrue(core.reportUrl().startsWith(SCANS + "/src/branch/main/CLAUDE-SECURITY-"), core.reportUrl());
        assertTrue(core.reportUrl().endsWith("/CLAUDE-SECURITY-RESULTS.md"), core.reportUrl());
        assertEquals("7 of 53 modules (13 %)", rows.get(4).coverage());
        SecurityModel.Row total = rows.getLast();
        assertEquals(SecurityModel.Kind.TOTAL, total.kind());
        assertEquals("13 of 72 (18 %)", total.coverage());
        assertEquals(11, total.fixedPercent());
        assertEquals(web(rows).fixedPercent(), report.profiles().get(1).fixedPercent());
        assertEquals(194, total.counts().findings());
        assertFalse(total.unfoldable());
    }

    /** The issues of an attack surface analysis, open and fixed, are one origin of their own. */
    @Test
    void theAttackSurfaceIssuesAreAnOrigin() {
        List<io.vidocq.tools.dashboard.forge.ForgeIssue> issues = new java.util.ArrayList<>(SecurityFixtures.issues());
        String url = SCANS + "/issues/";
        issues.add(new io.vidocq.tools.dashboard.forge.ForgeIssue(9001, "[FOY] F101: one", "open",
                List.of("attack-surface", "scan/20261220", "component/foy", "severity/low"),
                "the evidence record `CLAUDE-SECURITY-attack-surface-20261220-212404/stage1-default-attack-surface-reduction/findings/F101.md`.", url + 9001));
        issues.add(new io.vidocq.tools.dashboard.forge.ForgeIssue(9002, "[FOY] F102: two", "closed",
                List.of("attack-surface", "scan/20261220", "component/foy", "severity/medium"), "", url + 9002));
        SecurityReport withAnalysis = SecurityReport.of(SecurityFixtures.scans(), issues,
                SecurityFixtures.components(), SecurityFixtures.runtimeModules());

        List<SecurityModel.IssueRow> rows = SecurityModel.issues(withAnalysis, null, null, null,
                SecurityModel.Origin.ATTACK_SURFACE);
        assertEquals(List.of(9001, 9002), rows.stream().map(SecurityModel.IssueRow::number).toList());
        assertEquals(List.of(IssueState.OPEN, IssueState.FIXED),
                rows.stream().map(SecurityModel.IssueRow::state).toList());
        assertTrue(rows.stream().allMatch(SecurityModel.IssueRow::attackSurface));
        assertEquals("CLAUDE-SECURITY-attack-surface-20261220-212404/stage1-default-attack-surface-reduction/findings/F101.md", rows.getFirst().evidence());
        assertNull(rows.getLast().evidence());
        assertEquals(SCANS + "/src/branch/main/" + rows.getFirst().evidence(), LINKS.file(rows.getFirst().evidence()));
        assertEquals(88, SecurityModel.issues(withAnalysis, null, null, null, SecurityModel.Origin.SCANS).size());
        assertEquals(101 + 2, SecurityModel.issues(withAnalysis, null, null, null, SecurityModel.Origin.OUTSIDE)
                .size(), "outside the scans still holds them: no finding of a scan names them");
    }

    /** The issues the fuzz targets found are one origin of their own. */
    @Test
    void theFuzzingIssuesAreAnOrigin() {
        List<io.vidocq.tools.dashboard.forge.ForgeIssue> issues = new java.util.ArrayList<>(SecurityFixtures.issues());
        issues.add(new io.vidocq.tools.dashboard.forge.ForgeIssue(9003, "[CHAMPOLLION] one", "open",
                List.of("fuzzing", "component/champollion", "severity/high"), "", SCANS + "/issues/9003"));
        SecurityReport withFuzzing = SecurityReport.of(SecurityFixtures.scans(), issues,
                SecurityFixtures.components(), SecurityFixtures.runtimeModules());

        List<SecurityModel.IssueRow> rows = SecurityModel.issues(withFuzzing, null, null, null,
                SecurityModel.Origin.FUZZING);

        assertEquals(List.of(9003), rows.stream().map(SecurityModel.IssueRow::number).toList());
        assertTrue(rows.getFirst().fuzzing());
        assertTrue(rows.getFirst().outside());
        assertEquals(88, SecurityModel.issues(withFuzzing, null, null, null, SecurityModel.Origin.SCANS).size());
        assertEquals(101 + 1, SecurityModel.issues(withFuzzing, null, null, null, SecurityModel.Origin.OUTSIDE)
                .size(), "outside the scans still holds it: no finding of a scan names it");
    }

    /** Unfolded, a profile lists its components under it; a component not scanned says so. */
    @Test
    void anUnfoldedProfileListsItsComponents() {
        List<SecurityModel.Row> rows = rows(EnumSet.of(Profile.CORE));
        assertEquals(List.of("Core", "vauban", "champollion", "cassini", "Web"),
                rows.subList(0, 5).stream().map(SecurityModel.Row::name).toList());
        assertTrue(rows.getFirst().unfolded());
        SecurityModel.Row vauban = rows.get(1);
        assertEquals(SecurityModel.Kind.UNIT, vauban.kind());
        assertFalse(vauban.scanned());
        assertNull(vauban.lastScan());
        assertEquals("", vauban.coverage());
        SecurityModel.Row cassini = rows.get(3);
        assertTrue(cassini.scanned());
        assertEquals(32, cassini.counts().findings());
    }

    /** The runtime unfolds into the modules scanned or with findings, not the 46 others. */
    @Test
    void theRuntimeUnfoldsIntoItsScannedModules() {
        List<String> names = rows(EnumSet.of(Profile.RUNTIME)).stream()
                .filter(r -> r.kind() == SecurityModel.Kind.UNIT).map(SecurityModel.Row::name).toList();
        assertEquals(7, names.size(), names.toString());
        assertTrue(names.contains("vidocq-runtime-cassini-rest-extension"));
        assertTrue(names.contains("vidocq-runtime-cervantes-jwt-extension-codegen"));
    }

    /** What no scan covered yet, per profile, the empty ones aside. */
    @Test
    void notScannedYet() {
        List<SecurityModel.NotScanned> lists = SecurityModel.notScanned(report);
        assertEquals(List.of(Profile.CORE, Profile.WEB, Profile.MICRO, Profile.RUNTIME),
                lists.stream().map(SecurityModel.NotScanned::profile).toList());
        assertEquals(List.of("vauban"), lists.getFirst().names());
        assertEquals(List.of("peano", "ibarra", "bodoni", "mansart", "noether"), lists.get(1).names());
        assertEquals(46, lists.getLast().names().size());
    }

    /** The issues, open first then by number; filtered by profile, component and state. */
    @Test
    void theIssuesAndTheirFilters() {
        List<SecurityModel.IssueRow> all = SecurityModel.issues(report, null, null, null);
        assertEquals(88 + 101, all.size(), "the issues of the scans, and those found outside them");
        assertEquals(88, SecurityModel.issues(report, null, null, null, SecurityModel.Origin.SCANS).size());
        List<SecurityModel.IssueRow> outside = SecurityModel.issues(report, null, null, null,
                SecurityModel.Origin.OUTSIDE);
        assertEquals(101, outside.size());
        assertTrue(outside.stream().allMatch(i -> i.outside() && i.refs().isEmpty()));
        assertEquals(IssueState.OPEN, all.getFirst().state());
        SecurityModel.IssueRow one = all.stream().filter(i -> i.number() == 1).findFirst().orElseThrow();
        assertEquals("https://codefloe.com/Vidocq/vidocq-security-scans/issues/1", one.url());
        assertEquals(List.of("foy"), one.components());
        assertEquals("HIGH", one.severity());
        assertEquals("20261201-F7, 20261201-F8, 20261201-F10, 20261201-F61, 20261202-F9", one.refs());

        List<SecurityModel.IssueRow> kerckhoffs = SecurityModel.issues(report, Profile.WEB, "kerckhoffs", null);
        assertFalse(kerckhoffs.isEmpty());
        assertTrue(kerckhoffs.stream().allMatch(i -> i.components().contains("kerckhoffs")));
        assertTrue(SecurityModel.issues(report, Profile.CORE, "kerckhoffs", null).isEmpty(),
                "kerckhoffs is not in Core");
        assertTrue(SecurityModel.issues(report, null, null, IssueState.DISMISSED).isEmpty());
        assertTrue(SecurityModel.issues(report, Profile.TRANSPORT, null, IssueState.FIXED).stream()
                .allMatch(i -> i.components().contains("chappe")));
    }

    /** The components of the filter: those with an issue, in the order of the rows, within the profile chosen. */
    @Test
    void theComponentsOfTheFilter() {
        assertEquals(List.of("champollion", "cassini"), SecurityModel.components(report, Profile.CORE));
        assertTrue(SecurityModel.components(report, null).containsAll(List.of("chappe", "foy", "cervantes")));
    }

    /**
     * Each name takes the colour of the worst severity remaining, its reason in the tooltip; a component never scanned
     * stays neutral, without a reason; the total takes the worst of the profiles.
     */
    @Test
    void theColourOfANameAndItsReason() {
        List<SecurityModel.Row> rows = rows(EnumSet.of(Profile.CORE, Profile.WEB));
        SecurityModel.Row core = row(rows, "Core");
        assertEquals(Remaining.REMAINING_MEDIUM, core.remaining());
        assertEquals("11 medium, 26 low remaining", core.remainingText());
        SecurityModel.Row vauban = row(rows, "vauban");
        assertEquals(Remaining.NOT_SCANNED, vauban.remaining());
        assertNull(vauban.remainingText());
        SecurityModel.Row foy = row(rows, "foy");
        assertEquals(Remaining.REMAINING_LOW, foy.remaining());
        assertEquals("13 low remaining", foy.remainingText());
        assertEquals(Remaining.REMAINING_MEDIUM, row(rows, "kerckhoffs").remaining());
        SecurityModel.Row runtime = row(rows, "Runtime");
        assertEquals(Remaining.PARTIAL, runtime.remaining());
        assertEquals("Nothing remaining on what was scanned", runtime.remainingText());
        SecurityModel.Row total = rows.getLast();
        assertEquals(Remaining.REMAINING_MEDIUM, total.remaining());
        assertEquals("14 medium, 64 low remaining", total.remainingText());

        Messages fr = Messages.forLocale(Locale.FRENCH);
        assertEquals("Restent : 11 moyennes, 26 basses",
                SecurityModel.rows(report, Set.of(), LINKS, fr).getFirst().remainingText());
        assertEquals("Restent : 1 critique, 1 haute", SecurityModel.remainingText(Remaining.REMAINING_HIGH,
                new Remainder(1, 1, 0, 0), fr));
    }

    /**
     * A component scanned without a finding is 100 % fixed; one never scanned has no figure, even with a finding of
     * another scan in its folder. Its links go to the report of its latest scan and to its folder as scanned.
     */
    @Test
    void aComponentRowSaysWhatItsScanFound() {
        String micro = "vidocq-components/vidocq-components-microprofile/";
        Finding elsewhere = new Finding("20261213-F1", "LOW", micro + "humboldt/A.java", "title");
        Scan scan = new Scan("CLAUDE-SECURITY-knock-20261213-182317", List.of(elsewhere),
                new ScanRevision(Instant.parse("2026-12-13T18:39:11Z"), "da8d652b3adb", List.of(micro + "knock")));
        SecurityReport one = SecurityReport.of(List.of(scan), List.of(), SecurityFixtures.components(),
                SecurityFixtures.runtimeModules());
        List<SecurityModel.Row> rows = SecurityModel.rows(one, EnumSet.of(Profile.MICRO), LINKS, EN);

        SecurityModel.Row knock = row(rows, "knock");
        assertEquals(100, knock.fixedPercent());
        assertEquals(SCANS + "/src/branch/main/CLAUDE-SECURITY-knock-20261213-182317/CLAUDE-SECURITY-RESULTS.md",
                knock.reportUrl());
        assertEquals(REPO + "/src/commit/da8d652b3adb/" + micro + "knock", knock.codeUrl());
        SecurityModel.Row humboldt = row(rows, "humboldt");
        assertFalse(humboldt.scanned());
        assertNull(humboldt.fixedPercent());
        assertNull(humboldt.reportUrl());
        assertEquals(1, humboldt.counts().findings(), "its counts stay");
    }

    private static SecurityModel.Row web(List<SecurityModel.Row> rows) {
        return row(rows, "Web");
    }

    private static SecurityModel.Row row(List<SecurityModel.Row> rows, String name) {
        return rows.stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void percentAndCoverage() {
        assertEquals("59 %", SecurityModel.percent(59));
        assertEquals("—", SecurityModel.percent(null));
        Messages fr = Messages.forLocale(Locale.FRENCH);
        assertEquals("2 sur 3 (67 %)", SecurityModel.rows(report, Set.of(), LINKS, fr).getFirst().coverage());
    }
}
