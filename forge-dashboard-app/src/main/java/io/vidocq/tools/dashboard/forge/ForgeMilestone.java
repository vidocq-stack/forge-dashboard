package io.vidocq.tools.dashboard.forge;

import java.time.Instant;

/**
 * A milestone of a repository: its id, title (« 0.5.0 »), state ({@code open} or {@code closed}), how many issues
 * are open and closed, its due date ({@code null} for none) and its description ({@code ""} when empty).
 */
public record ForgeMilestone(int id, String title, String state, int openIssues, int closedIssues, Instant dueOn,
                             String description) {

    public ForgeMilestone {
        title = title == null ? "" : title;
        description = description == null ? "" : description;
    }

    public boolean closed() {
        return "closed".equals(state);
    }
}
