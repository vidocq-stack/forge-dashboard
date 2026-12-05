package io.vidocq.tools.dashboard.forge;

import io.vidocq.tools.dashboard.domain.CiState;

import java.util.List;
import java.util.Optional;

/** The combined status of a ref, and the statuses it combines. */
public record CombinedStatus(CiState state, List<StatusContext> contexts) {

    public CombinedStatus {
        contexts = contexts == null ? List.of() : List.copyOf(contexts);
    }

    /**
     * The page of the job that explains the state: a failing one when there is one, else a running one, else the
     * first; only among the statuses with a target. {@code null} when none has one.
     */
    public String explainingUrl() {
        List<StatusContext> linked = contexts.stream().filter(c -> c.targetUrl() != null).toList();
        return first(linked, CiState.FAILURE)
                .or(() -> first(linked, CiState.PENDING))
                .or(() -> linked.stream().findFirst())
                .map(StatusContext::targetUrl).orElse(null);
    }

    private static Optional<StatusContext> first(List<StatusContext> contexts, CiState state) {
        return contexts.stream().filter(c -> c.state() == state).findFirst();
    }
}
