package io.vidocq.tools.dashboard.security;

import java.util.Collection;

/** The state of a finding, from the issues that track it, as {@code status.py} reads it. */
public enum FindingState {
    NO_ISSUE, OPEN, FIXED, DISMISSED;

    /** No issue; else open if one of them is open, else fixed if one is fixed, else dismissed. */
    public static FindingState of(Collection<IssueState> issues) {
        if (issues.isEmpty()) {
            return NO_ISSUE;
        }
        if (issues.contains(IssueState.OPEN)) {
            return OPEN;
        }
        return issues.contains(IssueState.FIXED) ? FIXED : DISMISSED;
    }
}
