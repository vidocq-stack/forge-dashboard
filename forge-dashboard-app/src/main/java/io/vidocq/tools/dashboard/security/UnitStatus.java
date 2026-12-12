package io.vidocq.tools.dashboard.security;

import java.time.Instant;

/**
 * A row of the security tab: whether a scan covered it, the latest such scan (when, and the monorepo commit it read)
 * and the figures of its findings.
 */
public record UnitStatus(SecurityUnit unit, boolean scanned, Instant lastScan, String commit, Counts counts) {
}
