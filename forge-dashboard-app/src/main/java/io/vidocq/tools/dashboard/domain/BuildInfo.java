package io.vidocq.tools.dashboard.domain;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Properties;

/**
 * The build the application comes from: the Maven version, the commit (the CI passes {@code -Dbuild.revision}, a
 * local build says {@code dev}) and the time Maven built it. A value Maven did not fill in is unknown: {@code ?} for
 * the version, null for the time.
 */
public record BuildInfo(String version, String revision, Instant builtAt) {

    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT).withZone(ZoneOffset.UTC);
    private static final BuildInfo CURRENT = load();

    /** The build of this application, read once from the file Maven wrote. */
    public static BuildInfo current() {
        return CURRENT;
    }

    static BuildInfo of(Properties p) {
        Instant built = null;
        String time = filled(p.getProperty("built"));
        if (time != null) {
            try {
                built = Instant.parse(time);
            } catch (DateTimeParseException unreadable) {
                // shown without a time rather than not at all
            }
        }
        String version = filled(p.getProperty("version"));
        String revision = filled(p.getProperty("revision"));
        return new BuildInfo(version == null ? "?" : version, revision == null ? "?" : revision, built);
    }

    /** The commit as the forge shows it, seven characters. */
    public String shortRevision() {
        return revision.length() > 7 ? revision.substring(0, 7) : revision;
    }

    /** {@code 0.2.0-SNAPSHOT · 9168b59 · 2026-12-11 14:32 UTC}; without the time when it is unknown. */
    public String label() {
        String head = version + " · " + shortRevision();
        return builtAt == null ? head : head + " · " + WHEN.format(builtAt);
    }

    /** Null for a missing value, or for a placeholder Maven left as is. */
    private static String filled(String value) {
        return value == null || value.isBlank() || value.startsWith("${") ? null : value.strip();
    }

    private static BuildInfo load() {
        Properties p = new Properties();
        try (InputStream in = BuildInfo.class.getResourceAsStream("build-info.properties")) {
            if (in != null) {
                p.load(in);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return of(p);
    }
}
