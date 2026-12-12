package io.vidocq.tools.dashboard.security;

/** The findings still remaining (open, or without an issue), by severity. */
public record Remainder(int critical, int high, int medium, int low) {

    public static final Remainder NONE = new Remainder(0, 0, 0, 0);

    public Remainder plus(Remainder other) {
        return new Remainder(critical + other.critical, high + other.high, medium + other.medium, low + other.low);
    }

    public boolean isEmpty() {
        return critical + high + medium + low == 0;
    }
}
