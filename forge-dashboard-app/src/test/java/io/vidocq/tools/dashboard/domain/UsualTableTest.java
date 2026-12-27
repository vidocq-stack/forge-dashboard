package io.vidocq.tools.dashboard.domain;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** A running job is measured against the runner it runs on; without history there, against the job's. */
class UsualTableTest {

    private final UsualTable table = new UsualTable(
            Map.of(new JobKey("vidocq", "producer"), Duration.ofMinutes(13)),
            Map.of(new JobRunnerKey("vidocq", "producer", 1L), Duration.ofMinutes(12),
                    new JobRunnerKey("vidocq", "producer", 2L), Duration.ofMinutes(53)));

    @Test
    void theRunnersOwnHistoryWins() {
        assertEquals(Duration.ofMinutes(12), table.of("vidocq", "producer", 1L));
        assertEquals(Duration.ofMinutes(53), table.of("vidocq", "producer", 2L));
    }

    /** A runner with fewer than three runs of the job yet: the job's usual duration, better than none. */
    @Test
    void aRunnerWithoutHistoryFallsBackToTheJobs() {
        assertEquals(Duration.ofMinutes(13), table.of("vidocq", "producer", 3L));
        assertEquals(Duration.ofMinutes(13), table.of("vidocq", "producer", null));
    }

    @Test
    void aJobWithoutAnyHistoryHasNone() {
        assertNull(table.of("vidocq", "lint", 1L));
        assertNull(table.of("vauban", "producer", 1L));
    }
}
