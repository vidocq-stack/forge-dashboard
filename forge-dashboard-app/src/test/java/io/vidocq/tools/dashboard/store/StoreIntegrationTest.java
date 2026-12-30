package io.vidocq.tools.dashboard.store;

import io.vidocq.tools.dashboard.domain.CommitKind;
import io.vidocq.tools.dashboard.domain.Interval;
import io.vidocq.tools.dashboard.domain.JobKey;
import io.vidocq.tools.dashboard.domain.JobRunnerKey;
import io.vidocq.tools.dashboard.domain.StatusSpan;
import io.vidocq.tools.dashboard.testing.DashboardTest;
import io.vidocq.tools.dashboard.testing.InProcessApp;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The schema, the repositories and the aggregate queries, against the PostgreSQL of the dev services. */
@DashboardTest
class StoreIntegrationTest {

    private static TrackedOrgRepository orgs;
    private static JobExecutionRepository jobs;
    private static CommitStatRepository commits;
    private static QueueSampleRepository queue;
    private static PrStatRepository pulls;
    private static RunnerStatusChangeRepository changes;
    private static StatsQueries stats;
    private static RunnerRowRepository runners;

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    @BeforeAll
    static void startApplication() {
        orgs = InProcessApp.bean(TrackedOrgRepository.class);
        jobs = InProcessApp.bean(JobExecutionRepository.class);
        commits = InProcessApp.bean(CommitStatRepository.class);
        queue = InProcessApp.bean(QueueSampleRepository.class);
        pulls = InProcessApp.bean(PrStatRepository.class);
        changes = InProcessApp.bean(RunnerStatusChangeRepository.class);
        stats = InProcessApp.bean(StatsQueries.class);
        runners = InProcessApp.bean(RunnerRowRepository.class);
    }

    @BeforeEach
    void emptyTables() {
        InProcessApp.truncate("tracked_org", "job_execution", "commit_stat", "queue_sample", "pr_stat",
                "runner_status_change", "runner");
    }

    @Test
    void orgsAreSavedAndListedInOrder() {
        orgs.save(new TrackedOrg("VidocqTools", 1, true));
        orgs.save(new TrackedOrg("Archived", 2, false));
        orgs.save(new TrackedOrg("Vidocq", 0, true));

        assertEquals(List.of("Vidocq", "VidocqTools"),
                orgs.findByActiveTrueOrderByPositionAsc().stream().map(TrackedOrg::getName).toList());
        assertTrue(orgs.findByName("Vidocq").orElseThrow().getId() > 0);
    }

    @Test
    void jobExecutionUpsertByTaskId() {
        jobs.save(job(175_790, "Vidocq", now.minus(Duration.ofMinutes(5)), null));
        jobs.save(job(175_790, "Vidocq", now.minus(Duration.ofMinutes(5)), now));

        assertEquals(1, jobs.findAll().count());
        assertEquals(now, jobs.findById(175_790L).orElseThrow().getStoppedAt());
    }

    @Test
    void openExecutionsAreListed() {
        jobs.save(job(1, "Vidocq", now.minus(Duration.ofMinutes(9)), null));
        jobs.save(job(2, "Vidocq", now.minus(Duration.ofMinutes(8)), null));
        jobs.save(job(3, "Vidocq", now.minus(Duration.ofMinutes(7)), now));
        jobs.save(job(4, "VidocqTools", now.minus(Duration.ofMinutes(6)), null));

        assertEquals(2, jobs.findByOrgAndStoppedAtNull("Vidocq").size());
    }

