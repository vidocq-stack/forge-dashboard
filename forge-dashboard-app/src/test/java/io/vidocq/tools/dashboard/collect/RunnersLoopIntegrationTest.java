package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.forge.FakeForgeApi;
import io.vidocq.tools.dashboard.forge.ForgeJob;
import io.vidocq.tools.dashboard.forge.ForgeUnavailableException;
import io.vidocq.tools.dashboard.forge.RateLimitedException;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.JobView;
import io.vidocq.tools.dashboard.live.LiveState;
import io.vidocq.tools.dashboard.live.RunnerView;
import io.vidocq.tools.dashboard.store.JobExecution;
import io.vidocq.tools.dashboard.store.JobExecutionRepository;
import io.vidocq.tools.dashboard.store.QueueSampleRepository;
import io.vidocq.tools.dashboard.store.RunnerRowRepository;
import io.vidocq.tools.dashboard.store.RunnerStatusChangeRepository;
import io.vidocq.tools.dashboard.store.StatsQueries;
import io.vidocq.tools.dashboard.testing.DashboardTest;
import io.vidocq.tools.dashboard.testing.InProcessApp;
import io.vidocq.tools.dashboard.testing.TestClock;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static io.vidocq.tools.dashboard.collect.ForgeFixtures.finished;
import static io.vidocq.tools.dashboard.collect.ForgeFixtures.job;
import static io.vidocq.tools.dashboard.collect.ForgeFixtures.logHead;
import static io.vidocq.tools.dashboard.collect.ForgeFixtures.run;
import static io.vidocq.tools.dashboard.collect.ForgeFixtures.runner;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The runners loop against a fake CodeFloe and the PostgreSQL of the dev services. */
@DashboardTest
class RunnersLoopIntegrationTest {

    private static final String ORG = "Vidocq";
    private static final String U = "f924a289-a095-41cb-aebb-326899bb485b";
    private static final Instant T0 = Instant.parse("2026-11-14T12:00:00Z");
    private static final Instant HEAD_AT = Instant.parse("2026-11-14T11:59:50.506107Z");

    private static JobExecutionRepository jobs;
    private static RunnerRowRepository runners;
    private static RunnerStatusChangeRepository changes;
    private static QueueSampleRepository queue;
    private static StatsQueries stats;

    private FakeForgeApi forge;
    private LiveState live;
    private TestClock clock;

    @BeforeAll
    static void startApplication() {
        jobs = InProcessApp.bean(JobExecutionRepository.class);
        runners = InProcessApp.bean(RunnerRowRepository.class);
        changes = InProcessApp.bean(RunnerStatusChangeRepository.class);
        queue = InProcessApp.bean(QueueSampleRepository.class);
        stats = InProcessApp.bean(StatsQueries.class);
    }

    @BeforeEach
    void reset() {
        InProcessApp.truncate("runner", "runner_status_change", "job_execution", "queue_sample");
        forge = new FakeForgeApi();
        live = new LiveState(new ChangeBus());
        clock = new TestClock(T0);
        forge.runners.put(ORG, List.of(runner(1219, U, "active")));
        forge.runs.put(86_414L, run("pull_request", "#298"));
    }

    private RunnersLoop loop() {
        return new RunnersLoop(forge, jobs, runners, changes, queue, stats, live, clock);
    }

    private void running(ForgeJob... active) {
        forge.activeJobs.put(ORG, List.of(active));
    }

    @Test
    void newRunningJobIsRecordedWithItsRunner() {
        ForgeJob j = job(175_790, "running");
        running(j);
        forge.logHeads.put(j.id(), logHead(HEAD_AT, U, 175_790));

        loop().tick(ORG);

        JobExecution e = jobs.findById(175_790L).orElseThrow();
        assertEquals(1219L, e.getRunnerId());
        assertEquals(HEAD_AT, e.getStartedAt());
        assertEquals(298, e.getPrNumber());
        assertEquals("vidocq", e.getRepo());
        assertNull(e.getStoppedAt());
    }

    @Test
    void missingLogHeadIsRetriedNextTick() {
        ForgeJob j = job(175_790, "running");
        running(j);
        RunnersLoop loop = loop();

        loop.tick(ORG);
        assertNull(jobs.findById(175_790L).orElseThrow().getRunnerId());
        assertEquals(T0, jobs.findById(175_790L).orElseThrow().getStartedAt());

        forge.logHeads.put(j.id(), logHead(HEAD_AT, U, 175_790));
        clock.advance(Duration.ofSeconds(15));
        loop.tick(ORG);

        assertEquals(1219L, jobs.findById(175_790L).orElseThrow().getRunnerId());
        assertEquals(HEAD_AT, jobs.findById(175_790L).orElseThrow().getStartedAt());
    }

