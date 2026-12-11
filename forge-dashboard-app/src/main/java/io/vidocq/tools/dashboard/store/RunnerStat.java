package io.vidocq.tools.dashboard.store;

import java.time.Duration;

/**
 * The finished jobs of a runner over a period, for one job name or for all ({@code job} null): how many ran, how many
 * failed or were cancelled, and the spread of their durations. The durations come from the successes and failures
 * only, and are null when the runner had none.
 */
public record RunnerStat(String runner, String job, long jobs, long failures, long cancelled, Duration min,
                         Duration median, Duration mean, Duration p90, Duration max) {
}
