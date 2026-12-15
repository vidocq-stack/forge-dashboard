package io.vidocq.tools.dashboard.roadmap;

import io.vidocq.tools.dashboard.forge.ForgeIssue;
import io.vidocq.tools.dashboard.forge.ForgeMilestone;
import io.vidocq.tools.dashboard.forge.ForgeTag;
import io.vidocq.tools.dashboard.roadmap.RoadmapWarning.Kind;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The roadmap: the versions not released yet (the nearest first), those released (the latest first), and every
 * disagreement between the sources (milestones, tags, release plan).
 */
public record RoadmapReport(List<RoadmapVersion> upcoming, List<RoadmapVersion> released,
                            List<RoadmapWarning> warnings) {

    /** Below this many issues a percentage says nothing. */
    static final int MIN_ISSUES_FOR_PERCENT = 5;
    private static final String BACKLOG = "Backlog";

    public RoadmapReport {
        upcoming = List.copyOf(upcoming);
        released = List.copyOf(released);
        warnings = List.copyOf(warnings);
    }

    /**
     * @param plan   the rows of the release plan; {@code null} when it could not be read, so that nothing is compared
     * @param issues the issues of each milestone, by its id
     */
    public static RoadmapReport of(List<ForgeMilestone> milestones, List<ForgeTag> tags, List<PlanRow> plan,
                                   Map<Integer, List<ForgeIssue>> issues, Instant now) {
        List<RoadmapVersion> upcoming = new ArrayList<>();
        List<RoadmapVersion> released = new ArrayList<>();
        List<RoadmapWarning> warnings = new ArrayList<>();
        Set<String> titles = new HashSet<>();
        for (ForgeMilestone m : milestones) {
            if (BACKLOG.equalsIgnoreCase(m.title())) {
                continue;
            }
            titles.add(m.title());
            RoadmapVersion v = version(m, tags, plan, issues.getOrDefault(m.id(), List.of()), now);
            warnings.addAll(v.warnings());
            (v.status() == VersionStatus.RELEASED ? released : upcoming).add(v);
        }
        if (plan != null) {
            plan.stream().filter(row -> !titles.contains(row.version())).forEach(row -> warnings
                    .add(new RoadmapWarning(Kind.PLAN_WITHOUT_MILESTONE, row.version(), 0, "")));
        }
        upcoming.sort(Comparator.comparing((RoadmapVersion v) -> v.milestone().dueOn(),
                Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(RoadmapVersion::title));
        released.sort(Comparator.comparing(RoadmapVersion::releasedAt,
                Comparator.nullsLast(Comparator.<Instant>reverseOrder())).thenComparing(RoadmapVersion::title,
                Comparator.reverseOrder()));
        return new RoadmapReport(upcoming, released, warnings);
    }

    private static RoadmapVersion version(ForgeMilestone m, List<ForgeTag> tags, List<PlanRow> plan,
                                          List<ForgeIssue> issues, Instant now) {
        String title = m.title();
        ForgeTag tag = tags.stream().filter(t -> t.name().equals(title) || t.name().equals("v" + title))
                .findFirst().orElse(null);
        PlanRow row = plan == null ? null : plan.stream().filter(r -> r.version().equals(title)).findFirst()
                .orElse(null);
        List<ForgeIssue> done = issues.stream().filter(i -> "closed".equals(i.state())).toList();
        List<ForgeIssue> remaining = issues.stream().filter(i -> !"closed".equals(i.state())).toList();
        int total = issues.size();
        VersionStatus status = tag != null ? VersionStatus.RELEASED
                : total > 0 && remaining.isEmpty() ? VersionStatus.COMPLETE
                : !done.isEmpty() ? VersionStatus.IN_PROGRESS : VersionStatus.PLANNED;
        Integer percent = total >= MIN_ISSUES_FOR_PERCENT ? done.size() * 100 / total : null;

        List<RoadmapWarning> warnings = new ArrayList<>();
        boolean releaseCandidate = title.contains("-RC");
        if (tag != null) {
            if (!m.closed()) {
                warnings.add(warning(Kind.RELEASED_MILESTONE_OPEN, m, ""));
            }
            if (!remaining.isEmpty()) {
                warnings.add(warning(Kind.RELEASED_WITH_OPEN_ISSUES, m, Integer.toString(remaining.size())));
            }
        } else {
            if (m.closed() && !releaseCandidate) {
                warnings.add(warning(Kind.CLOSED_NOT_RELEASED, m, ""));
            }
            if (m.closed() && !remaining.isEmpty()) {
                warnings.add(warning(Kind.CLOSED_WITH_OPEN_ISSUES, m, Integer.toString(remaining.size())));
            }
            if (!m.closed() && m.dueOn() != null && m.dueOn().isBefore(now) && !remaining.isEmpty()) {
                warnings.add(warning(Kind.OVERDUE, m, m.dueOn().atZone(ZoneOffset.UTC).toLocalDate().toString()));
            }
        }
        if (plan != null) {
            if (row == null) {
                warnings.add(warning(Kind.NOT_IN_PLAN, m, ""));
            } else {
                boolean says = row.estimate().toLowerCase(java.util.Locale.ROOT).contains("released");
                if (says && tag == null) {
                    warnings.add(warning(Kind.PLAN_SAYS_RELEASED, m, ""));
                } else if (!says && tag != null) {
                    warnings.add(warning(Kind.PLAN_NOT_MARKED_RELEASED, m, row.estimate()));
                }
            }
        }
        return new RoadmapVersion(m, status, percent, done.size(), total, tag == null ? null : tag.committedAt(), row,
                done, remaining, warnings);
    }

    private static RoadmapWarning warning(Kind kind, ForgeMilestone m, String detail) {
        return new RoadmapWarning(kind, m.title(), m.id(), detail);
    }
}
