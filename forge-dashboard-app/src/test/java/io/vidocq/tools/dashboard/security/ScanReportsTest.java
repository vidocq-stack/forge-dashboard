package io.vidocq.tools.dashboard.security;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The files of a scan folder, read as {@code status.py} reads them. */
class ScanReportsTest {

    /** The monorepo merged the folders of the Jakarta EE runtime extensions (core, web) into one on 2026-12-31. */
    private static final String EXTENSIONS = "vidocq-runtime/vidocq-runtime-extensions/";
    private static final String OLD_CORE = EXTENSIONS + "vidocq-runtime-extensions-jakartaee-core/";
    private static final String OLD_WEB = EXTENSIONS + "vidocq-runtime-extensions-jakartaee-web/";
    private static final String NOW = EXTENSIONS + "vidocq-runtime-extensions-jakartaee/";

    @Test
    void aScanScopeUsesTheCurrentFolderOfARenamedRuntimeGroup() {
        ScanRevision revision = ScanRevision.parse("{\"scope\": [\"" + OLD_CORE + "vidocq-runtime-cassini-rest-extension\","
                + " \"" + OLD_WEB + "vidocq-runtime-foy-servlet-extension/\", \"" + EXTENSIONS
                + "vidocq-runtime-extensions-microprofile/x\"]}").orElseThrow();
        assertEquals(List.of(NOW + "vidocq-runtime-cassini-rest-extension", NOW + "vidocq-runtime-foy-servlet-extension",
                EXTENSIONS + "vidocq-runtime-extensions-microprofile/x"), revision.scope());
        assertTrue(revision.covers(NOW + "vidocq-runtime-foy-servlet-extension"));
    }

    @Test
    void aFindingFileUsesTheCurrentFolderOfARenamedRuntimeGroup() {
        List<Finding> found = ScanReports.findings("20261223", "{\"id\": \"F1\", \"severity\": \"high\", \"file\": \""
                + OLD_WEB + "vidocq-runtime-foy-servlet-extension/src/A.java\", \"title\": \"t\"}", false);
        assertEquals(NOW + "vidocq-runtime-foy-servlet-extension/src/A.java", found.getFirst().file());
    }

    /** CLAUDE-SECURITY-<modules>-<date>-<time>: the date is the second-to-last part, whatever the modules. */
    @Test
    void theDateIsTheSecondToLastPart() {
        assertEquals("20261201", ScanReports.date("CLAUDE-SECURITY-chappe-champollion-foy-20261201-200637"));
        assertEquals("20261203", ScanReports.date("CLAUDE-SECURITY-cassini-20261203-124738"));
        assertEquals(Instant.parse("2026-12-03T12:47:38Z"),
                ScanReports.timestamp("CLAUDE-SECURITY-cassini-20261203-124738"));
        assertNull(ScanReports.timestamp("CLAUDE-SECURITY-odd"));
    }

    @Test
    void aScanFolderStartsWithThePrefix() {
        assertTrue(ScanReports.isScanFolder("CLAUDE-SECURITY-cassini-20261203-124738"));
        assertFalse(ScanReports.isScanFolder("README.md"));
        assertFalse(ScanReports.isScanFolder("claude-security-x"));
    }

    /** The triage when the folder has one, else the scan's results. */
    @Test
    void theTriageWinsOverTheResults() {
        assertEquals(Optional.of(ScanReports.TRIAGE), ScanReports.findingsFile(List.of("CLAUDE-SECURITY-RESULTS.jsonl",
                "FINDINGS-TRIAGE.jsonl", "FINDINGS-TRIAGE.md")));
        assertEquals(Optional.of(ScanReports.RESULTS), ScanReports.findingsFile(List.of("CLAUDE-SECURITY-RESULTS.md",
                "CLAUDE-SECURITY-RESULTS.jsonl")));
        assertEquals(Optional.empty(), ScanReports.findingsFile(List.of("README.md")));
        assertEquals(Optional.of("CLAUDE-SECURITY-REVISION-6af4348fd3e4.json"),
                ScanReports.revisionFile(List.of("CLAUDE-SECURITY-RESULTS.jsonl",
                        "CLAUDE-SECURITY-REVISION-6af4348fd3e4.json")));
        assertEquals(Optional.empty(), ScanReports.revisionFile(List.of("CLAUDE-SECURITY-RESULTS.jsonl")));
    }

    /** Ref « <date>-<id> », severity in upper case, blank lines skipped; in a triage, the valid verdicts only. */
    @Test
    void findingsOfAJsonl() {
        String jsonl = """
                {"id": "F1", "title": "One", "file": "a/b.java", "severity": "high", "verdict": "valid", "votes": [{"x": 1}]}

                {"id": "F2", "title": "Two", "file": "a/c.java", "severity": "LOW", "verdict": "not validated"}
                """;
        assertEquals(List.of(new Finding("20261202-F1", "HIGH", "a/b.java", "One")),
                ScanReports.findings("20261202", jsonl, true));
        assertEquals(List.of(new Finding("20261202-F1", "HIGH", "a/b.java", "One"),
                new Finding("20261202-F2", "LOW", "a/c.java", "Two")), ScanReports.findings("20261202", jsonl, false));
    }

    @Test
    void theRevisionGivesDateCommitAndScope() {
        ScanRevision revision = ScanRevision.parse(SecurityFixtures.read(
                "CLAUDE-SECURITY-cassini-20261203-124738/CLAUDE-SECURITY-REVISION-6af4348fd3e4.json")).orElseThrow();
        assertEquals(Instant.parse("2026-12-04T06:12:25Z"), revision.generatedAt());
        assertEquals("6af4348fd3e483c41f9fddd2d309028ff37544d3", revision.commit());
        assertEquals(4, revision.scope().size());
        assertTrue(revision.covers("vidocq-components/vidocq-components-jakartaee/vidocq-components-jakartaee-core/cassini"));
        assertFalse(revision.covers("vidocq-components/vidocq-components-jakartaee/vidocq-components-jakartaee-core/vauban"));
    }

    /** Equal, under or above: a scope of a sub-module, or of a whole family, covers the component. */
    @Test
    void aScopeCoversItsFolderWhatIsUnderAndWhatIsAbove() {
        ScanRevision revision = new ScanRevision(null, "c", List.of("a/chappe/chappe-http", "b"));
        assertTrue(revision.covers("a/chappe"));
        assertTrue(revision.covers("a/chappe/chappe-http"));
        assertTrue(revision.covers("b/foy"));
        assertFalse(revision.covers("a/chappe-other"));
        assertFalse(revision.covers("bb"));
    }

    /** A triage revision has no scope: it covers nothing. An unreadable one is none. */
    @Test
    void aTriageRevisionCoversNothing() {
        ScanRevision triage = ScanRevision.parse(SecurityFixtures.read(
                "CLAUDE-SECURITY-chappe-champollion-foy-20261202-111211/CLAUDE-SECURITY-REVISION-23592d53e1ec.json"))
                .orElseThrow();
        assertEquals(List.of(), triage.scope());
        assertNull(triage.generatedAt());
        assertFalse(triage.covers("vidocq-components/vidocq-components-transport/chappe"));
        assertEquals(Optional.empty(), ScanRevision.parse("not json"));
    }
}
