package io.vidocq.tools.dashboard.collect;

/** What became of a request for an immediate pass of a loop ({@link CollectorScheduler#rescanPulls}). */
public enum Rescan {
    /** A pass for the organisation is on its way. */
    STARTED,
    /** A pass is already under way: it will bring the news. */
    RUNNING,
    /** The last one is too recent, or CodeFloe asked to wait (rate limit). */
    TOO_SOON,
    /** The collection does not run. */
    OFF
}
