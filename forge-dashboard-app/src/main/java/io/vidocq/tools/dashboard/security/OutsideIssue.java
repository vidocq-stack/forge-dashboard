package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.forge.ForgeIssue;

import java.util.List;

/**
 * An issue that names no finding: found outside the scans (while fixing something else, for instance). Its severity
 * and component come from its labels {@code severity/*} and {@code component/*}; without a severity label it counts
 * as {@value #DEFAULT_SEVERITY}.
 *
 * @param severity  upper case, {@link #DEFAULT_SEVERITY} without a {@code severity/*} label
 * @param unit      the row of its component; {@code null} when no row has that name
 * @param component the name in its {@code component/*} label; {@code null} without one
 * @param attackSurface it carries the label {@value #ATTACK_SURFACE_LABEL}: it comes from an attack surface analysis
 * @param fuzzing   it carries the label {@value #FUZZING_LABEL}: a fuzz target found it
 * @param evidence  the path, in the scans repository, of the evidence record its body names
 *                  ({@code <folder>/<stage>/findings/<Fxxx>.md}); {@code null} when it names none
 */
public record OutsideIssue(ForgeIssue issue, IssueState state, String severity, SecurityUnit unit,
                           String component, boolean attackSurface, boolean fuzzing, String evidence) {

    /** The label of the issues an attack surface analysis opens. */
    public static final String ATTACK_SURFACE_LABEL = "attack-surface";

    /** The label of the issues the fuzz targets find (Vidocq/vidocq#271). */
    public static final String FUZZING_LABEL = "fuzzing";

    /** What an issue counts as when it carries no {@code severity/*} label. */
    public static final String DEFAULT_SEVERITY = "LOW";

    /** The finding it stands for when counted: its number as ref, the severity of its label, no file. */
    TrackedFinding asFinding() {
        return new TrackedFinding(new Finding("#" + issue.number(), severity, "",
                issue.title()), unit, List.of(issue), FindingState.of(List.of(state)));
    }
}
