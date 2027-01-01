package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.live.ChangeBus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoryWatchTest {

    private static final long MB = 1024 * 1024;

    /** One line, every figure in MB, so that a leak reads off a grep of the log. */
    @Test
    void theLineGivesEveryFigureInMegabytes() {
        var reading = new MemoryWatch.Reading(300 * MB, 120 * MB, 700 * MB, 160 * MB, 20 * MB, 95, 11_000, 4, 7, 12, 340);

        assertEquals("Memory: heap 300 MB (700 MB max), kept after GC 120 MB, non-heap 160 MB, direct buffers 20 MB, "
                + "threads 95, classes 11000, open pages 4, GC 7 (12 ms), collected 340 ms of CPU",
                MemoryWatch.format(reading).replace("  ", " "));
    }

    /** No pool has been collected yet: the figure is unknown, not a misleading zero. */
    @Test
    void aHeapNeverCollectedHasNoRetainedFigure() {
        var reading = new MemoryWatch.Reading(300 * MB, -1, 700 * MB, 160 * MB, 0, 95, 11_000, 0, 0, 0, 0);

        assertTrue(MemoryWatch.format(reading).contains("kept after GC n/a"), MemoryWatch.format(reading));
    }

    /** The reading is taken from the running JVM: the heap is used, the threads are counted, the pages come from the bus. */
    @Test
    void theReadingComesFromTheRunningJvm() {
        ChangeBus bus = new ChangeBus();
        var registration = bus.subscribe(event -> {
        });

        MemoryWatch.Reading reading = new MemoryWatch(bus).read();

        assertTrue(reading.heapUsed() > 0);
        assertTrue(reading.heapMax() >= reading.heapUsed() || reading.heapMax() < 0);
        assertTrue(reading.threads() > 0);
        assertEquals(1, reading.openPages());
        registration.remove();
        assertEquals(0, new MemoryWatch(bus).read().openPages());
    }
}
