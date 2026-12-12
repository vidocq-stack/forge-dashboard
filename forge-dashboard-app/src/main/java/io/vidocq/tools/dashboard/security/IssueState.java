package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.forge.ForgeIssue;

import java.util.Set;

/** The state of an issue of the scans repository, as {@code status.py} reads it. */
public enum IssueState {
    OPEN, FIXED, DISMISSED;

    /** The labels that close an issue as dismissed rather than fixed. */
    static final Set<String> NOT_FIXED = Set.of("wontfix", "invalid", "duplicate");

    /** Open unless closed; a closed issue with one of {@link #NOT_FIXED} was dismissed, any other was fixed. */
    public static IssueState of(ForgeIssue issue) {
        if (!"closed".equals(issue.state())) {
            return OPEN;
        }
        return issue.labels().stream().anyMatch(NOT_FIXED::contains) ? DISMISSED : FIXED;
    }
}
