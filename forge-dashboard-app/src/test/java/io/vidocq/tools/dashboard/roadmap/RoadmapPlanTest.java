package io.vidocq.tools.dashboard.roadmap;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoadmapPlanTest {

    private static final String FILE = """
            # Roadmap

            ## Release plan

            | Version | Content | Estimate |
            |---|---|---|
            | **0.4.0-RC1 — first** | Runtime and extensions | released |
            | **0.4.0 — stable** | The rest | released on 2026-11-24 |
            | **0.5.0 — more** | Things | released on 2026-12-01 |
            | **1.0.0-RC1** | Candidate | Q1 2027 |
            | **1.0.x — fixes** | Patches | continuous |

            Other text | with a pipe.
            """;

    @Test
    void theRowsOfTheTableAreRead() {
        List<PlanRow> rows = RoadmapPlan.parse(FILE);
        assertEquals(List.of("0.4.0-RC1", "0.4.0", "0.5.0", "1.0.0-RC1", "1.0.x"),
                rows.stream().map(PlanRow::version).toList());
        assertEquals("The rest", rows.get(1).content());
        assertEquals("released on 2026-11-24", rows.get(1).estimate());
    }

    @Test
    void aFileWithoutTableGivesNoRow() {
        assertTrue(RoadmapPlan.parse("# Nothing here\n\n| a | b |\n").isEmpty());
        assertTrue(RoadmapPlan.parse("").isEmpty());
    }
}
