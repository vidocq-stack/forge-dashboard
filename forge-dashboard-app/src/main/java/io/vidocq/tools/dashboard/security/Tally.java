package io.vidocq.tools.dashboard.security;

/** The findings of one severity: how many, how many are fixed, open, without an issue; the rest was dismissed. */
public record Tally(int findings, int fixed, int open, int noIssue) {

    /** Those still remaining: open, or without an issue. */
    public int remaining() {
        return open + noIssue;
    }
}