    @Test
    void committerAggregatesGroupByHumanAndAgents() {
        Instant twoDaysAgo = now.minus(Duration.ofDays(2));
        commits.save(commit("a1", twoDaysAgo, CommitKind.HUMAN, "yblazart", "Claude Opus", 10, 2));
        commits.save(commit("a2", twoDaysAgo, CommitKind.HUMAN, "yblazart", "Claude Opus", 5, 1));
        commits.save(commit("a3", twoDaysAgo, CommitKind.HUMAN, "yblazart", null, 1, 1));
        commits.save(commit("a4", twoDaysAgo, CommitKind.BOT, null, null, 100, 0));
        commits.save(commit("old", now.minus(Duration.ofDays(60)), CommitKind.HUMAN, "yblazart", null, 1, 1));

        var rows = stats.committerAggregates(Optional.empty(), now.minus(Duration.ofDays(30)));

        assertEquals(3, rows.size());
        var opus = rows.stream()
                .filter(r -> "yblazart".equals(r.humanKey()) && "Claude Opus".equals(r.agentFamilies()))
                .findFirst().orElseThrow();
        assertEquals(2, opus.commits());
        assertEquals(15, opus.additions());
        assertEquals(3, opus.deletions());
        assertEquals(CommitKind.HUMAN, opus.kind());
        assertEquals(1, rows.stream().filter(r -> r.kind() == CommitKind.BOT).count());
        assertEquals(0, stats.committerAggregates(Optional.of("VidocqTools"), now.minus(Duration.ofDays(30))).size());
    }

    @Test
    void botCommitsAreKeyedByTheirAuthor() {
        Instant twoDaysAgo = now.minus(Duration.ofDays(2));
        commits.save(commit("b1", twoDaysAgo, CommitKind.BOT, null, null, 1, 0));
        CommitStat copilot = commit("b2", twoDaysAgo, CommitKind.BOT, null, null, 1, 0);
        copilot.setAuthorName("Copilot");
        commits.save(copilot);

        var bots = stats.committerAggregates(Optional.empty(), now.minus(Duration.ofDays(30))).stream()
                .filter(r -> r.kind() == CommitKind.BOT).map(CommitterAggregate::humanKey).sorted().toList();

        assertEquals(java.util.List.of("Copilot", "Vidocq Bot"), bots);
    }

    @Test
    void recentCommitsOfAHumanNewestFirst() {
        commits.save(commit("r1", now.minus(Duration.ofDays(3)), CommitKind.HUMAN, "yblazart", null, 1, 1));
        commits.save(commit("r2", now.minus(Duration.ofDays(1)), CommitKind.HUMAN, "yblazart", "Claude Opus", 1, 1));
        commits.save(commit("r3", now.minus(Duration.ofDays(1)), CommitKind.HUMAN, "someone", null, 1, 1));
        commits.save(commit("r4", now.minus(Duration.ofDays(40)), CommitKind.HUMAN, "yblazart", null, 1, 1));

        var recent = commits.findByHumanKeyAndAuthoredAtGreaterThanOrderByAuthoredAtDesc("yblazart",
                now.minus(Duration.ofDays(30)));

        assertEquals(java.util.List.of("r2", "r1"), recent.stream().map(CommitStat::getSha).toList());
    }

    /** A job's usual duration: the median of its last 10 successes; failures, running jobs and other orgs aside. */
    @Test
    void usualDurationsAreTheMedianOfTheLastTenSuccesses() {
        long task = 500;
        // the two oldest successes, very long, fall outside the last ten
        for (int i = 0; i < 2; i++) {
            jobs.save(ran(task++, "Vidocq", "build", "success", 3_000, 60 - i));
        }
        // the last ten: five of 60 s, five of 120 s
        for (int i = 0; i < 10; i++) {
            jobs.save(ran(task++, "Vidocq", "build", "success", i % 2 == 0 ? 60 : 120, 40 - i));
        }
        jobs.save(ran(task++, "Vidocq", "build", "failure", 5_000, 1));
        jobs.save(job(task++, "Vidocq", now.minus(Duration.ofHours(2)), null));
        // two successes only: no usual duration yet
        jobs.save(ran(task++, "Vidocq", "lint", "success", 30, 5));
        jobs.save(ran(task++, "Vidocq", "lint", "success", 30, 4));
        for (int i = 0; i < 3; i++) {
            jobs.save(ran(task++, "VidocqTools", "build", "success", 600, 10 + i));
        }
        // older than 30 days: outside the window
        for (int i = 0; i < 3; i++) {
            jobs.save(ran(task++, "Vidocq", "deploy", "success", 45, 31L * 24 * 60 + i));
        }

        assertEquals(Map.of(new JobKey("vauban", "build"), Duration.ofSeconds(90)), stats.usualDurations("Vidocq", now));
    }

