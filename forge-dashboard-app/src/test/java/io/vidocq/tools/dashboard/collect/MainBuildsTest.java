package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.forge.ForgeTask;
import io.vidocq.tools.dashboard.forge.cyrano.ForgejoJson;
import io.vidocq.tools.dashboard.live.MainBuild;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The last build of main: the longest workflow run of its head commit. */
class MainBuildsTest {

    private static final Instant NOW = Instant.parse("2026-12-05T20:00:00Z");
    private static final Instant T0 = Instant.parse("2026-12-05T19:00:00Z");

    private static ForgeTask task(long run, String name, String branch, String sha, String status, long startMin,
                                  long endMin) {
        return new ForgeTask(run * 10, name, branch, sha, run, "push", status, name + ".yml",
                T0.plus(Duration.ofMinutes(startMin)), T0.plus(Duration.ofMinutes(startMin)),
                T0.plus(Duration.ofMinutes(endMin)));
    }

    /** On CodeFloe: main's push runs the CI and smaller workflows; a PR run of the same commit is not main's. */
    @Test
    void theLongestRunOfMainsHeadCommit() {
        var tasks = ForgejoJson.toTasks(read("tasks.json"));

        MainBuild build = MainBuilds.longest(tasks, "main", "c23400c2fd10ab83499fded5bd6d1d8ba566a39d", NOW)
                .orElseThrow();

        assertEquals(Instant.parse("2026-12-05T19:37:02Z"), build.started());
        assertEquals(Instant.parse("2026-12-05T19:40:55Z"), build.stopped());
        assertEquals(Duration.ofSeconds(233), build.duration(NOW));
        assertFalse(build.running());
    }

    /** A run of several jobs lasts from its first start to its last update. */
    @Test
    void aRunSpansItsJobs() {
        var tasks = List.of(task(7, "build", "main", "abc", "success", 0, 6),
                task(7, "sonar", "main", "abc", "success", 6, 9), task(8, "docs", "main", "abc", "success", 0, 1));

        MainBuild build = MainBuilds.longest(tasks, "main", "abc", NOW).orElseThrow();

        assertEquals(Duration.ofMinutes(9), build.duration(NOW));
    }

    /** A run with a job still running or waiting runs: how long so far. */
    @Test
    void aRunningRunCountsUntilNow() {
        var tasks = List.of(task(7, "build", "main", "abc", "success", 0, 6),
                task(7, "sonar", "main", "abc", "running", 6, 9));

        MainBuild build = MainBuilds.longest(tasks, "main", "abc", NOW).orElseThrow();

        assertTrue(build.running());
        assertNull(build.stopped());
        assertEquals(Duration.ofMinutes(60), build.duration(NOW));
    }

    @Test
    void noRunOfMainsHeadNoBuild() {
        var tasks = List.of(task(7, "build", "main", "old", "success", 0, 6),
                task(8, "build", "feat/x", "abc", "success", 0, 6));

        assertEquals(Optional.empty(), MainBuilds.longest(tasks, "main", "abc", NOW));
    }

    private static String read(String name) {
        try (var in = MainBuildsTest.class.getResourceAsStream("/fixtures/forgejo/" + name)) {
            return new String(Objects.requireNonNull(in, name).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
