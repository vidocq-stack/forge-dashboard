package io.vidocq.tools.dashboard.domain;

import java.time.Instant;

/**
 * One run of the nightly fuzz job, as the forge's run records give it. Only the status: what the fuzzers found stays
 * in the private findings directory of the fuzz runner and in the issues, never here.
 *
 * @param commit    the commit the run built; {@code null} if unknown
 * @param stoppedAt {@code null} while it runs
 * @param status    the forge's status: success, failure, cancelled, running...
 * @param url       the run's page on the forge, {@code null} if unknown
 */
public record FuzzRun(String commit, Instant startedAt, Instant stoppedAt, String status, String url) {
}
