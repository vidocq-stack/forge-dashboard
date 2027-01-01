package io.vidocq.tools.dashboard.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The result file of a soak or a bench, written by the session that ran it and read from a public repository: what is
 * missing or malformed is refused, and what is too long or not a web link is cut or dropped.
 */
class LongRunsTest {

    private static final String SOAK = """
            {"kind": "soak", "name": "release-12h", "commit": "d0b3d04331a7",
             "startedAt": "2026-12-27T18:22:28Z", "finishedAt": "2026-12-28T06:22:00Z",
             "verdict": "passed", "host": "macuntu",
             "headline": "38.1 M requests, 0 errors, RSS +6 MiB",
             "figures": [{"label": "Requests", "text": "38,148,112"},
                         {"label": "p99", "value": 2.84, "unit": "ms", "deltaPct": -1.5}],
             "report": "https://codefloe.com/Vidocq/vidocq/src/branch/main/BENCH.md#soak"}""";

    @Test
    void aStatedVersionIsKeptWhenItLooksLikeOne() {
        assertEquals("0.6.0-SNAPSHOT",
                LongRuns.parse(SOAK.replace("\"host\"", "\"version\": \"0.6.0-SNAPSHOT\", \"host\""), "soak")
                        .orElseThrow().version());
        assertNull(LongRuns.parse(SOAK.replace("\"host\"", "\"version\": \"<b>x</b>\", \"host\""), "soak")
                .orElseThrow().version());
        assertNull(LongRuns.parse(SOAK, "soak").orElseThrow().version());
    }

    @Test
    void aResultFileIsRead() {
        LongRun run = LongRuns.parse(SOAK, "soak").orElseThrow();

        assertEquals("release-12h", run.name());
        assertEquals("d0b3d04331a7", run.commit());
        assertEquals(Instant.parse("2026-12-27T18:22:28Z"), run.startedAt());
        assertEquals(Instant.parse("2026-12-28T06:22:00Z"), run.finishedAt());
        assertEquals(LongRun.Verdict.PASSED, run.verdict());
        assertEquals("macuntu", run.host());
        assertEquals("38.1 M requests, 0 errors, RSS +6 MiB", run.headline());
        assertEquals("https://codefloe.com/Vidocq/vidocq/src/branch/main/BENCH.md#soak", run.report());
    }

    /** The text shown is the file's own, or else the number and its unit. */
    @Test
    void aFigureShowsItsTextOrItsNumberAndUnit() {
        List<LongRun.Figure> figures = LongRuns.parse(SOAK, "soak").orElseThrow().figures();

        assertEquals(2, figures.size());
        assertEquals(new LongRun.Figure("Requests", "38,148,112", null), figures.get(0));
        assertEquals(new LongRun.Figure("p99", "2.84 ms", -1.5, 2.84, "ms"), figures.get(1));
    }

    /** A file in the folder of the soaks that says it is a bench is somebody's mistake: it is not shown. */
    @Test
    void aFileOfAnotherKindIsRefused() {
        assertEquals(Optional.empty(), LongRuns.parse(SOAK, "bench"));
    }

    @Test
    void whatIsMissingOrMalformedIsRefused() {
        assertEquals(Optional.empty(), LongRuns.parse("not json", "soak"));
        assertEquals(Optional.empty(), LongRuns.parse("[]", "soak"));
        assertEquals(Optional.empty(), LongRuns.parse(SOAK.replace("\"commit\": \"d0b3d04331a7\",", ""), "soak"),
                "no commit");
        assertEquals(Optional.empty(), LongRuns.parse(SOAK.replace("d0b3d04331a7", "main"), "soak"),
                "a commit is hexadecimal, 7 characters at least");
        assertEquals(Optional.empty(), LongRuns.parse(SOAK.replace("2026-12-27T18:22:28Z", "yesterday"), "soak"));
        assertEquals(Optional.empty(), LongRuns.parse(SOAK.replace("\"passed\"", "\"great\""), "soak"));
    }

    /** The finish and the optional fields may be missing: a run read while it is still being written. */
    @Test
    void theOptionalFieldsMayBeMissing() {
        LongRun run = LongRuns.parse("""
                {"kind": "bench", "name": "web", "commit": "abcdef0123",
                 "startedAt": "2026-12-27T18:22:28Z", "verdict": "info"}""", "bench").orElseThrow();

        assertNull(run.finishedAt());
        assertNull(run.host());
        assertNull(run.report());
        assertEquals("", run.headline());
        assertTrue(run.figures().isEmpty());
    }

    /** The file is in a public repository, the dashboard behind a login: a line is cut, a link must be http(s). */
    @Test
    void longTextIsCutAndOnlyWebLinksAreKept() {
        String longLine = "x".repeat(300);
        String figures = "[" + "{\"label\": \"a\", \"text\": \"1\"},".repeat(9) + "{\"label\": \"b\", \"text\": \"2\"}]";
        LongRun run = LongRuns.parse(SOAK.replace("38.1 M requests, 0 errors, RSS +6 MiB", longLine)
                .replaceFirst("(?s)\"figures\": \\[.*?\\]\\s*,\\s*\"report\"", "\"figures\": " + figures + ", \"report\"")
                .replace("https://codefloe.com", "javascript:alert(1)//"), "soak").orElseThrow();

        assertEquals(120, run.headline().length());
        assertEquals(6, run.figures().size());
        assertNull(run.report(), "a link that is not http or https is dropped");
    }
}