    /**
     * The same median, kept per runner: a slow runner and a fast one do not share one usual duration. Three
     * successes at least on a runner, as for a job; another runner's runs never count.
     */
    @Test
    void usualDurationsPerRunnerAreTheMedianOfEachRunnersLastSuccesses() {
        long task = 900;
        for (int i = 0; i < 3; i++) {
            JobExecution fast = ran(task++, "Vidocq", "build", "success", 60, 30 - i);
            fast.setRunnerId(7L);
            jobs.save(fast);
            JobExecution slow = ran(task++, "Vidocq", "build", "success", 600, 30 - i);
            slow.setRunnerId(8L);
            jobs.save(slow);
        }
        // two runs only on a third runner: no usual duration for it
        for (int i = 0; i < 2; i++) {
            JobExecution few = ran(task++, "Vidocq", "build", "success", 5, 10 + i);
            few.setRunnerId(9L);
            jobs.save(few);
        }

        assertEquals(Map.of(new JobRunnerKey("vauban", "build", 7L), Duration.ofSeconds(60),
                new JobRunnerKey("vauban", "build", 8L), Duration.ofSeconds(600)),
                stats.usualDurationsPerRunner("Vidocq", now));
    }

    private JobExecution ran(long taskId, String org, String jobName, String status, long seconds,
                             long endedMinutesAgo) {
        Instant stopped = now.minus(Duration.ofMinutes(endedMinutesAgo));
        JobExecution j = job(taskId, org, stopped.minusSeconds(seconds), stopped);
        j.setJobName(jobName);
        j.setStatus(status);
        return j;
    }

    /**
     * Per runner, over a period: every finished job counts, skipped ones aside; the durations come from the successes
     * and failures only (a cancelled or unknown job stopped at a random point). A runner the table no longer knows
     * keeps its id.
     */
    @Test
    void runnerStatsCountJobsAndSpreadTheirDurations() {
        runners.save(runner(7, "Montreuil01"));
        long task = 700;
        for (int seconds : new int[] {60, 120, 180, 240, 300}) {
            jobs.save(ran(task++, "Vidocq", "build", "success", seconds, 60));
        }
        jobs.save(ran(task++, "Vidocq", "build", "failure", 600, 60));
        jobs.save(ran(task++, "Vidocq", "build", "cancelled", 5_000, 60));
        jobs.save(ran(task++, "Vidocq", "build", "unknown", 1, 60));
        jobs.save(ran(task++, "Vidocq", "build", "skipped", 0, 60));
        // still running, before the period, in another org, without a runner: not counted
        jobs.save(job(task++, "Vidocq", now.minus(Duration.ofMinutes(5)), null));
        jobs.save(ran(task++, "Vidocq", "build", "success", 9_000, 8L * 24 * 60));
        jobs.save(ran(task++, "VidocqTools", "build", "success", 9_000, 60));
        JobExecution unresolved = ran(task++, "Vidocq", "build", "success", 9_000, 60);
        unresolved.setRunnerId(null);
        jobs.save(unresolved);
        JobExecution gone = ran(task++, "Vidocq", "lint", "success", 30, 60);
        gone.setRunnerId(42L);
        jobs.save(gone);

        List<RunnerStat> perRunner = stats.runnerStats("Vidocq", now.minus(Duration.ofDays(7)), false);

        assertEquals(List.of(
                new RunnerStat("#42", null, 1, 0, 0, Duration.ofSeconds(30), Duration.ofSeconds(30),
                        Duration.ofSeconds(30), Duration.ofSeconds(30), Duration.ofSeconds(30)),
                new RunnerStat("Montreuil01", null, 8, 1, 1, Duration.ofSeconds(60), Duration.ofSeconds(210),
                        Duration.ofSeconds(250), Duration.ofSeconds(450), Duration.ofSeconds(600))),
                perRunner);
    }

