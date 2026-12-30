package io.vidocq.tools.dashboard.ui.model;

import io.vidocq.tools.dashboard.domain.FuzzRun;
import io.vidocq.tools.dashboard.domain.LongRun;
import io.vidocq.tools.dashboard.i18n.Messages;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LongTestsModelTest {

    private static final Messages EN = Messages.forLocale(Locale.ENGLISH);
    private static final Instant START = Instant.parse("2026-12-27T18:22:28Z");

    @Test
    void aSoakShowsItsDateRunTimeVerdictAndHeadline() {
        LongRun run = new LongRun("soak", "release-12h", "d0b3d04331a7ee", START, START.plusSeconds(43_200),
                LongRun.Verdict.PASSED, "macuntu", "38.1 M requests", List.of(), null);

        assertEquals(List.of("2026-12-27 18:22 UTC", "release-12h", "12 h", "d0b3d04331", "passed", "38.1 M requests"),
                LongTestsModel.cells(run, EN));
    }

    /** A file written before the end has no finish: the run time is a dash, not a made-up figure. */
    @Test
    void aRunWithoutFinishHasADashForItsRunTime() {
        LongRun run = new LongRun("bench", "web", "abcdef0123", START, null, LongRun.Verdict.INFO, null, "", List.of(),
                null);

        assertEquals(List.of("2026-12-27 18:22 UTC", "web", "—", "abcdef0123", "info", ""),
                LongTestsModel.cells(run, EN));
    }

    @Test
    void aFuzzRunShowsItsStatusAndRunTime() {
        assertEquals(List.of("2026-12-27 18:22 UTC", "1 h 12 min", "abcdef0123", "success"),
                LongTestsModel.fuzzCells(new FuzzRun("abcdef0123456", START, START.plusSeconds(4320), "success", null),
                        EN));
        assertEquals(List.of("2026-12-27 18:22 UTC", "—", "—", "running"),
                LongTestsModel.fuzzCells(new FuzzRun(null, START, null, "running", null), EN));
    }

    @Test
    void runTimesAreShortAndHumanScaled() {
        assertEquals("45 s", LongTestsModel.runTime(START, START.plusSeconds(45)));
        assertEquals("5 min", LongTestsModel.runTime(START, START.plusSeconds(300)));
        assertEquals("1 h 05 min", LongTestsModel.runTime(START, START.plusSeconds(3900)));
        assertEquals("24 h", LongTestsModel.runTime(START, START.plusSeconds(86_400)));
        assertEquals("—", LongTestsModel.runTime(START, null));
    }
}
