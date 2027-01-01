package io.vidocq.tools.dashboard.security;

import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The files of a scan folder of the scans repository, read as its {@code status.py} reads them: the folders
 * {@code CLAUDE-SECURITY-<modules>-<YYYYMMDD>-<HHMMSS>}, the findings of their triage ({@code verdict == "valid"}) or
 * else of their results, one JSON object per line.
 */
public final class ScanReports {

    public static final String PREFIX = "CLAUDE-SECURITY-";
    public static final String TRIAGE = "FINDINGS-TRIAGE.jsonl";
    public static final String RESULTS = "CLAUDE-SECURITY-RESULTS.jsonl";
    public static final String REVISION = "CLAUDE-SECURITY-REVISION-";

    private static final Jsonb JSONB = JsonbBuilder.create();
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT);

    /** A line of a jsonl; the description, votes and the rest are not read. */
    public record RawFinding(String id, String title, String file, String severity, String verdict) {
    }

    private ScanReports() {
    }

    public static boolean isScanFolder(String name) {
        return name.startsWith(PREFIX);
    }

    /** The date of a folder's name: its second-to-last dash-separated part. */
    public static String date(String folder) {
        String[] parts = folder.split("-");
        return parts.length < 2 ? "" : parts[parts.length - 2];
    }

    /** The UTC timestamp of a folder's name, its last two parts; {@code null} when they are not one. */
    public static Instant timestamp(String folder) {
        String[] parts = folder.split("-");
        if (parts.length < 2) {
            return null;
        }
        try {
            return LocalDateTime.parse(parts[parts.length - 2] + "-" + parts[parts.length - 1], TIMESTAMP)
                    .toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** Which file of the folder holds its findings: the triage if there is one, else the results. */
    public static Optional<String> findingsFile(Collection<String> files) {
        if (files.contains(TRIAGE)) {
            return Optional.of(TRIAGE);
        }
        return files.contains(RESULTS) ? Optional.of(RESULTS) : Optional.empty();
    }

    /** The folder's {@code CLAUDE-SECURITY-REVISION-<sha>.json}, the first by name if there are several. */
    public static Optional<String> revisionFile(Collection<String> files) {
        return files.stream().filter(f -> f.startsWith(REVISION) && f.endsWith(".json")).sorted().findFirst();
    }

    /**
     * The findings of a jsonl, in its order, ref {@code <date>-<id>}, severity in upper case; in a triage, only those
     * with the verdict {@code valid}. A line without an id is skipped.
     */
    public static List<Finding> findings(String date, String jsonl, boolean triage) {
        List<Finding> out = new ArrayList<>();
        for (String line : jsonl.split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            RawFinding raw = JSONB.fromJson(line, RawFinding.class);
            if (raw == null || raw.id() == null || triage && !"valid".equals(raw.verdict())) {
                continue;
            }
            out.add(new Finding(date + "-" + raw.id(),
                    raw.severity() == null ? "" : raw.severity().toUpperCase(Locale.ROOT),
                    raw.file() == null ? "" : current(raw.file()), raw.title() == null ? "" : raw.title()));
        }
        return out;
    }

    /**
     * The path of a scan, as the monorepo names it now: its runtime extensions of Jakarta EE were one folder per
     * profile ({@code …-jakartaee-core}, {@code …-jakartaee-web}) until 2026-12-31, and are one folder since.
     * The scans written before keep the old names.
     */
    static String current(String path) {
        return path.replace("vidocq-runtime-extensions-jakartaee-core/", "vidocq-runtime-extensions-jakartaee/")
                .replace("vidocq-runtime-extensions-jakartaee-web/", "vidocq-runtime-extensions-jakartaee/");
    }
}
