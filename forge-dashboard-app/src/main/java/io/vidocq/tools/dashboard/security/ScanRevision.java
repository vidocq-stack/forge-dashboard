package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.domain.ComponentMap;
import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;
import jakarta.json.bind.annotation.JsonbProperty;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The {@code CLAUDE-SECURITY-REVISION-<sha>.json} of a scan: when it was written, the monorepo commit it scanned, and
 * the folders it scanned. A triage's revision has no scope.
 */
public record ScanRevision(Instant generatedAt, String commit, List<String> scope) {

    private static final Jsonb JSONB = JsonbBuilder.create();

    public record RawCommit(String commit) {
    }

    /** The raw file; the run shape, the model and the rest are not read. */
    public record RawRevision(@JsonbProperty("generated_at") String generatedAt, List<String> scope,
                              RawCommit revision) {
    }

    public ScanRevision {
        scope = scope == null ? List.of() : scope.stream().filter(Objects::nonNull).map(ScanRevision::strip)
                .map(p -> ScanReports.current(p + "/")).map(ScanRevision::strip).toList();
    }

    /** The revision of a file; empty when it cannot be read. */
    public static Optional<ScanRevision> parse(String json) {
        try {
            RawRevision raw = JSONB.fromJson(json, RawRevision.class);
            if (raw == null) {
                return Optional.empty();
            }
            return Optional.of(new ScanRevision(instant(raw.generatedAt()),
                    raw.revision() == null ? null : raw.revision().commit(), raw.scope()));
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    /** Whether the scan covered {@code folder}: a folder of its scope is the same, under it, or above it. */
    public boolean covers(String folder) {
        return scope.stream().anyMatch(s -> ComponentMap.holds(folder, s) || ComponentMap.holds(s, folder));
    }

    private static Instant instant(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String strip(String path) {
        String p = path.strip();
        while (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }
}
