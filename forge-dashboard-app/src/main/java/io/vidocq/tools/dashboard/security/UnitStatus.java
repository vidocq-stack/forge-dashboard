package io.vidocq.tools.dashboard.security;

import java.time.Instant;

/**
 * A row of the security tab: whether a scan covered it, the latest such scan (when, the monorepo commit it read and its folder in the
 * scans repository)
 * and the figures of its findings.
 */
public record UnitStatus(SecurityUnit unit, boolean scanned, Instant lastScan, String commit, String folder,
                         Counts counts) {

    /** Its colour: the worst severity remaining, clean when nothing is left, neutral when never scanned. */
    public Remaining remaining() {
        return Remaining.of(scanned, counts.remainder());
    }
}
