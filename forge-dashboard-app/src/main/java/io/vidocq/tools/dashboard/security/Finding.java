package io.vidocq.tools.dashboard.security;

/**
 * A finding of a scan report: its ref ({@code <date>-<id>}, unique across the folders), its severity in upper case
 * ({@code HIGH}), the file it is in (a path from the monorepo's root) and its title.
 */
public record Finding(String ref, String severity, String file, String title) {
}
