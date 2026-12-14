package io.vidocq.tools.dashboard.security;

import java.time.Instant;
import java.util.List;

/**
 * A scan folder of the scans repository: its name, its findings, and its revision ({@code null} when it has none or
 * it cannot be read).
 */
public record Scan(String folder, List<Finding> findings, ScanRevision revision) {

    public Scan {
        findings = List.copyOf(findings);
    }

    /** The date of the folder's name, the first part of its refs. */
    public String date() {
        return ScanReports.date(folder);
    }

    /** A ref of this folder with its time after the date: {@code 20261213-F1} as {@code 20261213230140-F1}. */
    public String longRef(String ref) {
        return date() + folder.substring(folder.lastIndexOf('-') + 1) + ref.substring(date().length());
    }

    /** When it ran: the revision's {@code generated_at}, else the folder's timestamp; {@code null} if neither. */
    public Instant when() {
        return revision != null && revision.generatedAt() != null ? revision.generatedAt()
                : ScanReports.timestamp(folder);
    }
}
