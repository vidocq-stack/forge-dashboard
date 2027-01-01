package io.vidocq.tools.dashboard.domain;

import java.time.Instant;
import java.util.List;

/**
 * One run of a long test (a soak or a bench) as its result file states it: when, on which commit of the monorepo, the
 * verdict and a few figures. The text is the one of the file, cut to what a table cell shows.
 *
 * @param kind       {@code soak} or {@code bench}
 * @param name       what ran (« release-12h », « web-suite »)
 * @param commit     the monorepo commit that was measured
 * @param finishedAt {@code null} for a file written before the end
 * @param host       {@code null} when not stated
 * @param headline   one line, 120 characters at most, possibly empty
 * @param figures    6 at most
 * @param report     an http(s) link to the report, {@code null} when absent or not a web link
 * @param version    the Vidocq version the file states, {@code null} when it does not: it wins over the one read from the commit
 */
public record LongRun(String kind, String name, String commit, Instant startedAt, Instant finishedAt, Verdict verdict,
                      String host, String headline, List<Figure> figures, String report, String version) {

    public enum Verdict {
        PASSED, FAILED,
        /** A measure without a pass mark. */
        INFO
    }

    /**
     * A figure: its label, the text shown, the change against the previous run in percent ({@code null} if none), and
     * its number and unit when the file gives them ({@code null} otherwise), which the course over the runs needs.
     */
    public record Figure(String label, String text, Double deltaPct, Double value, String unit) {

        /** A figure without a number. */
        public Figure(String label, String text, Double deltaPct) {
            this(label, text, deltaPct, null, null);
        }
    }

    public LongRun {
        figures = List.copyOf(figures);
    }

    /** Without a stated version. */
    public LongRun(String kind, String name, String commit, Instant startedAt, Instant finishedAt, Verdict verdict,
                   String host, String headline, List<Figure> figures, String report) {
        this(kind, name, commit, startedAt, finishedAt, verdict, host, headline, figures, report, null);
    }
}
