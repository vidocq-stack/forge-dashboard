package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.forge.ForgeTask;
import io.vidocq.tools.dashboard.live.MainBuild;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The last build of a default branch, from the recent tasks of its repository: the runs of its head commit on that
 * branch, and among them the longest (a push to main runs the CI and smaller workflows, docs or notifications). A run
 * lasts from the start of its first job to the last update of its jobs, or until now while one of them still runs.
 */
final class MainBuilds {

    private MainBuilds() {
    }

    static Optional<MainBuild> longest(List<ForgeTask> tasks, String branch, String sha, Instant now) {
        Map<Long, List<ForgeTask>> runs = tasks.stream()
                .filter(t -> Objects.equals(branch, t.headBranch()) && Objects.equals(sha, t.headSha()))
                .filter(t -> start(t) != null)
                .collect(Collectors.groupingBy(ForgeTask::runNumber));
        return runs.values().stream().map(MainBuilds::build)
                .max(Comparator.comparing(b -> b.duration(now)));
    }

    private static MainBuild build(List<ForgeTask> jobs) {
        Instant started = jobs.stream().map(MainBuilds::start).min(Comparator.naturalOrder()).orElseThrow();
        if (jobs.stream().anyMatch(ForgeTask::active)) {
            return new MainBuild(started, null);
        }
        Instant stopped = jobs.stream().map(ForgeTask::updated).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(started);
        return new MainBuild(started, stopped);
    }

    private static Instant start(ForgeTask t) {
        return t.started() != null ? t.started() : t.created();
    }
}
