package io.vidocq.tools.dashboard.forge;

import io.vidocq.tools.dashboard.domain.CiState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The job a state dot links to: the one that explains the state. */
class CombinedStatusTest {

    private static StatusContext ctx(String name, CiState state, String url) {
        return new StatusContext(name, state, url);
    }

    @Test
    void aRedStateLinksToAFailingJob() {
        var status = new CombinedStatus(CiState.FAILURE, List.of(ctx("a", CiState.SUCCESS, "https://f/a"),
                ctx("b", CiState.PENDING, "https://f/b"), ctx("c", CiState.FAILURE, "https://f/c")));

        assertEquals("https://f/c", status.explainingUrl());
    }

    @Test
    void elseARunningJob() {
        var status = new CombinedStatus(CiState.PENDING, List.of(ctx("a", CiState.SUCCESS, "https://f/a"),
                ctx("b", CiState.PENDING, "https://f/b")));

        assertEquals("https://f/b", status.explainingUrl());
    }

    @Test
    void elseTheFirstJob() {
        var status = new CombinedStatus(CiState.SUCCESS, List.of(ctx("a", CiState.SUCCESS, "https://f/a"),
                ctx("b", CiState.SUCCESS, "https://f/b")));

        assertEquals("https://f/a", status.explainingUrl());
    }

    /** A context without a target (an external status) does not hide the next one that has one. */
    @Test
    void aContextWithoutTargetIsSkipped() {
        var status = new CombinedStatus(CiState.FAILURE, List.of(ctx("a", CiState.FAILURE, null),
                ctx("b", CiState.FAILURE, "https://f/b")));

        assertEquals("https://f/b", status.explainingUrl());
    }

    @Test
    void noContextNoLink() {
        assertNull(new CombinedStatus(CiState.NONE, List.of()).explainingUrl());
    }
}