    /** Per job name and runner, the same figures; sorted by job, then runner. */
    @Test
    void runnerStatsPerJob() {
        runners.save(runner(7, "Montreuil01"));
        runners.save(runner(8, "Lima"));
        jobs.save(ran(800, "Vidocq", "build", "success", 100, 60));
        JobExecution onLima = ran(801, "Vidocq", "build", "success", 300, 60);
        onLima.setRunnerId(8L);
        jobs.save(onLima);
        jobs.save(ran(802, "Vidocq", "sonar", "failure", 50, 60));

        List<RunnerStat> perJob = stats.runnerStats("Vidocq", now.minus(Duration.ofDays(7)), true);

        assertEquals(List.of(
                new RunnerStat("Lima", "build", 1, 0, 0, Duration.ofSeconds(300), Duration.ofSeconds(300),
                        Duration.ofSeconds(300), Duration.ofSeconds(300), Duration.ofSeconds(300)),
                new RunnerStat("Montreuil01", "build", 1, 0, 0, Duration.ofSeconds(100), Duration.ofSeconds(100),
                        Duration.ofSeconds(100), Duration.ofSeconds(100), Duration.ofSeconds(100)),
                new RunnerStat("Montreuil01", "sonar", 1, 1, 0, Duration.ofSeconds(50), Duration.ofSeconds(50),
                        Duration.ofSeconds(50), Duration.ofSeconds(50), Duration.ofSeconds(50))),
                perJob);
    }

    private static RunnerRow runner(long id, String name) {
        var r = new RunnerRow();
        r.setId(id);
        r.setOrg("Vidocq");
        r.setUuid("uuid-" + id);
        r.setName(name);
        r.setLastStatus("idle");
        return r;
    }

    @Test
    void jobIntervalsAreClippedToWindowByCaller() {
        Instant from = now.minus(Duration.ofHours(6));
        jobs.save(job(10, "Vidocq", from.minus(Duration.ofHours(1)), from.plus(Duration.ofMinutes(10))));
        jobs.save(job(11, "Vidocq", from.minus(Duration.ofHours(3)), from.minus(Duration.ofHours(2))));
        jobs.save(job(12, "Vidocq", from.plus(Duration.ofHours(1)), null));

        List<Interval> intervals = stats.jobIntervals("Vidocq", from, now);

        assertEquals(List.of(new Interval(7, from.minus(Duration.ofHours(1)), from.plus(Duration.ofMinutes(10))),
                new Interval(7, from.plus(Duration.ofHours(1)), null)), intervals);
    }

    @Test
    void statusChangesIncludeTheLastOneBeforeTheWindow() {
        Instant from = now.minus(Duration.ofHours(6));
        changes.save(new RunnerStatusChange(7, "Vidocq", "offline", from.minus(Duration.ofHours(3))));
        changes.save(new RunnerStatusChange(7, "Vidocq", "idle", from.minus(Duration.ofHours(2))));
        changes.save(new RunnerStatusChange(7, "Vidocq", "active", from.plus(Duration.ofHours(1))));
        changes.save(new RunnerStatusChange(8, "Vidocq", "idle", from.plus(Duration.ofHours(2))));
        changes.save(new RunnerStatusChange(9, "VidocqTools", "idle", from.plus(Duration.ofHours(2))));

        assertEquals(List.of(new StatusSpan(7, "idle", from.minus(Duration.ofHours(2))),
                        new StatusSpan(7, "active", from.plus(Duration.ofHours(1))),
                        new StatusSpan(8, "idle", from.plus(Duration.ofHours(2)))),
                stats.statusChanges("Vidocq", from, now));
    }

