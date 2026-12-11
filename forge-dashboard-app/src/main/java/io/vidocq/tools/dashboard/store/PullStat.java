package io.vidocq.tools.dashboard.store;

import java.time.Duration;

/**
 * The pull requests of a repository ({@code repo} null: of all of them) closed over a period: how many were merged,
 * how many given up, the spread of the time from opening to merge, the median number of CI runs of a merged one, and
 * the median wait from its last job to the merge. The runs and the wait are null when no merged one had a job.
 */
public record PullStat(String repo, long merged, long closed, Duration min, Duration median, Duration mean,
                       Duration p90, Duration max, Double ciRuns, Duration waitAfterCi) {
}
