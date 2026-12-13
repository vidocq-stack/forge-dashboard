package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.forge.ForgeIssue;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The figures of a set of findings: how many, by severity, by state, the issues that track them (each once, open
 * or closed), and those still remaining (open or without an issue) by severity.
 */
public record Counts(int findings, int critical, int high, int medium, int low, int noIssue, int open, int fixed,
                     int dismissed, int issues, int issuesOpen, int issuesClosed, int remainingCritical,
                     int remainingHigh, int remainingMedium, int remainingLow, List<Tally> tallies) {

    /** In the order of {@link #tallies}. */
    private static final List<String> SEVERITIES = List.of("CRITICAL", "HIGH", "MEDIUM", "LOW");

    public static final Counts NONE = new Counts(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            Collections.nCopies(4, new Tally(0, 0, 0, 0)));

    public static Counts of(Collection<TrackedFinding> findings) {
        int[][] bySeverity = new int[SEVERITIES.size()][FindingState.values().length];
        int[] states = new int[FindingState.values().length];
        Map<Integer, ForgeIssue> issues = new LinkedHashMap<>();
        for (TrackedFinding f : findings) {
            int severity = SEVERITIES.indexOf(f.finding().severity());
            if (severity >= 0) {
                bySeverity[severity][f.state().ordinal()]++;
            }
            states[f.state().ordinal()]++;
            f.issues().forEach(i -> issues.putIfAbsent(i.number(), i));
        }
        int open = (int) issues.values().stream().filter(i -> IssueState.of(i) == IssueState.OPEN).count();
        List<Tally> tallies = Arrays.stream(bySeverity)
                .map(n -> new Tally(Arrays.stream(n).sum(), n[FindingState.FIXED.ordinal()],
                        n[FindingState.OPEN.ordinal()], n[FindingState.NO_ISSUE.ordinal()]))
                .toList();
        Tally critical = tallies.get(0);
        Tally high = tallies.get(1);
        Tally medium = tallies.get(2);
        Tally low = tallies.get(3);
        return new Counts(findings.size(), critical.findings(), high.findings(), medium.findings(), low.findings(),
                states[FindingState.NO_ISSUE.ordinal()], states[FindingState.OPEN.ordinal()],
                states[FindingState.FIXED.ordinal()], states[FindingState.DISMISSED.ordinal()], issues.size(), open,
                issues.size() - open, critical.remaining(), high.remaining(), medium.remaining(), low.remaining(),
                tallies);
    }

    /** The findings of one severity, {@code CRITICAL}, {@code HIGH}, {@code MEDIUM} or {@code LOW}. */
    public Tally severity(String severity) {
        return tallies.get(SEVERITIES.indexOf(severity));
    }

    /** The findings still remaining, by severity. */
    public Remainder remainder() {
        return new Remainder(remainingCritical, remainingHigh, remainingMedium, remainingLow);
    }

    /** The share of the findings that are fixed, in whole percent; {@code null} without a finding. */
    public Integer fixedPercent() {
        return percent(fixed, findings);
    }

    /** {@code part / whole} in whole percent, rounded as Python's {@code {:.0f}} does (half to even). */
    public static Integer percent(int part, int whole) {
        if (whole == 0) {
            return null;
        }
        return round(100.0 * part / whole);
    }

    static int round(double percent) {
        return new BigDecimal(percent).setScale(0, RoundingMode.HALF_EVEN).intValueExact();
    }
}
