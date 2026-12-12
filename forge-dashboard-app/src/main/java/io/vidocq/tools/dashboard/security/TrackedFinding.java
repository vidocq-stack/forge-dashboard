package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.forge.ForgeIssue;

import java.util.List;

/** A finding, the row it belongs to ({@code null}: outside every tracked component), its issues and its state. */
public record TrackedFinding(Finding finding, SecurityUnit unit, List<ForgeIssue> issues, FindingState state) {

    public TrackedFinding {
        issues = List.copyOf(issues);
    }
}
