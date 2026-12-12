package io.vidocq.tools.dashboard.security;

import java.time.Instant;
import java.util.List;

/**
 * A profile: its rows, how many of those that count were scanned out of how many ({@code total} {@code null}: not
 * known, the runtime modules could not be listed), its latest scan and the figures of all its findings.
 */
public record ProfileStatus(Profile profile, List<UnitStatus> units, int scanned, Integer total, Instant lastScan,
                            String commit, Counts counts) {

    public ProfileStatus {
        units = List.copyOf(units);
    }

    /** The names of the rows that count and that no scan covered yet, in their order. */
    public List<String> notScanned() {
        return units.stream().filter(u -> u.unit().counted() && !u.scanned()).map(u -> u.unit().name()).toList();
    }
}
