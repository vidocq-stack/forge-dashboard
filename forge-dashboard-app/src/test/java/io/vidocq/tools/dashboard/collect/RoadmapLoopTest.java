package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.forge.FakeForgeApi;
import io.vidocq.tools.dashboard.forge.ForgeIssue;
import io.vidocq.tools.dashboard.forge.ForgeMilestone;
import io.vidocq.tools.dashboard.forge.ForgeTag;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.RoadmapSnapshot;
import io.vidocq.tools.dashboard.live.RoadmapState;
import io.vidocq.tools.dashboard.testing.TestClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoadmapLoopTest {

    private static final Instant T0 = Instant.parse("2026-12-15T10:00:00Z");
    private static final String REPO = "Vidocq/vidocq";
    private static final String FILE = "vidocq-runtime/ROADMAP.md";
    private static final String PLAN = """
            | Version | Content | Estimate |
            |---|---|---|
            | **0.5.0 — more** | Things | released on 2026-12-01 |
            """;

    private FakeForgeApi forge;
    private RoadmapState state;
    private RoadmapLoop loop;

    @BeforeEach
    void setUp() {
        forge = new FakeForgeApi();
        forge.milestones.put(REPO, List.of(
                new ForgeMilestone(10, "0.5.0", "open", 0, 2, null, ""),
                new ForgeMilestone(11, "0.6.0", "open", 1, 1, null, "")));
        forge.tags.put(REPO, List.of(new ForgeTag("v0.5.0", Instant.parse("2026-12-01T00:00:00Z"))));
        forge.milestoneIssues.put(REPO + "#10", List.of(issue(1, "closed"), issue(2, "closed")));
        forge.milestoneIssues.put(REPO + "#11", List.of(issue(3, "closed"), issue(4, "open")));
        forge.files.put(REPO + "@main:" + FILE, PLAN);
        state = new RoadmapState(new ChangeBus());
        loop = new RoadmapLoop(forge, state, new TestClock(T0), REPO, FILE);
    }

    private static ForgeIssue issue(int number, String st) {
        return new ForgeIssue(number, "t" + number, st, List.of(), "", "u");
    }

    @Test
    void waitingUntilTheFirstPass() {
        assertEquals(RoadmapSnapshot.Status.WAITING, state.snapshot().status());
    }

    @Test
    void aPassBuildsTheReportWithThePlan() {
        loop.tick();

        RoadmapSnapshot s = state.snapshot();
        assertEquals(RoadmapSnapshot.Status.READY, s.status());
        assertEquals(REPO, s.repo());
        assertEquals(List.of("0.6.0"), s.report().upcoming().stream().map(v -> v.title()).toList());
        assertEquals(List.of("0.5.0"), s.report().released().stream().map(v -> v.title()).toList());
        assertEquals("Things", s.report().released().getFirst().plan().content());
        // the milestone 0.5.0 is open though released
        assertEquals(1, s.report().warnings().stream()
                .filter(w -> w.kind() == io.vidocq.tools.dashboard.roadmap.RoadmapWarning.Kind.RELEASED_MILESTONE_OPEN)
                .count());
    }

    @Test
    void theIssuesOfAMilestoneAreReadAgainOnlyWhenItsCountsChange() {
        loop.tick();
        assertEquals(2, forge.calls.get("listMilestoneIssues"));

        loop.tick();
        assertEquals(2, forge.calls.get("listMilestoneIssues"), "nothing changed");

        forge.milestones.put(REPO, List.of(
                new ForgeMilestone(10, "0.5.0", "open", 0, 2, null, ""),
                new ForgeMilestone(11, "0.6.0", "open", 0, 2, null, "")));
        forge.milestoneIssues.put(REPO + "#11", List.of(issue(3, "closed"), issue(4, "closed")));
        loop.tick();
        assertEquals(3, forge.calls.get("listMilestoneIssues"));
        assertEquals(2, state.snapshot().report().upcoming().getFirst().done());
    }

    @Test
    void aRepositoryTheTokenCannotReadIsSaidSo() {
        forge.milestones.remove(REPO);
        loop.tick();
        assertEquals(RoadmapSnapshot.Status.NO_ACCESS, state.snapshot().status());
        assertEquals(REPO, state.snapshot().repo());
    }

    @Test
    void aMissingRoadmapFileOnlyMeansNoComparisonWithThePlan() {
        forge.files.clear();
        loop.tick();
        assertEquals(RoadmapSnapshot.Status.READY, state.snapshot().status());
        assertTrue(state.snapshot().report().released().getFirst().plan() == null);
        assertEquals(1, state.snapshot().report().warnings().size());
    }

    @Test
    void anotherFailureFailsThePassAndKeepsTheLastReport() {
        loop.tick();
        RoadmapSnapshot before = state.snapshot();
        forge.failNext("listTags", new io.vidocq.tools.dashboard.forge.ForgeUnavailableException("down", null));

        assertThrows(io.vidocq.tools.dashboard.forge.ForgeUnavailableException.class, loop::tick);

        assertEquals(before, state.snapshot());
    }

    @Test
    void aBadRepositoryNameIsRefused() {
        RoadmapLoop bad = new RoadmapLoop(forge, state, new TestClock(T0), "vidocq", FILE);
        assertThrows(IllegalStateException.class, bad::tick);
    }
}
