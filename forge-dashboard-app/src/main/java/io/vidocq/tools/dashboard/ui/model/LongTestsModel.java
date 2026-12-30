package io.vidocq.tools.dashboard.ui.model;

import io.vidocq.tools.dashboard.domain.FuzzRun;
import io.vidocq.tools.dashboard.domain.LongRun;
import io.vidocq.tools.dashboard.i18n.Messages;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** What the long tests tab writes in its cells; the panel adds the links and the colours. */
public final class LongTestsModel {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);
    private static final String DASH = "—";
    private static final int SHORT_COMMIT = 10;

    private LongTestsModel() {
    }

    /** Start, name, run time, commit, verdict, headline. */
    public static List<String> cells(LongRun run, Messages m) {
        return List.of(WHEN.format(run.startedAt()), run.name(), runTime(run.startedAt(), run.finishedAt()),
                shortCommit(run.commit()), verdict(run.verdict(), m), run.headline());
    }

    /** Start, run time, commit, status. */
    public static List<String> fuzzCells(FuzzRun run, Messages m) {
        return List.of(WHEN.format(run.startedAt()), runTime(run.startedAt(), run.stoppedAt()),
                run.commit() == null ? DASH : shortCommit(run.commit()), status(run.status(), m));
    }

    public static String shortCommit(String sha) {
        return sha.length() <= SHORT_COMMIT ? sha : sha.substring(0, SHORT_COMMIT);
    }

    /** 45 s, 5 min, 1 h 05 min, 24 h; a dash while it has no end. */
    public static String runTime(Instant start, Instant end) {
        if (end == null) {
            return DASH;
        }
        long s = Math.max(0, Duration.between(start, end).toSeconds());
        if (s < 60) {
            return s + " s";
        }
        if (s < 3600) {
            return s / 60 + " min";
        }
        long hours = s / 3600;
        long minutes = s % 3600 / 60;
        return minutes == 0 ? hours + " h" : hours + " h " + String.format(Locale.ROOT, "%02d", minutes) + " min";
    }

    public static String verdict(LongRun.Verdict verdict, Messages m) {
        return m.text("tests.verdict." + verdict.name());
    }

    /** The forge's status in words; one the dashboard does not know is shown as the forge wrote it. */
    public static String status(String status, Messages m) {
        return switch (status) {
            case "success", "failure", "running", "cancelled", "skipped", "waiting" -> m.text("tests.status." + status);
            default -> status;
        };
    }
}
