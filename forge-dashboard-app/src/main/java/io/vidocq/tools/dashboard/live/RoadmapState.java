package io.vidocq.tools.dashboard.live;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.concurrent.atomic.AtomicReference;

/** The current {@link RoadmapSnapshot}, in memory only: rebuilt by the first pass of the loop after a start. */
@ApplicationScoped
public class RoadmapState {

    private final AtomicReference<RoadmapSnapshot> current = new AtomicReference<>(RoadmapSnapshot.WAITING);
    private final ChangeBus bus;

    @Inject
    public RoadmapState(ChangeBus bus) {
        this.bus = bus;
    }

    public RoadmapSnapshot snapshot() {
        return current.get();
    }

    /** Replaces the snapshot, then tells the open tabs. */
    public void set(RoadmapSnapshot snapshot) {
        current.set(snapshot);
        bus.publish(new ChangeEvent.RoadmapChanged());
    }
}
