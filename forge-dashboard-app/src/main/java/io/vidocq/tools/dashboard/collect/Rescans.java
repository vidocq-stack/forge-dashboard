package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.forge.RateLimitedException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/**
 * Immediate passes of a loop for one organisation, on request (the « Rescan » button). They run on the loop's own
 * single-thread executor, so never at the same time as its scheduled pass nor as each other. Guarded against
 * hammering: a request while a pass of the loop runs or waits for that organisation does nothing; one organisation
 * gets one rescan per cooldown; after a rate limit, none until CodeFloe's delay is over.
 */
final class Rescans {

    private static final System.Logger LOG = System.getLogger(Rescans.class.getName());

    private final String name;
    private final Duration cooldown;
    private final Clock clock;
    private final Consumer<String> pass;
    private final Set<String> underWay = new HashSet<>();
    private final Map<String, Instant> last = new HashMap<>();
    private Executor executor;
    private boolean scheduledRunning;
    private Instant limitedUntil = Instant.MIN;

    Rescans(String name, Duration cooldown, Clock clock, Consumer<String> pass) {
        this.name = name;
        this.cooldown = cooldown;
        this.clock = clock;
        this.pass = pass;
    }

    /** The loop's executor: until then, no rescan. */
    synchronized void attach(Executor executor) {
        this.executor = executor;
    }

    /** The loop's scheduled pass, marked as running while it runs; its rate limit holds the rescans too. */
    Runnable scheduled(Runnable tick) {
        return () -> {
            mark(true);
            try {
                tick.run();
            } catch (RateLimitedException limited) {
                limit(limited);
                throw limited;
            } finally {
                mark(false);
            }
        };
    }

    /** Asks for a pass for {@code org} now. */
    synchronized Rescan request(String org) {
        if (executor == null) {
            return Rescan.OFF;
        }
        if (scheduledRunning || underWay.contains(org)) {
            return Rescan.RUNNING;
        }
        Instant now = clock.instant();
        Instant previous = last.get(org);
        if (now.isBefore(limitedUntil) || previous != null && now.isBefore(previous.plus(cooldown))) {
            return Rescan.TOO_SOON;
        }
        underWay.add(org);
        last.put(org, now);
        try {
            executor.execute(() -> run(org));
        } catch (RejectedExecutionException stopping) {
            underWay.remove(org);
            return Rescan.OFF;
        }
        return Rescan.STARTED;
    }

    private void run(String org) {
        try {
            pass.accept(org);
            LOG.log(System.Logger.Level.INFO, "Rescan of " + name + " for " + org + " done");
        } catch (RateLimitedException limited) {
            limit(limited);
            LOG.log(System.Logger.Level.WARNING, "Rescan of " + name + " for " + org + " rate limited, next in "
                    + limited.retryAfter().toSeconds() + " s at the earliest");
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Rescan of " + name + " for " + org + " failed", e);
        } finally {
            synchronized (this) {
                underWay.remove(org);
            }
        }
    }

    private synchronized void limit(RateLimitedException limited) {
        limitedUntil = clock.instant().plus(limited.retryAfter());
    }

    private synchronized void mark(boolean running) {
        scheduledRunning = running;
    }
}
