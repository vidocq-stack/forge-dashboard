package io.vidocq.tools.dashboard.security;

/**
 * The colour of a row of the security tab: the worst severity still remaining (open, or without an issue) among the
 * findings of what was scanned. A critical counts as a high. Never scanned: neutral, whatever its findings.
 */
public enum Remaining {
    REMAINING_HIGH, REMAINING_MEDIUM, REMAINING_LOW, CLEAN, NOT_SCANNED;

    public static Remaining of(boolean scanned, Remainder remainder) {
        if (!scanned) {
            return NOT_SCANNED;
        }
        if (remainder.critical() + remainder.high() > 0) {
            return REMAINING_HIGH;
        }
        if (remainder.medium() > 0) {
            return REMAINING_MEDIUM;
        }
        return remainder.low() > 0 ? REMAINING_LOW : CLEAN;
    }
}
