package io.vidocq.tools.dashboard.forge;

import io.vidocq.tools.dashboard.domain.RawCommit;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Read access to the forge (CodeFloe, Forgejo 17). Every method may throw {@link RateLimitedException} (429),
 * {@link ForgeNotFoundException} (404, or 409 for an empty repository) or {@link ForgeUnavailableException}
 * (any other failure).
 */
public interface ForgeApi {

    /** Every repository of the organisation, all pages. */
    List<ForgeRepo> listRepos(String org);

    /** The organisation's runners. */
    List<ForgeRunner> listRunners(String org);

    /** The organisation's waiting and running jobs; empty when the API answers {@code null}. */
    List<ForgeJob> listActiveJobs(String org);

    ForgeRun getRun(String owner, String repo, long runId);

    ForgeJob getJob(String owner, String repo, long jobId);

    /**
     * The first 4 KB of the job's log, read from the web route {@code <htmlUrl>/logs}, the API having none; empty when
     * the log does not exist yet or is empty.
     */
    Optional<String> getJobLogHead(ForgeJob job);

    List<ForgePull> listOpenPulls(String owner, String repo);

    /** Pull requests in any state updated since {@code since}, most recently updated first. */
    List<ForgePull> listPullsUpdatedSince(String owner, String repo, Instant since);

    /** The paths of the files the pull request changes, all pages. */
    List<String> listPullFiles(String owner, String repo, int number);

    /**
     * A file of the repository on {@code ref}, as text, by its path from the root ({@code components.json},
     * {@code <folder>/<file>}); empty when it does not exist.
     */
    Optional<String> readFile(String owner, String repo, String ref, String file);

    /** A workflow of the repository ({@code .forgejo/workflows/<file>}) on {@code ref}; empty when it does not exist. */
    Optional<String> readWorkflow(String owner, String repo, String ref, String file);

    CombinedStatus getCombinedStatus(String owner, String repo, String ref);

    /** One page (50 commits, with stats) of the branch's commits since {@code since}; empty past the last page. */
    List<RawCommit> listCommits(String owner, String repo, String branch, Instant since, int page);

    /** The newest commit of the branch, without stats (one light call); empty for an empty repository. */
    Optional<RawCommit> latestCommit(String owner, String repo, String branch);

    /** The login of the author of the pull request that brought {@code sha}, if any. */
    Optional<String> pullAuthorForCommit(String owner, String repo, String sha);

    /**
     * The 20 most recent Actions tasks (jobs) of the repository, newest first, from
     * {@code /repos/{owner}/{repo}/actions/tasks}.
     */
    List<ForgeTask> listRecentTasks(String owner, String repo);

    /**
     * The entries of a folder of the repository on {@code ref}, by its path from the root ({@code ""}: the root). A
     * folder that does not exist, or a repository the token may not read, is a {@link ForgeNotFoundException}.
     */
    List<ForgeEntry> listDirectory(String owner, String repo, String ref, String path);

    /** Every issue of the repository, open or closed, pull requests aside, all pages. */
    List<ForgeIssue> listIssues(String owner, String repo);

    /** Every milestone of the repository, open or closed, all pages. */
    List<ForgeMilestone> listMilestones(String owner, String repo);

    /** Every tag of the repository, all pages. */
    List<ForgeTag> listTags(String owner, String repo);

    /** Every issue of a milestone, open or closed, pull requests aside, all pages. */
    List<ForgeIssue> listMilestoneIssues(String owner, String repo, int milestoneId);

    /** Whether the token may read the organisation's runners. */
    boolean canReadRunners(String org);
}
