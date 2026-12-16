package io.vidocq.tools.dashboard.ui;

import java.util.List;

/**
 * The dashboard's look: its stylesheet, loaded after Lumo by the shell, and the CSS classes and grid parts the views
 * put on their components. Every one of them has a rule in the stylesheet ({@code ThemeTest} checks it).
 */
final class Theme {

    /** Relative to the application's {@code META-INF/resources/}. */
    static final String STYLESHEET = "styles/dashboard.css";

    /** A small rounded label: a Sonar gate, a count of pull requests. */
    static final String PILL = "dash-pill";
    static final String PILL_OK = "dash-pill-ok";
    static final String PILL_ERR = "dash-pill-err";
    static final String PILL_WARN = "dash-pill-warn";
    static final String PILL_PENDING = "dash-pill-pending";
    static final String PILL_ZERO = "dash-pill-zero";
    /** A draft, neutral: neither green nor red. */
    static final String PILL_WIP = "dash-pill-wip";
    /** A component tag of a PR's title, neutral grey. */
    static final String PILL_TAG = "dash-pill-tag";
    /** The row of pills of the PR column. */
    static final String PILLS = "dash-pills";
    /** Secondary text. */
    static final String MUTED = "dash-muted";
    /** The main view's header, ruled from the page. */
    static final String HEADER = "dash-header";
    /** A framed group of buttons, the selected one filled: views, occupancy windows, periods. */
    static final String TOGGLE = "dash-toggle";
    /** A framed box: a runner. */
    static final String CARD = "dash-card";
    /** A button with a long text (a PR's title): short of room, it shrinks to an ellipsis. */
    static final String TITLE = "dash-title";

    /** A name or figure of the security tab with a critical finding still remaining: red. */
    static final String REMAINING_CRITICAL = "dash-remaining-critical";
    /** A high still remaining, the worst: orange. */
    static final String REMAINING_HIGH = "dash-remaining-high";
    /** A medium still remaining, the worst: yellow. */
    static final String REMAINING_MEDIUM = "dash-remaining-medium";
    /** Only lows remaining: grey, never the green of {@link #CLEAN}. */
    static final String REMAINING_LOW = "dash-remaining-low";
    /** Scanned, nothing remaining: green, with a tick. */
    static final String CLEAN = "dash-clean";

    /** A figure of the security tab, the box of one severity: the same for a number, a « — » and an initial. */
    static final String FIGURE = "dash-fig";
    /** A figure of a critical finding: red. */
    static final String FIGURE_CRITICAL = "dash-fig-critical";
    /** A figure of a high finding: orange. */
    static final String FIGURE_HIGH = "dash-fig-high";
    /** A figure of a medium finding: yellow. */
    static final String FIGURE_MEDIUM = "dash-fig-medium";
    /** A figure of a low finding: grey. */
    static final String FIGURE_LOW = "dash-fig-low";

    /** The CSS classes the views use. */
    static final List<String> CLASSES = List.of(PILL, PILL_OK, PILL_ERR, PILL_WARN, PILL_PENDING, PILL_ZERO, PILL_WIP,
            PILL_TAG, PILLS, MUTED, HEADER, TOGGLE, CARD, TITLE, REMAINING_CRITICAL, REMAINING_HIGH, REMAINING_MEDIUM, REMAINING_LOW,
            CLEAN, FIGURE, FIGURE_CRITICAL, FIGURE_HIGH, FIGURE_MEDIUM, FIGURE_LOW);

    /** Cells of a projects grid row in error (red main, red pull request, failed gate). */
    static final String ERROR_ROW = "error";

    /** A profile row of the security tab, which sums up its components. */
    static final String SUMMARY_ROW = "summary";
    /** The total row of the security tab. */
    static final String TOTAL_ROW = "total";

    /** The grid parts the views set. */
    static final List<String> PARTS = List.of(ERROR_ROW, SUMMARY_ROW, TOTAL_ROW);

    private Theme() {
    }
}
