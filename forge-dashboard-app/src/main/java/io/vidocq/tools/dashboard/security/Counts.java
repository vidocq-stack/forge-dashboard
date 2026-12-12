package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.forge.ForgeIssue;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The figures of a set of findings: how many, by severity, by state, the issues that track them (each once, open
 * or closed), and those still remaining (open or without an issue) by severity.
 */
public record Counts(int findings, int critical, int high, int medium, int low, int noIssue, int open, int fixed,
                     int dismissed, int issues, int issuesOpen, int issuesClosed, int remainingCritical,
                     int remainingHigh, int remainingMedium, int remainingLow) {

    public static final Counts NONE = new Counts(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

    public static Counts of(Collection<TrackedFinding> findings) {
        int[] severities = new int[4];
        int[] remaining = new int[4];
        int[] states = new int[FindingState.values().length];
        Map<Integer, ForgeIssue> issues = new LinkedHashMap<>();
        for (TrackedFinding f : findings) {
            int severity = switch (f.finding().severity()) {
                case "CRITICAL" -> 0;
                case "HIGH" -> 1;
                case "MEDIUM" -> 2;
                case "LOW" -> 3;
                default -> -1;
            };
            if (severity >= 0) {
                severities[severity]++;
                if (f.state() == FindingState.OPEN || f.state() == FindingState.NO_ISSUE) {
                    remaining[severity]++;
                }
            }
            states[f.state().ordinal()]++;
            f.issues().forEach(i -> issues.putIfAbsent(i.number(), i));
        }
        int open = (int) issues.values().stream().filter(i -> IssueState.of(i) == IssueState.OPEN).count();
        return new Counts(findings.size(), severities[0], severities[1], severities[2], severities[3],
                states[FindingState.NO_ISSUE.ordinal()], states[FindingState.OPEN.ordinal()],
                states[FindingState.FIXED.ordinal()], states[FindingState.DISMISSED.ordinal()], issues.size(), open,
                issues.size() - open, remaining[0], remaining[1], remaining[2], remaining[3]);
    }

    /** The findings still remaining, by severity. */
    public Remainder remainder() {
        return new Remainder(remainingCritical, remainingHigh, remainingMedium, remainingLow);
    }

    /** The share of the findings that are fixed, in whole percent; {@code null} without a finding. */
    public Integer fixedPercent() {
        return percent(fixed, findings);
    }

    /** The share of the findings that have an issue, in whole percent; {@code null} without a finding. */
    public Integer issuedPercent() {
        return percent(findings - noIssue, findings);
    }

    /** {@code part / whole} in whole percent, rounded as Python's {@code {:.0f}} does (half to even). */
    public static Integer percent(int part, int whole) {
        if (whole == 0) {
            return null;
        }
        return new BigDecimal(100.0 * part / whole).setScale(0, RoundingMode.HALF_EVEN).intValueExact();
    }
}
