package io.vidocq.tools.dashboard.ui.model;

import io.vidocq.tools.dashboard.forge.ForgeMilestone;
import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.roadmap.RoadmapVersion;
import io.vidocq.tools.dashboard.roadmap.RoadmapWarning;
import io.vidocq.tools.dashboard.roadmap.VersionStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RoadmapModelTest {

    private static RoadmapVersion version(Integer percent, int done, int total, Instant due, Instant released) {
        return new RoadmapVersion(new ForgeMilestone(1, "0.6.0", "open", total - done, done, due, ""),
                released == null ? VersionStatus.IN_PROGRESS : VersionStatus.RELEASED, percent, done, total, released,
                null, List.of(), List.of(), List.of());
    }

    @Test
    void thePercentIsWholeOrADash() {
        assertEquals("75 %", RoadmapModel.percent(version(75, 3, 4, null, null)));
        assertEquals("—", RoadmapModel.percent(version(null, 1, 2, null, null)));
    }

    @Test
    void theCountsAreDoneOverTotal() {
        assertEquals("3/4", RoadmapModel.counts(version(75, 3, 4, null, null)));
    }

    @Test
    void theDateIsTheReleaseThenTheDueDateThenADash() {
        Instant released = Instant.parse("2026-12-01T23:30:00Z");
        Instant due = Instant.parse("2027-01-15T00:00:00Z");
        assertEquals("2026-12-01", RoadmapModel.date(version(100, 4, 4, due, released)));
        assertEquals("2027-01-15", RoadmapModel.date(version(50, 2, 4, due, null)));
        assertEquals("—", RoadmapModel.date(version(50, 2, 4, null, null)));
    }

    @Test
    void aWarningSaysWhatToFix() {
        Messages m = Messages.forLocale(Locale.ENGLISH);
        assertEquals("0.5.0 is released (its tag exists) but its milestone is still open: close it.",
                RoadmapModel.warning(new RoadmapWarning(RoadmapWarning.Kind.RELEASED_MILESTONE_OPEN, "0.5.0", 7, ""), m));
        assertEquals("0.7.0 is past its due date (2026-12-01) with open issues: close them, move them or change the date.",
                RoadmapModel.warning(new RoadmapWarning(RoadmapWarning.Kind.OVERDUE, "0.7.0", 7, "2026-12-01"), m));
    }
}
