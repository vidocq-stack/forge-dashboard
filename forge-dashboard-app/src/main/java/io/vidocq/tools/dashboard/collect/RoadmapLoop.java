package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.forge.ForgeApi;
import io.vidocq.tools.dashboard.forge.ForgeIssue;
import io.vidocq.tools.dashboard.forge.ForgeMilestone;
import io.vidocq.tools.dashboard.forge.ForgeNotFoundException;
import io.vidocq.tools.dashboard.forge.ForgeTag;
import io.vidocq.tools.dashboard.live.RoadmapSnapshot;
import io.vidocq.tools.dashboard.live.RoadmapState;
import io.vidocq.tools.dashboard.roadmap.PlanRow;
import io.vidocq.tools.dashboard.roadmap.RoadmapPlan;
import io.vidocq.tools.dashboard.roadmap.RoadmapReport;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The roadmap loop (10 min): the milestones, the tags and the release plan of the roadmap file of one repository
 * ({@code DASHBOARD_ROADMAP_REPO}), and the issues of each milestone. The issues of a milestone are read again only
 * when its counts or its state changed. In memory only: the first pass after a start reads everything.
 * <p>
 * A repository the token cannot read (a 404) makes the tab say so, and the pass succeeds. A missing or unreadable
 * roadmap file only means that the release plan is not compared. Any other failure fails the pass and keeps the last
 * report.
 */
@ApplicationScoped
public class RoadmapLoop {

    static final String BRANCH = "main";

    private final ForgeApi forge;
    private final RoadmapState state;
    private final Clock clock;

    @Inject
    @ConfigProperty(name = "DASHBOARD_ROADMAP_REPO", defaultValue = "Vidocq/vidocq")
    String repository;

    @Inject
    @ConfigProperty(name = "DASHBOARD_ROADMAP_FILE", defaultValue = "vidocq-runtime/ROADMAP.md")
    String roadmapFile;

    /** Touched by the loop's own thread only. */
    private final Map<Integer, Seen> seen = new HashMap<>();

    /** The issues of a milestone, read when it had these counts and this state. */
    private record Seen(String state, int open, int closed, List<ForgeIssue> issues) {
    }

    @Inject
    public RoadmapLoop(ForgeApi forge, RoadmapState state, Clock clock) {
        this.forge = forge;
        this.state = state;
        this.clock = clock;
    }

    /** For the tests: the repository and the file given. */
    RoadmapLoop(ForgeApi forge, RoadmapState state, Clock clock, String repository, String roadmapFile) {
        this(forge, state, clock);
        this.repository = repository;
        this.roadmapFile = roadmapFile;
    }

    public synchronized void tick() {
        int slash = repository == null ? -1 : repository.indexOf('/');
        if (slash <= 0 || slash == repository.length() - 1) {
            throw new IllegalStateException("A repository is « owner/name », not « " + repository + " »");
        }
        String owner = repository.substring(0, slash);
        String repo = repository.substring(slash + 1);
        List<ForgeMilestone> milestones;
        try {
            milestones = forge.listMilestones(owner, repo);
        } catch (ForgeNotFoundException hidden) {
            state.set(RoadmapSnapshot.noAccess(repository, clock.instant()));
            return;
        }
        List<ForgeTag> tags = forge.listTags(owner, repo);
        Map<Integer, List<ForgeIssue>> issues = new HashMap<>();
        for (ForgeMilestone m : milestones) {
            issues.put(m.id(), issuesOf(owner, repo, m));
        }
        seen.keySet().retainAll(issues.keySet());
        List<PlanRow> plan = plan(owner, repo);
        RoadmapReport report = RoadmapReport.of(milestones, tags, plan, issues, clock.instant());
        state.set(RoadmapSnapshot.ready(repository, report, clock.instant()));
    }

    private List<ForgeIssue> issuesOf(String owner, String repo, ForgeMilestone m) {
        Seen before = seen.get(m.id());
        if (before != null && before.state().equals(m.state()) && before.open() == m.openIssues()
                && before.closed() == m.closedIssues()) {
            return before.issues();
        }
        List<ForgeIssue> read = forge.listMilestoneIssues(owner, repo, m.id());
        seen.put(m.id(), new Seen(m.state(), m.openIssues(), m.closedIssues(), read));
        return read;
    }

    /** The rows of the release plan; {@code null} when the file is missing, so that nothing is compared. */
    private List<PlanRow> plan(String owner, String repo) {
        try {
            Optional<String> text = forge.readFile(owner, repo, BRANCH, roadmapFile);
            return text.map(RoadmapPlan::parse).filter(rows -> !rows.isEmpty()).orElse(null);
        } catch (ForgeNotFoundException absent) {
            return null;
        }
    }
}