    @Test
    void prCountsByLogin() {
        pulls.save(pull("Vidocq/vauban#1", "yblazart", now.minus(Duration.ofDays(3)), now.minus(Duration.ofDays(1))));
        pulls.save(pull("Vidocq/vauban#2", "yblazart", now.minus(Duration.ofDays(2)), null));
        pulls.save(pull("Vidocq/vauban#3", "other", now.minus(Duration.ofDays(90)), now.minus(Duration.ofDays(2))));

        var counts = stats.prCounts(Optional.empty(), now.minus(Duration.ofDays(30)));

        assertEquals(List.of(new PrCounts("other", 0, 1), new PrCounts("yblazart", 2, 1)), counts);
    }

    /**
     * Per repository and for all of them (repo null, first): the pull requests merged over the period, those closed
     * without a merge, the time from opening to merge, the CI runs of a merged one, and the wait from its last job to
     * the merge. A merged pull request without a job has no runs nor wait.
     */
    @Test
    void pullStatsPerRepositoryAndForAll() {
        PrStat one = pull("Vidocq/vauban#1", "yblazart", now.minus(Duration.ofHours(10)), now.minus(Duration.ofHours(1)));
        pulls.save(one);
        pulls.save(pull("Vidocq/vauban#2", "yblazart", now.minus(Duration.ofHours(5)), now.minus(Duration.ofHours(4))));
        PrStat givenUp = pull("Vidocq/vauban#3", "yblazart", now.minus(Duration.ofHours(6)), null);
        givenUp.setClosedAt(now.minus(Duration.ofHours(2)));
        pulls.save(givenUp);
        pulls.save(pull("Vidocq/vauban#4", "yblazart", now.minus(Duration.ofDays(41)), now.minus(Duration.ofDays(40))));
        PrStat other = pull("Vidocq/cassini#5", "yblazart", now.minus(Duration.ofHours(3)), now.minus(Duration.ofHours(1)));
        other.setRepo("cassini");
        pulls.save(other);
        jobs.save(prJob(900, 100, 1, now.minus(Duration.ofHours(3))));
        jobs.save(prJob(901, 100, 1, now.minus(Duration.ofMinutes(190))));
        jobs.save(prJob(902, 101, 1, now.minus(Duration.ofHours(2))));
        jobs.save(prJob(903, 102, 2, now.minus(Duration.ofMinutes(270))));
        // after the merge: neither a run of the pull request nor its last job
        jobs.save(prJob(904, 103, 1, now.minus(Duration.ofMinutes(30))));

        List<PullStat> perRepo = stats.pullStats("Vidocq", now.minus(Duration.ofDays(7)));

        assertEquals(List.of(
                new PullStat(null, 3, 1, Duration.ofHours(1), Duration.ofHours(2), Duration.ofHours(4),
                        Duration.ofMinutes(456), Duration.ofHours(9), 1.5, Duration.ofMinutes(45)),
                new PullStat("cassini", 1, 0, Duration.ofHours(2), Duration.ofHours(2), Duration.ofHours(2),
                        Duration.ofHours(2), Duration.ofHours(2), null, null),
                new PullStat("vauban", 2, 1, Duration.ofHours(1), Duration.ofHours(5), Duration.ofHours(5),
                        Duration.ofMinutes(492), Duration.ofHours(9), 1.5, Duration.ofMinutes(45))),
                perRepo);
    }

    /** No pull request closed: no row, not even a total of zeros. */
    @Test
    void pullStatsWithoutPullRequestsAreEmpty() {
        assertEquals(List.of(), stats.pullStats("Vidocq", now.minus(Duration.ofDays(7))));
    }

    private JobExecution prJob(long taskId, long runId, int pr, Instant stoppedAt) {
        JobExecution j = job(taskId, "Vidocq", stoppedAt.minus(Duration.ofMinutes(5)), stoppedAt);
        j.setRunId(runId);
        j.setPrNumber(pr);
        return j;
    }

