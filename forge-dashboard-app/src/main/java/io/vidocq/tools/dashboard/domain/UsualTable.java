package io.vidocq.tools.dashboard.domain;

import java.time.Duration;
import java.util.Map;

/**
 * The usual durations of an org's jobs: per runner first, since the same job takes several times longer on a slow
 * runner, and per job (all runners) for a runner with too few runs of it to have its own.
 */
public record UsualTable(Map<JobKey, Duration> perJob, Map<JobRunnerKey, Duration> perRunner) {

    public UsualTable {
        perJob = Map.copyOf(perJob);
        perRunner = Map.copyOf(perRunner);
    }

    /** The usual duration of {@code jobName} of {@code repo} on {@code runnerId} (null: unknown); null when none. */
    public Duration of(String repo, String jobName, Long runnerId) {
        Duration onRunner = runnerId == null ? null : perRunner.get(new JobRunnerKey(repo, jobName, runnerId));
        return onRunner != null ? onRunner : perJob.get(new JobKey(repo, jobName));
    }
}
