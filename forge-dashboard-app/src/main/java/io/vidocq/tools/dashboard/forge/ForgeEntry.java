package io.vidocq.tools.dashboard.forge;

/** An entry of a folder of a repository: its name, its path from the root, and whether it is a folder. */
public record ForgeEntry(String name, String path, boolean directory) {
}
