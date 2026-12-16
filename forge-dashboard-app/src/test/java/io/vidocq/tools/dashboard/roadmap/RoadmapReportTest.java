package io.vidocq.tools.dashboard.roadmap;

import io.vidocq.tools.dashboard.forge.ForgeIssue;
import io.vidocq.tools.dashboard.forge.ForgeMilestone;
import io.vidocq.tools.dashboard.forge.ForgeTag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.vidocq.tools.dashboard.roadmap.RoadmapWarning.Kind.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoadmapReportTest {

    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");

    private final List<ForgeMilestone> milestones = new ArrayList<>();
    private final List<ForgeTag> tags = new ArrayList<>();
    private final Map<Integer, List<ForgeIssue>> issues = new HashMap<>();

    private void milestone(int id, String title, String state, String due, int closed, int open) {
        milestones.add(new ForgeMilestone(id, title, state, open, closed, due == null ? null : Instant.parse(due),
                ""));
        List<ForgeIssue> list = new ArrayList<>();
        for (int i = 0; i < closed; i++) {
            list.add(new ForgeIssue(id * 100 + i, "done " + i, "closed", List.of(), "", "u"));
        }
        for (int i = 0; i < open; i++) {
            list.add(new ForgeIssue(id * 100 + closed + i, "todo " + i, "open", List.of(), "", "u"));
        }
        issues.put(id, list);
    }

    private RoadmapReport report(List<PlanRow> plan) {
        return RoadmapReport.of(milestones, tags, plan, issues, NOW);
    }

    private static List<RoadmapWarning.Kind> kinds(List<RoadmapWarning> warnings) {
        return warnings.stream().map(RoadmapWarning::kind).toList();
    }

    @Test
    void aVersionWithATagIsReleasedAtTheDateOfTheTag() {
        milestone(1, "0.5.0", "closed", null, 22, 0);
        tags.add(new ForgeTag("v0.5.0", Instant.parse("2026-12-01T09:00:00Z")));

        RoadmapReport report = report(null);

        assertEquals(1, report.released().size());
        RoadmapVersion v = report.released().getFirst();
        assertEquals(VersionStatus.RELEASED, v.status());
        assertEquals(Instant.parse("2026-12-01T09:00:00Z"), v.releasedAt());
        assertEquals(22, v.done());
        assertEquals(22, v.total());
        assertEquals(100, v.percent());
        assertTrue(report.upcoming().isEmpty());
        assertTrue(report.warnings().isEmpty());
    }

    @Test
    void thePercentIsTheClosedShareAndEmptyBelowFiveIssues() {
        milestone(1, "1.0.0-RC1", "open", "2027-01-15T00:00:00Z", 12, 0 + 4);
        milestone(2, "0.6.0", "open", null, 2, 2);
        milestone(3, "1.3.0", "open", "2028-01-31T00:00:00Z", 0, 1);

        RoadmapReport report = report(null);

        Map<String, RoadmapVersion> byTitle = new HashMap<>();
        report.upcoming().forEach(v -> byTitle.put(v.title(), v));
        assertEquals(75, byTitle.get("1.0.0-RC1").percent());
        assertEquals(VersionStatus.IN_PROGRESS, byTitle.get("1.0.0-RC1").status());
        assertNull(byTitle.get("0.6.0").percent());
        assertEquals(2, byTitle.get("0.6.0").done());
        assertEquals(4, byTitle.get("0.6.0").total());
        assertEquals(VersionStatus.PLANNED, byTitle.get("1.3.0").status());
        assertEquals(List.of(2, 3), byTitle.get("0.6.0").remainingIssues().stream()
                .map(i -> i.number() - 200).toList());
    }

    @Test
    void everyIssueClosedButNoTagIsComplete() {
        milestone(1, "0.6.0", "open", null, 6, 0);
        assertEquals(VersionStatus.COMPLETE, report(null).upcoming().getFirst().status());
    }

    /** By version number, not by date: a release candidate comes before its release, whatever the due dates say. */
    @Test
    void theUpcomingAscendingByVersion_theReleasedDescending() {
        milestone(1, "1.1.0", "open", "2027-04-30T00:00:00Z", 0, 3);
        milestone(2, "1.0.0", "open", "2027-06-30T00:00:00Z", 0, 3);
        milestone(3, "1.0.0-RC1", "open", "2027-01-15T00:00:00Z", 0, 3);
        milestone(4, "1.0.x", "open", "2027-03-31T00:00:00Z", 0, 3);
        milestone(5, "0.6.0", "open", null, 0, 3);
        milestone(6, "0.10.0", "open", null, 0, 3);
        milestone(7, "0.4.0", "closed", null, 5, 0);
        milestone(8, "0.5.0", "closed", null, 5, 0);
        milestone(9, "0.4.0-RC1", "closed", null, 5, 0);
        milestone(10, "0.4.0-RC2", "closed", null, 5, 0);
        for (String t : List.of("0.4.0", "0.5.0", "0.4.0-RC1", "0.4.0-RC2")) {
            tags.add(new ForgeTag("v" + t, null));
        }

        RoadmapReport report = report(null);

        assertEquals(List.of("0.6.0", "0.10.0", "1.0.0-RC1", "1.0.0", "1.0.x", "1.1.0"),
                report.upcoming().stream().map(RoadmapVersion::title).toList());
        assertEquals(List.of("0.5.0", "0.4.0", "0.4.0-RC2", "0.4.0-RC1"),
                report.released().stream().map(RoadmapVersion::title).toList());
    }

    @Test
    void theBacklogIsNotAVersion() {
        milestone(1, "Backlog", "open", null, 1, 5);
        RoadmapReport report = report(null);
        assertTrue(report.upcoming().isEmpty());
        assertTrue(report.released().isEmpty());
        assertTrue(report.warnings().isEmpty());
    }

    @Test
    void aTagWithTheMilestoneStillOpenIsAWarning() {
        milestone(7, "0.5.0", "open", null, 22, 0);
        tags.add(new ForgeTag("v0.5.0", Instant.parse("2026-12-01T00:00:00Z")));

        RoadmapReport report = report(null);

        assertEquals(List.of(RELEASED_MILESTONE_OPEN), kinds(report.warnings()));
        RoadmapWarning w = report.warnings().getFirst();
        assertEquals("0.5.0", w.version());
        assertEquals(7, w.milestoneId());
        assertEquals(report.warnings(), report.released().getFirst().warnings());
    }

    @Test
    void aTagWithOpenIssuesIsAWarning() {
        milestone(1, "0.4.0", "closed", null, 20, 2);
        tags.add(new ForgeTag("v0.4.0", Instant.parse("2026-11-24T00:00:00Z")));
        RoadmapReport report = report(null);
        assertEquals(List.of(RELEASED_WITH_OPEN_ISSUES), kinds(report.warnings()));
        assertEquals("2", report.warnings().getFirst().detail());
    }

    @Test
    void aClosedMilestoneWithoutTagIsAWarning_exceptForAReleaseCandidate() {
        milestone(1, "0.4.1", "closed", "2026-12-31T00:00:00Z", 15, 0);
        milestone(2, "0.4.0-RC3", "closed", null, 3, 0);
        RoadmapReport report = report(null);
        assertEquals(List.of(CLOSED_NOT_RELEASED), kinds(report.warnings()));
        assertEquals("0.4.1", report.warnings().getFirst().version());
    }

    @Test
    void aClosedMilestoneWithoutTagAndOpenIssuesIsAWarning() {
        milestone(1, "0.4.1", "closed", null, 15, 3);
        assertEquals(List.of(CLOSED_NOT_RELEASED, CLOSED_WITH_OPEN_ISSUES), kinds(report(null).warnings()));
    }

    @Test
    void anOpenMilestonePastItsDueDateWithOpenIssuesIsOverdue() {
        milestone(1, "0.7.0", "open", "2026-12-01T00:00:00Z", 2, 3);
        milestone(2, "0.8.0", "open", "2026-12-01T00:00:00Z", 5, 0);
        milestone(3, "0.9.0", "open", "2027-01-01T00:00:00Z", 2, 3);

        RoadmapReport report = report(null);

        assertEquals(List.of(OVERDUE), kinds(report.warnings()));
        assertEquals("0.7.0", report.warnings().getFirst().version());
        assertEquals("2026-12-01", report.warnings().getFirst().detail());
    }

    @Test
    void thePlanIsComparedWithTheMilestonesAndTags() {
        milestone(1, "0.5.0", "closed", null, 5, 0);
        milestone(2, "0.6.0", "open", null, 1, 5);
        milestone(3, "0.7.0", "open", null, 1, 5);
        milestone(4, "0.8.0", "open", null, 1, 5);
        tags.add(new ForgeTag("v0.5.0", Instant.parse("2026-12-01T00:00:00Z")));
        List<PlanRow> plan = List.of(
                new PlanRow("0.5.0", "x", "Q4"),                     // released, the plan does not say so
                new PlanRow("0.6.0", "x", "released on 2026-12-20"), // the plan says released, no tag
                new PlanRow("0.8.0", "x", "Q2 2027"),                // fine
                new PlanRow("2.0.0", "x", "2029"));                  // no milestone

        RoadmapReport report = report(plan);

        assertEquals(List.of(PLAN_NOT_MARKED_RELEASED, PLAN_SAYS_RELEASED, NOT_IN_PLAN, PLAN_WITHOUT_MILESTONE),
                kinds(report.warnings()));
        assertEquals("0.7.0", report.warnings().get(2).version());
        RoadmapWarning orphan = report.warnings().get(3);
        assertEquals("2.0.0", orphan.version());
        assertEquals(0, orphan.milestoneId());
        assertEquals("x", report.upcoming().stream().filter(v -> v.title().equals("0.8.0")).findFirst()
                .orElseThrow().plan().content());
    }

    @Test
    void withoutPlanTheMilestonesAreNotComparedWithIt() {
        milestone(1, "0.6.0", "open", null, 1, 5);
        assertTrue(report(null).warnings().isEmpty());
    }

    @Test
    void aVersionNamedWithAVPrefixInTheTagStillMatches() {
        milestone(1, "0.5.0", "closed", null, 5, 0);
        tags.add(new ForgeTag("0.5.0", null));
        RoadmapReport report = report(null);
        assertEquals(1, report.released().size());
        assertNull(report.released().getFirst().releasedAt());
    }
}
