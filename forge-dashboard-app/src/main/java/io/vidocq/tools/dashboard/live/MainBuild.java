package io.vidocq.tools.dashboard.live;

import java.time.Duration;
import java.time.Instant;

/** The last build of a default branch: when it started and, once it is over, when it stopped (null: it runs). */
public record MainBuild(Instant started, Instant stopped) {

    public boolean running() {
        return stopped == null;
    }

    /** How long it took, or has been running at {@code now}. */
    public Duration duration(Instant now) {
        return Duration.between(started, running() ? now : stopped);
    }
}
