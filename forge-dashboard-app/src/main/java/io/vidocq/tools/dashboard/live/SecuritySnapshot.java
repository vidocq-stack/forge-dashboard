package io.vidocq.tools.dashboard.live;

import io.vidocq.tools.dashboard.security.SecurityReport;

import java.time.Instant;

/**
 * What the security tab shows, immutable: replaced as a whole by the security loop.
 *
 * @param repo      the scans repository, « owner/name »; {@code null} before the first pass
 * @param monorepo  the monorepo the scans read, « owner/name », for the links to its commits
 * @param report    the last report computed; {@code null} until the first one, and while the token has no access
 * @param withOutside the same, with the issues found outside the scans counted as findings
 * @param scansHead the commit of the scans repository's main branch the report was read at
 * @param readAt    when the last pass ended
 */
public record SecuritySnapshot(Status status, String repo, String monorepo, SecurityReport report,
                               SecurityReport withOutside, String scansHead, Instant readAt) {

    public enum Status {
        /** No pass ended yet. */
        WAITING,
        /** The token cannot read the scans repository (Forgejo answers 404 for a private one it hides). */
        NO_ACCESS,
        READY
    }

    public static final SecuritySnapshot WAITING = new SecuritySnapshot(Status.WAITING, null, null, null, null, null, null);

    public static SecuritySnapshot noAccess(String repo, String monorepo, Instant at) {
        return new SecuritySnapshot(Status.NO_ACCESS, repo, monorepo, null, null, null, at);
    }

    public static SecuritySnapshot ready(String repo, String monorepo, SecurityReport report,
                                         SecurityReport withOutside, String scansHead, Instant at) {
        return new SecuritySnapshot(Status.READY, repo, monorepo, report, withOutside, scansHead, at);
    }
}
