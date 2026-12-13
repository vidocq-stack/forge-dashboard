package io.vidocq.tools.dashboard.security;

import java.time.Instant;
import java.util.List;

/**
 * A profile: its rows, how many of those that count were scanned out of how many ({@code total} {@code null}: not
 * known, the runtime modules could not be listed), its latest scan and the figures of all its findings.
 */
public record ProfileStatus(Profile profile, List<UnitStatus> units, int scanned, Integer total, Instant lastScan,
                            String commit, String folder, Counts counts) {

    public ProfileStatus {
        units = List.copyOf(units);
    }

    /** What remains in its scanned rows; a row never scanned is left out, as its colour is neutral. */
    public Remainder remainder() {
        return units.stream().filter(UnitStatus::scanned).map(u -> u.counts().remainder())
                .reduce(Remainder.NONE, Remainder::plus);
    }

    /** The worst severity remaining among its scanned rows; neutral when none was scanned. */
    public Remaining remaining() {
        return Remaining.of(units.stream().anyMatch(UnitStatus::scanned), remainder()).unlessPartly(complete());
    }

    /** Whether every row that counts was scanned. */
    boolean complete() {
        return total != null && scanned == total;
    }

    /** The share fixed over the whole profile, see {@link Coverage}. */
    public Integer fixedPercent() {
        return Coverage.fixedPercent(counts.fixed(), counts.findings(), scanned, total);
    }

    /** The names of the rows that count and that no scan covered yet, in their order. */
    public List<String> notScanned() {
        return units.stream().filter(u -> u.unit().counted() && !u.scanned()).map(u -> u.unit().name()).toList();
    }
}