    @Test
    void unreadableLogHeadDoesNotFailThePassAndIsRetried() {
        ForgeJob broken = job(1, 86_414, 175_790, "running", "vidocq");
        ForgeJob fine = job(2, 86_414, 175_791, "running", "vidocq");
        running(broken, fine);
        forge.logHeads.put(fine.id(), logHead(HEAD_AT, U, 175_791));
        forge.failNext("getJobLogHead",
                new ForgeUnavailableException("CodeFloe answered 500 for log of job 1", null));
        RunnersLoop loop = loop();

        loop.tick(ORG);
        assertNull(jobs.findById(175_790L).orElseThrow().getRunnerId());
        assertEquals(1219L, jobs.findById(175_791L).orElseThrow().getRunnerId());

        forge.logHeads.put(broken.id(), logHead(HEAD_AT, U, 175_790));
        clock.advance(Duration.ofSeconds(15));
        loop.tick(ORG);
        assertEquals(1219L, jobs.findById(175_790L).orElseThrow().getRunnerId());
    }

    @Test
    void rateLimitOnLogHeadStillStopsThePass() {
        running(job(175_790, "running"));
        forge.failNext("getJobLogHead", new RateLimitedException(Duration.ofSeconds(60)));
        assertThrows(RateLimitedException.class, () -> loop().tick(ORG));
    }

    @Test
    void runIsFetchedOncePerRun() {
        running(job(1, 86_414, 175_790, "running", "vidocq"), job(2, 86_414, 175_791, "running", "vidocq"));
        RunnersLoop loop = loop();
        loop.tick(ORG);
        loop.tick(ORG);
        assertEquals(1, forge.calls.get("getRun"));
    }

    @Test
    void openExecutionsAreReconciledAfterRestart() {
        ForgeJob j = job(175_790, "running");
        running(j);
        forge.logHeads.put(j.id(), logHead(HEAD_AT, U, 175_790));
        loop().tick(ORG);

        Instant stopped = T0.plusSeconds(40);
        forge.jobs.put(j.id(), finished(j, HEAD_AT, stopped, "success"));
        running();
        clock.advance(Duration.ofMinutes(1));
        loop().tick(ORG);   // a new instance: nothing in memory

        JobExecution e = jobs.findById(175_790L).orElseThrow();
        assertEquals(stopped, e.getStoppedAt());
        assertEquals("success", e.getStatus());
        assertEquals(0, jobs.findByOrgAndStoppedAtNull(ORG).size());
    }

    @Test
    void vanishedJobWithoutDetailIsClosedNow() {
        ForgeJob j = job(175_790, "running");
        running(j);
        loop().tick(ORG);
        running();
        clock.advance(Duration.ofSeconds(15));
        loop().tick(ORG);   // getJob: not found

        assertEquals(T0.plusSeconds(15), jobs.findById(175_790L).orElseThrow().getStoppedAt());
    }

    /** A restart while CodeFloe is down: the runners stored by the last pass, not an empty screen. */
    @Test
    void restartShowsTheStoredRunnersBeforeAnyPass() {
        forge.runners.put(ORG, List.of(runner(1219, U, "active")));
        loop().tick(ORG);
        live = new LiveState(new ChangeBus());   // restarted: nothing in memory

        loop().restore(ORG);

        assertEquals(List.of("active"), live.snapshot(ORG).runners().stream().map(RunnerView::status).toList());
    }

    /** CodeFloe answers 500 on some jobs: that one job must not freeze the runners of the whole organisation. */
    @Test
    void vanishedJobWithUnavailableDetailIsClosedAndThePassGoesOn() {
        ForgeJob j = job(175_790, "running");
        running(j);
        loop().tick(ORG);
        running();
        clock.advance(Duration.ofSeconds(15));
        forge.failNext("getJob", new io.vidocq.tools.dashboard.forge.ForgeUnavailableException("500 on job", null));

        loop().tick(ORG);

        JobExecution e = jobs.findById(175_790L).orElseThrow();
        assertEquals(T0.plusSeconds(15), e.getStoppedAt());
        assertEquals("unknown", e.getStatus());
        assertEquals(T0.plusSeconds(15), live.snapshot(ORG).updatedAt());
    }

    @Test
    void runnerStatusChangeIsRecordedOnce() {
        forge.runners.put(ORG, List.of(runner(1219, U, "idle")));
        RunnersLoop loop = loop();
        loop.tick(ORG);
        long first = changes.findAll().count();

        forge.runners.put(ORG, List.of(runner(1219, U, "active")));
        loop.tick(ORG);
        assertEquals(first + 1, changes.findAll().count());

        loop.tick(ORG);
        assertEquals(first + 1, changes.findAll().count());
        assertEquals("active", runners.findById(1219L).orElseThrow().getLastStatus());
    }

