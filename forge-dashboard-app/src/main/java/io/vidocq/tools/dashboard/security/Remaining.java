package io.vidocq.tools.dashboard.security;

/**
 * The colour of a row of the security tab: the worst severity still remaining (open, or without an issue) among the
 * findings of what was scanned. A critical counts as a high. Never scanned: neutral, whatever its findings. Partly
 * scanned with nothing remaining: neutral too, since what was not scanned is not clean.
 */
public enum Remaining {
    REMAINING_CRITICAL, REMAINING_HIGH, REMAINING_MEDIUM, REMAINING_LOW, CLEAN, PARTIAL, NOT_SCANNED;

    /** {@link #CLEAN} only when everything was scanned. */
    Remaining unlessPartly(boolean complete) {
        return this == CLEAN && !complete ? PARTIAL : this;
    }

    public static Remaining of(boolean scanned, Remainder remainder) {
        if (!scanned) {
            return NOT_SCANNED;
        }
        if (remainder.critical() > 0) {
            return REMAINING_CRITICAL;
        }
        if (remainder.high() > 0) {
            return REMAINING_HIGH;
        }
        if (remainder.medium() > 0) {
            return REMAINING_MEDIUM;
        }
        return remainder.low() > 0 ? REMAINING_LOW : CLEAN;
    }
}
