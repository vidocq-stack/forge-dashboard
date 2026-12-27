package io.vidocq.tools.dashboard.domain;

/** A job of an org's repository on one runner: runners of one project differ several times over in speed. */
public record JobRunnerKey(String repo, String jobName, long runnerId) {
}
