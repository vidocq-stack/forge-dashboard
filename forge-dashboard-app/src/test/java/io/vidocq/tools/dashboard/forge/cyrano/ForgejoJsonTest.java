package io.vidocq.tools.dashboard.forge.cyrano;

import io.vidocq.tools.dashboard.domain.CiState;
import io.vidocq.tools.dashboard.forge.ForgeJob;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real CodeFloe answers, captured once (mails redacted), mapped to the port's DTO. */
class ForgejoJsonTest {

    private static String read(String name) {
        try (var in = ForgejoJsonTest.class.getResourceAsStream("/fixtures/forgejo/" + name)) {
            return new String(Objects.requireNonNull(in, name).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void runnerJobsMapToForgeJobs() {
        var jobs = ForgejoJson.toJobs(read("runner-jobs.json"));
        assertFalse(jobs.isEmpty());
        var j = jobs.getFirst();
        assertTrue(j.id() > 0 && j.runId() > 0 && j.repoId() > 0);
        assertTrue(Set.of("waiting", "running").contains(j.status()));
        assertTrue(j.htmlUrl().startsWith("https://codefloe.com/"));
        assertFalse(j.runsOn().isEmpty());
    }

    @Test
    void runnerMapsUuidStatusAndLabels() {
        var runners = ForgejoJson.toRunners(read("runners.json"));
        assertEquals(7, runners.size());
        for (var r : runners) {
            assertFalse(r.uuid().isBlank());
            assertTrue(Set.of("idle", "active", "offline").contains(r.status()), r.status());
            assertFalse(r.labels().isEmpty());
        }
        assertEquals("87c30ab4-ebf0-4d81-bd76-1126048f2d0e", runners.getFirst().uuid());
    }

    /** The recent tasks (jobs) of a repository, as /actions/tasks lists them, newest first. */
    @Test
    void tasksMapBranchCommitRunAndTimes() {
        var tasks = ForgejoJson.toTasks(read("tasks.json"));
        assertEquals(8, tasks.size());
        var ci = tasks.getFirst();
        assertEquals("build-and-deploy", ci.name());
        assertEquals("main", ci.headBranch());
        assertEquals("c23400c2fd10ab83499fded5bd6d1d8ba566a39d", ci.headSha());
        assertEquals(7179, ci.runNumber());
        assertEquals("success", ci.status());
        assertEquals("ci.yml", ci.workflowId());
        assertEquals(Instant.parse("2026-12-05T19:37:02Z"), ci.started());
        assertEquals(Instant.parse("2026-12-05T19:40:55Z"), ci.updated());
    }

    @Test
    void noTasksIsAnEmptyList() {
        assertTrue(ForgejoJson.toTasks("{\"workflow_runs\":null,\"total_count\":0}").isEmpty());
    }

    @Test
    void runMapsPrettyRefAndEvent() {
        var run = ForgejoJson.toRun(read("run.json"));
        assertEquals("pull_request", run.event());
        assertEquals("#299", run.prettyRef());
        assertFalse(run.commitSha().isBlank());
        assertEquals(Instant.parse("2026-11-14T11:58:33Z"), run.started());
        assertEquals(Instant.parse("2026-11-14T12:00:02Z"), run.stopped());
    }

    @Test
    void jobStepsGiveStartAndStop() {
        var job = ForgejoJson.toJob(read("job.json"));
        assertEquals(Instant.parse("2026-11-14T11:58:33Z"), job.startedAt());
        assertNotNull(job.stoppedAt());
        assertFalse(job.stoppedAt().isBefore(job.startedAt()));
        assertTrue(job.taskId() > 0);
    }

    @Test
    void jobWithoutStepsHasNoTimes() {
        var job = ForgejoJson.toJob("""
                {"id":1,"run_id":2,"repo_id":3,"task_id":0,"name":"skip","status":"skipped","runs_on":["docker"],
                 "html_url":"https://codefloe.com/o/r/actions/runs/9/jobs/0/attempt/1","needs":null}""");
        assertNull(job.startedAt());
        assertNull(job.stoppedAt());
    }

    @Test
    void runningJobHasNoStopTime() {
        ForgeJob job = ForgejoJson.toJob("""
                {"id":1,"run_id":2,"repo_id":3,"task_id":4,"name":"build","status":"running","runs_on":["docker"],
                 "html_url":"https://codefloe.com/o/r/actions/runs/9/jobs/0/attempt/1",
                 "steps":[{"number":0,"status":"success","started":"2026-11-14T10:00:00Z","stopped":"2026-11-14T10:00:05Z"},
                          {"number":1,"status":"running","started":"2026-11-14T10:00:05Z","stopped":"0001-01-01T00:00:00Z"}]}""");
        assertEquals(Instant.parse("2026-11-14T10:00:00Z"), job.startedAt());
        assertNull(job.stoppedAt());
    }

    @Test
    void commitsMapStatsAndLogin() {
        var commits = ForgejoJson.toCommits(read("commits.json"), "Vidocq", "vauban");
        assertEquals(10, commits.size());
        assertTrue(commits.stream().allMatch(c -> c.additions() >= 0 && c.deletions() >= 0));
        assertTrue(commits.stream().anyMatch(c -> c.authorLogin() != null));
        var first = commits.getFirst();
        assertEquals("Vidocq", first.org());
        assertEquals("vauban", first.repo());
        assertEquals(Instant.parse("2026-11-14T11:13:53Z"), first.authoredAt());
        assertEquals(189, first.additions());
        assertTrue(first.message().contains("Co-Authored-By"));
    }

    @Test
    void commitsAreFilteredOnCommitterDate() {
        // Forgejo 17 ignores ?since= on /commits. The 6th commit was written on the 13th and rebased on the 14th:
        // filtering on the author date would lose it.
        var since = Instant.parse("2026-11-14T10:00:00Z");
        var commits = ForgejoJson.toCommitsSince(read("commits.json"), "Vidocq", "vauban", since);
        assertEquals(6, commits.size());
        assertTrue(commits.getLast().authoredAt().isBefore(since));
        assertEquals(List.of(), ForgejoJson.toCommitsSince(read("commits.json"), "Vidocq", "vauban",
                Instant.parse("2026-11-15T00:00:00Z")));
    }

    @Test
    void combinedStatusMapsContexts() {
        var s = ForgejoJson.toCombinedStatus(read("status.json"), "https://codefloe.com");
        assertEquals(CiState.SUCCESS, s.state());
        assertEquals(28, s.contexts().size());
        // Each status carries its value in "status" ("state" is null); a skipped job counts as no state.
        assertEquals(27, s.contexts().stream().filter(c -> c.state() == CiState.SUCCESS).count());
        assertEquals(1, s.contexts().stream().filter(c -> c.state() == CiState.NONE).count());
    }

    /**
     * Forgejo gives the target of an Actions status relative to the forge ("/Vidocq/vauban/actions/runs/1928/jobs/1"):
     * as is, the browser opened it on the dashboard's host. It is resolved on the forge; an absolute one stays.
     */
    @Test
    void statusTargetsLeadToTheForge() {
        var s = ForgejoJson.toCombinedStatus(read("status.json"), "https://codefloe.com/");
        assertEquals("https://codefloe.com/Vidocq/vauban/actions/runs/1928/jobs/1",
                s.contexts().getFirst().targetUrl());
        assertTrue(s.contexts().stream()
                .allMatch(c -> c.targetUrl().startsWith("https://codefloe.com/Vidocq/vauban/actions/runs/")));

        var external = ForgejoJson.toCombinedStatus("""
                {"state": "success", "statuses": [
                  {"context": "sonar", "status": "success",
                   "target_url": "https://sonar.vidocq.dev/dashboard?id=foy"},
                  {"context": "manual", "status": "success", "target_url": null}]}
                """, "https://codefloe.com");
        assertEquals("https://sonar.vidocq.dev/dashboard?id=foy", external.contexts().getFirst().targetUrl());
        assertNull(external.contexts().getLast().targetUrl());
    }

    @Test
    void reposMapOwnerAndDefaultBranch() {
        var repos = ForgejoJson.toRepos(read("repos.json"));
        assertEquals(33, repos.size());
        assertTrue(repos.stream().allMatch(r -> "Vidocq".equals(r.owner()) && r.defaultBranch() != null));
        assertTrue(repos.stream().anyMatch(r -> "vauban".equals(r.name())));
    }

    @Test
    void pullsMapHeadAndAuthor() {
        var pulls = ForgejoJson.toPulls(read("pulls-open.json"));
        assertEquals(7, pulls.size());
        for (var p : pulls) {
            assertTrue(p.number() > 0);
            assertNotNull(p.authorLogin());
            assertFalse(p.headSha().isBlank());
            assertNotNull(p.createdAt());
            assertNull(p.mergedAt());
            assertNull(p.closedAt());
        }
    }

    @Test
    void commitPullGivesAuthorLogin() {
        assertNotNull(ForgejoJson.toPull(read("commit-pull.json")).authorLogin());
    }

    /** A pull request closes when it is merged, or when it is given up: Forgejo gives the moment either way. */
    @Test
    void mergedPullHasItsCloseTime() {
        var pull = ForgejoJson.toPull(read("commit-pull.json"));
        assertEquals(java.time.Instant.parse("2026-11-14T12:10:16Z"), pull.closedAt());
        assertEquals(pull.mergedAt(), pull.closedAt());
    }

    /** The files of a pull request: their paths in the repository. */
    @Test
    void pullFilesMapToTheirPaths() {
        var files = ForgejoJson.toFileNames(read("pull-files.json"));
        assertEquals(8, files.size());
        assertEquals("vidocq-components/vidocq-components-jakartaee/vidocq-components-jakartaee-core/vauban/BUG.md",
                files.getFirst());
        assertEquals(List.of(), ForgejoJson.toFileNames("null"));
    }

    @Test
    void nullJobListMapsToEmpty() {
        assertEquals(List.of(), ForgejoJson.toJobs("null"));
        assertEquals(List.of(), ForgejoJson.toJobs(""));
    }

    private static String security(String name) {
        try (var in = ForgejoJsonTest.class.getResourceAsStream("/fixtures/security/" + name)) {
            return new String(Objects.requireNonNull(in, name).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A folder of a repository, as the contents API lists it: name, path from the root, file or folder. */
    @Test
    void contentsMapToEntries() {
        var entries = ForgejoJson.toEntries(security("contents-root.json"));
        assertEquals(8, entries.size());
        var scan = entries.getFirst();
        assertEquals("CLAUDE-SECURITY-cassini-20261203-124738", scan.name());
        assertEquals("CLAUDE-SECURITY-cassini-20261203-124738", scan.path());
        assertTrue(scan.directory());
        var status = entries.stream().filter(e -> e.name().equals("status.py")).findFirst().orElseThrow();
        assertFalse(status.directory());

        var groups = ForgejoJson.toEntries(security("contents-runtime-extensions.json"));
        assertTrue(groups.stream().anyMatch(e -> e.directory()
                && e.path().equals("vidocq-runtime/vidocq-runtime-extensions/vidocq-runtime-extensions-microprofile")));
    }

    /** A page of issues: number, title, state, label names, body and link. */
    @Test
    void issuesMapNumberStateLabelsAndBody() {
        var issues = ForgejoJson.toIssues(security("issues-4.json"));
        assertEquals(39, issues.size());
        var first = issues.stream().filter(i -> i.number() == 1).findFirst().orElseThrow();
        assertEquals("closed", first.state());
        assertTrue(first.title().startsWith("[FOY] ServletSecurity"), first.title());
        assertTrue(first.body().contains("- `20261201-F7`"), first.body());
        assertEquals("https://codefloe.com/Vidocq/vidocq-security-scans/issues/1", first.htmlUrl());
        assertTrue(first.labels().contains("component/foy"), first.labels().toString());
        assertTrue(ForgejoJson.toIssues("[]").isEmpty());
    }
}
