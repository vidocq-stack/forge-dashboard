package io.vidocq.tools.dashboard.roadmap;

import io.vidocq.tools.dashboard.forge.ForgeIssue;
import io.vidocq.tools.dashboard.forge.ForgeMilestone;

import java.time.Instant;
import java.util.List;

/**
 * A version of the roadmap: its milestone, where it stands, how complete it is, when it was released, its row of the
 * release plan ({@code null} for none), its issues done and remaining, and where the sources disagree about it.
 *
 * @param percent closed over all the issues, in whole percent; {@code null} when there are too few to say
 */
public record RoadmapVersion(ForgeMilestone milestone, VersionStatus status, Integer percent, int done, int total,
                             Instant releasedAt, PlanRow plan, List<ForgeIssue> doneIssues,
                             List<ForgeIssue> remainingIssues, List<RoadmapWarning> warnings) {

    public RoadmapVersion {
        doneIssues = List.copyOf(doneIssues);
        remainingIssues = List.copyOf(remainingIssues);
        warnings = List.copyOf(warnings);
    }

    public String title() {
        return milestone.title();
    }
}
