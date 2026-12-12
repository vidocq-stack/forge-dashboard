package io.vidocq.tools.dashboard.security;

/**
 * What a row of the security tab stands for: a component (« cassini »), a runtime extension module, or the rest of the
 * runtime (« vidocq-runtime »: its files outside the extension modules). {@code counted}: whether it counts in the
 * coverage (« N of M scanned »); the rest of the runtime does not.
 */
public record SecurityUnit(String name, String path, Profile profile, boolean counted) {
}
