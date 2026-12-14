package io.vidocq.tools.dashboard.security;

import java.time.Instant;
import java.util.Comparator;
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

    /** The order {@code status.py} walks the folders in: by the date and time of their names, then by name. */
    static final Comparator<Scan> OLDEST_FIRST = Comparator.comparing(Scan::date).thenComparing(Scan::time)
            .thenComparing(Scan::folder);

    /** The time of the folder's name, its last part. */
    private String time() {
        return folder.substring(folder.lastIndexOf('-') + 1);
    }

    /** A ref of this folder with its time after the date: {@code 20261213-F1} as {@code 20261213230140-F1}. */
    public String longRef(String ref) {
        return date() + time() + ref.substring(date().length());
    }

    /** When it ran: the revision's {@code generated_at}, else the folder's timestamp; {@code null} if neither. */
    public Instant when() {
        return revision != null && revision.generatedAt() != null ? revision.generatedAt()
                : ScanReports.timestamp(folder);
    }
}