    @Test
    void purgeRemovesOldRows() {
        jobs.save(job(20, "Vidocq", now.minus(Duration.ofDays(201)), now.minus(Duration.ofDays(200))));
        jobs.save(job(21, "Vidocq", now.minus(Duration.ofDays(2)), now.minus(Duration.ofDays(1))));
        queue.save(new QueueSample("Vidocq", now.minus(Duration.ofDays(40)), 1, 2));
        queue.save(new QueueSample("Vidocq", now.minus(Duration.ofDays(1)), 1, 2));

        assertEquals(2, stats.purge(now.minus(Duration.ofDays(180)), now.minus(Duration.ofDays(30))));
        assertEquals(1, jobs.findAll().count());
        assertEquals(1, queue.findAll().count());
    }

    @Test
    void nullableColumnsRoundTrip() {
        jobs.save(job(30, "Vidocq", now, null));
        var read = jobs.findById(30L).orElseThrow();
        assertNull(read.getStoppedAt());
        assertNull(read.getPrNumber());
        assertNotNull(read.getStartedAt());
    }

    /** The latest runs of one job of one repository, newest first, ten at most; the others' jobs stay out. */
    @Test
    void lastRunsOfAJobAreTheNewestOnesOfItsRepository() {
        for (int i = 0; i < 12; i++) {
            var j = job(500 + i, "Vidocq", now.minus(Duration.ofDays(12 - i)), now.minus(Duration.ofDays(12 - i)).plusSeconds(3600));
            j.setRepo("vidocq");
            j.setJobName("fuzz");
            j.setCommitSha("c" + i);
            j.setHtmlUrl("https://codefloe.com/Vidocq/vidocq/actions/runs/" + i);
            jobs.save(j);
        }
        var other = job(600, "Vidocq", now, now.plusSeconds(60));
        other.setRepo("vidocq");
        other.setJobName("producer");
        jobs.save(other);
        var running = job(601, "Vidocq", now.minusSeconds(60), null);
        running.setRepo("vidocq");
        running.setJobName("fuzz");
        running.setCommitSha("crun");
        jobs.save(running);

        List<io.vidocq.tools.dashboard.domain.FuzzRun> runs = stats.lastRuns("Vidocq", "vidocq", "fuzz", 10);

        assertEquals(10, runs.size());
        assertEquals("crun", runs.getFirst().commit());
        assertEquals("running", runs.getFirst().status());
        assertNull(runs.getFirst().stoppedAt());
        assertEquals("c11", runs.get(1).commit());
        assertEquals("success", runs.get(1).status());
        assertEquals("https://codefloe.com/Vidocq/vidocq/actions/runs/11", runs.get(1).url());
    }

    private static JobExecution job(long taskId, String org, Instant startedAt, Instant stoppedAt) {
        var j = new JobExecution();
        j.setTaskId(taskId);
        j.setJobId(taskId + 1000);
        j.setRunId(86_097L);
        j.setOrg(org);
        j.setRepo("vauban");
        j.setRunnerId(7L);
        j.setJobName("build");
        j.setStatus(stoppedAt == null ? "running" : "success");
        j.setStartedAt(startedAt);
        j.setStoppedAt(stoppedAt);
        return j;
    }

    private static CommitStat commit(String sha, Instant at, CommitKind kind, String humanKey, String agents,
                                     int additions, int deletions) {
        var c = new CommitStat();
        c.setId("Vidocq/vauban@" + sha);
        c.setSha(sha);
        c.setOrg("Vidocq");
        c.setRepo("vauban");
        c.setAuthoredAt(at);
        c.setAuthorName(humanKey == null ? "Vidocq Bot" : humanKey);
        c.setKind(kind);
        c.setHumanKey(humanKey);
        c.setAgentFamilies(agents);
        c.setAdditions(additions);
        c.setDeletions(deletions);
        return c;
    }

    private static PrStat pull(String id, String login, Instant createdAt, Instant mergedAt) {
        var p = new PrStat();
        p.setId(id);
        p.setOrg("Vidocq");
        p.setRepo("vauban");
        p.setNumber(Integer.parseInt(id.substring(id.indexOf('#') + 1)));
        p.setAuthorLogin(login);
        p.setCreatedAt(createdAt);
        p.setMergedAt(mergedAt);
        return p;
    }
}
