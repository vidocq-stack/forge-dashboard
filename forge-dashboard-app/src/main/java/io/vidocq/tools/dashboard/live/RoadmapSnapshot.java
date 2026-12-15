package io.vidocq.tools.dashboard.live;

import io.vidocq.tools.dashboard.roadmap.RoadmapReport;

import java.time.Instant;

/**
 * What the roadmap tab shows, immutable: replaced as a whole by the roadmap loop.
 *
 * @param repo   the repository whose milestones are read, « owner/name »; {@code null} before the first pass
 * @param report the last report computed; {@code null} until the first one, and while the token has no access
 * @param readAt when the last pass ended
 */
public record RoadmapSnapshot(Status status, String repo, RoadmapReport report, Instant readAt) {

    public enum Status {
        /** No pass ended yet. */
        WAITING,
        /** The token cannot read the repository. */
        NO_ACCESS,
        READY
    }

    public static final RoadmapSnapshot WAITING = new RoadmapSnapshot(Status.WAITING, null, null, null);

    public static RoadmapSnapshot noAccess(String repo, Instant at) {
        return new RoadmapSnapshot(Status.NO_ACCESS, repo, null, at);
    }

    public static RoadmapSnapshot ready(String repo, RoadmapReport report, Instant at) {
        return new RoadmapSnapshot(Status.READY, repo, report, at);
    }
}
