package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.forge.ForgeIssue;

import java.util.List;

/**
 * An issue that names no finding: found outside the scans (while fixing something else, for instance). Its severity
 * and component come from its labels {@code severity/*} and {@code component/*}.
 *
 * @param severity  upper case, {@code null} without a {@code severity/*} label
 * @param unit      the row of its component; {@code null} when no row has that name
 * @param component the name in its {@code component/*} label; {@code null} without one
 */
public record OutsideIssue(ForgeIssue issue, IssueState state, String severity, SecurityUnit unit,
                           String component) {

    /** The finding it stands for when counted: its number as ref, the severity of its label, no file. */
    TrackedFinding asFinding() {
        return new TrackedFinding(new Finding("#" + issue.number(), severity == null ? "" : severity, "",
                issue.title()), unit, List.of(issue), FindingState.of(List.of(state)));
    }
}
