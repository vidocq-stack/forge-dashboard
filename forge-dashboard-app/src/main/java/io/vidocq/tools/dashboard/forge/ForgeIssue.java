package io.vidocq.tools.dashboard.forge;

import java.util.List;

/**
 * An issue of a repository: its number, title, state ({@code open} or {@code closed}), the names of its labels, its
 * body ({@code ""} when empty) and its page on the forge.
 */
public record ForgeIssue(int number, String title, String state, List<String> labels, String body, String htmlUrl) {

    public ForgeIssue {
        labels = labels == null ? List.of() : List.copyOf(labels);
        body = body == null ? "" : body;
        title = title == null ? "" : title;
    }
}
