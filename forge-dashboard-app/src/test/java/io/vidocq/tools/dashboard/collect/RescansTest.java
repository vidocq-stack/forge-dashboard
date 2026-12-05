package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.forge.RateLimitedException;
import io.vidocq.tools.dashboard.testing.TestClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** An immediate pass of a loop for one organisation, asked from the UI. */
class RescansTest {

    private static final Instant T0 = Instant.parse("2026-11-14T12:00:00Z");
    private static final Duration COOLDOWN = Duration.ofSeconds(30);

    private final TestClock clock = new TestClock(T0);
    /** The loop's executor, run by hand. */
    private final List<Runnable> queued = new ArrayList<>();
    private final List<String> passes = new ArrayList<>();

    private Rescans rescans() {
        var rescans = new Rescans("pulls", COOLDOWN, clock, passes::add);
        rescans.attach(queued::add);
        return rescans;
    }

    private void runQueued() {
        List<Runnable> now = List.copyOf(queued);
        queued.clear();
        now.forEach(Runnable::run);
    }

    @Test
    void aRescanRunsOnePassForTheOrgOnTheLoopsExecutor() {
        Rescans rescans = rescans();

        assertEquals(Rescan.STARTED, rescans.request("Vidocq"));
        assertEquals(1, queued.size(), "on the loop's executor, not on the caller's thread");
        runQueued();

        assertEquals(List.of("Vidocq"), passes);
    }

    @Test
    void aSecondRequestWhileOneIsUnderWayDoesNothing() {
        Rescans rescans = rescans();
        rescans.request("Vidocq");
        clock.advance(Duration.ofMinutes(5));

        assertEquals(Rescan.RUNNING, rescans.request("Vidocq"));
        assertEquals(1, queued.size());
    }

    /** The scheduled pass covers every org: a request while it runs would only repeat it. */
    @Test
    void aRequestWhileTheScheduledPassRunsDoesNothing() {
        Rescans rescans = rescans();
        List<Rescan> during = new ArrayList<>();

        rescans.scheduled(() -> during.add(rescans.request("Vidocq"))).run();

        assertEquals(List.of(Rescan.RUNNING), during);
        assertTrue(queued.isEmpty());
        assertEquals(Rescan.STARTED, rescans.request("Vidocq"), "once it is over");
    }

    @Test
    void anotherRescanWaitsForTheCooldown() {
        Rescans rescans = rescans();
        rescans.request("Vidocq");
        runQueued();

        clock.advance(Duration.ofSeconds(29));
        assertEquals(Rescan.TOO_SOON, rescans.request("Vidocq"));
        assertEquals(Rescan.STARTED, rescans.request("VidocqTools"), "the cooldown is the org's");

        clock.advance(Duration.ofSeconds(1));
        assertEquals(Rescan.STARTED, rescans.request("Vidocq"));
    }

    /** A failed pass is logged and frees the org; a rate limit holds every rescan as long as CodeFloe asks. */
    @Test
    void aRateLimitHoldsTheRescansUntilItEnds() {
        var rescans = new Rescans("pulls", COOLDOWN, clock, org -> {
            throw new RateLimitedException(Duration.ofMinutes(10));
        });
        rescans.attach(queued::add);
        rescans.request("Vidocq");
        runQueued();

        clock.advance(Duration.ofMinutes(5));
        assertEquals(Rescan.TOO_SOON, rescans.request("VidocqTools"));
        clock.advance(Duration.ofMinutes(5));
        assertEquals(Rescan.STARTED, rescans.request("VidocqTools"));
    }

    @Test
    void offUntilTheLoopRuns() {
        assertEquals(Rescan.OFF, new Rescans("pulls", COOLDOWN, clock, passes::add).request("Vidocq"));
    }

    /** On the loop's own single-thread executor, a rescan never overlaps a scheduled pass, nor another rescan. */
    @Test
    void neverTwoPassesAtOnce() throws InterruptedException {
        AtomicInteger inPass = new AtomicInteger();
        AtomicInteger overlaps = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(3);
        Runnable pass = () -> {
            if (inPass.incrementAndGet() > 1) {
                overlaps.incrementAndGet();
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            inPass.decrementAndGet();
            done.countDown();
        };
        var executor = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().factory());
        try {
            var rescans = new Rescans("pulls", COOLDOWN, clock, org -> pass.run());
            rescans.attach(executor);
            executor.execute(pass);   // the scheduled pass
            assertEquals(Rescan.STARTED, rescans.request("Vidocq"));
            assertEquals(Rescan.STARTED, rescans.request("VidocqTools"));

            assertTrue(done.await(5, TimeUnit.SECONDS));
            assertEquals(0, overlaps.get());
        } finally {
            executor.shutdownNow();
        }
    }
}
