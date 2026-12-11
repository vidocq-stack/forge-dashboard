package io.vidocq.tools.dashboard.forge;

import java.time.Instant;

/**
 * A pull request. {@code mergedAt} is {@code null} until it is merged; {@code closedAt} until it is merged or given
 * up.
 */
public record ForgePull(int number, String title, String authorLogin, String headRef, String headSha,
                        String htmlUrl, Instant createdAt, Instant updatedAt, Instant mergedAt, Instant closedAt, boolean draft) {
}
