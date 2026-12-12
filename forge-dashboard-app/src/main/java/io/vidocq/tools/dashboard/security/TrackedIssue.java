package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.forge.ForgeIssue;

import java.util.List;

/**
 * An issue that names findings: its state, the refs its body lists (in its order), the highest severity of those
 * findings ({@code null} if none is known) and the rows they belong to.
 */
public record TrackedIssue(ForgeIssue issue, IssueState state, List<String> refs, String severity,
                           List<SecurityUnit> units) {

    public TrackedIssue {
        refs = List.copyOf(refs);
        units = List.copyOf(units);
    }
}
