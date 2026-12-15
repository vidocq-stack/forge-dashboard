package io.vidocq.tools.dashboard.forge;

import java.time.Instant;

/** A tag of a repository and when its commit was made ({@code null} when unknown). */
public record ForgeTag(String name, Instant committedAt) {
}