    @Test
    void liveSnapshotGroupsRunningJobsPerRunner() {
        ForgeJob a = job(1, 86_414, 175_790, "running", "vidocq");
        ForgeJob b = job(2, 86_414, 175_791, "running", "vauban");
        ForgeJob w = job(3, 86_414, 0, "waiting", "vauban");
        running(a, b, w);
        forge.logHeads.put(a.id(), logHead(HEAD_AT, U, 175_790));
        forge.logHeads.put(b.id(), logHead(HEAD_AT, U, 175_791));

        loop().tick(ORG);

        RunnerView view = live.snapshot(ORG).runners().getFirst();
        assertEquals(2, view.running().size());
        assertEquals("runner-1219", view.running().getFirst().runnerName());
        assertEquals(2, view.capacity());   // observed: both at once
        assertEquals(1, live.snapshot(ORG).waiting().size());
        assertEquals(T0, live.snapshot(ORG).updatedAt());
    }

    /** A running job carries its usual duration, the median of its last successes; a job never seen has none. */
    @Test
    void runningJobsCarryTheirUsualDuration() {
        long[] seconds = {240, 300, 360};
        for (int i = 0; i < seconds.length; i++) {
            jobs.save(succeeded(170_000 + i, "vidocq", seconds[i], T0.minus(Duration.ofHours(i + 1))));
        }
        ForgeJob a = job(1, 86_414, 175_790, "running", "vidocq");
        ForgeJob b = job(2, 86_414, 175_791, "running", "vauban");
        running(a, b);
        forge.logHeads.put(a.id(), logHead(HEAD_AT, U, 175_790));
        forge.logHeads.put(b.id(), logHead(HEAD_AT, U, 175_791));

        loop().tick(ORG);

        List<JobView> held = live.snapshot(ORG).runners().getFirst().running();
        assertEquals(Duration.ofMinutes(5), held.stream().filter(j -> j.repo().equals("vidocq")).findFirst()
                .orElseThrow().usual());
        assertNull(held.stream().filter(j -> j.repo().equals("vauban")).findFirst().orElseThrow().usual());
    }

    /**
     * The same job takes 5 min on the runner it runs on and 20 on another: it is measured against its own runner's
     * history (5 min), not against the median of both (12 min 30 s).
     */
    @Test
    void aRunningJobIsMeasuredAgainstItsOwnRunnersHistory() {
        for (int i = 0; i < 3; i++) {
            var mine = succeeded(171_000 + i, "vidocq", 300, T0.minus(Duration.ofHours(i + 1)));
            mine.setRunnerId(1219L);
            jobs.save(mine);
            var slow = succeeded(172_000 + i, "vidocq", 1_200, T0.minus(Duration.ofHours(i + 1)));
            slow.setRunnerId(77L);
            jobs.save(slow);
        }
        ForgeJob a = job(1, 86_414, 175_790, "running", "vidocq");
        running(a);
        forge.logHeads.put(a.id(), logHead(HEAD_AT, U, 175_790));

        loop().tick(ORG);

        assertEquals(Duration.ofMinutes(5), live.snapshot(ORG).runners().getFirst().running().getFirst().usual());
    }

    private static JobExecution succeeded(long taskId, String repo, long seconds, Instant stoppedAt) {
        var e = new JobExecution();
        e.setTaskId(taskId);
        e.setJobId(taskId + 10_000);
        e.setRunId(86_000L);
        e.setOrg(ORG);
        e.setRepo(repo);
        e.setJobName("build");
        e.setStatus("success");
        e.setStartedAt(stoppedAt.minusSeconds(seconds));
        e.setStoppedAt(stoppedAt);
        return e;
    }

    @Test
    void queueIsSampledOncePerMinuteWithItsMaximum() {
        running(job(3, 86_414, 0, "waiting", "vauban"));
        RunnersLoop loop = loop();
        loop.tick(ORG);
        running(job(3, 86_414, 0, "waiting", "vauban"), job(4, 86_414, 0, "waiting", "vauban"));
        clock.advance(Duration.ofSeconds(15));
        loop.tick(ORG);
        running();
        clock.advance(Duration.ofSeconds(15));
        loop.tick(ORG);

        var samples = queue.findAll().toList();
        assertEquals(1, samples.size());
        assertEquals(2, samples.getFirst().getWaiting());
        assertEquals(T0, samples.getFirst().getMinute());
    }
}
