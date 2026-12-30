package io.vidocq.tools.dashboard.live;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.concurrent.atomic.AtomicReference;

/** The current {@link LongTestsSnapshot}, in memory only: rebuilt by the first pass of the loop after a start. */
@ApplicationScoped
public class LongTestsState {

    private final AtomicReference<LongTestsSnapshot> current = new AtomicReference<>(LongTestsSnapshot.WAITING);
    private final ChangeBus bus;

    @Inject
    public LongTestsState(ChangeBus bus) {
        this.bus = bus;
    }

    public LongTestsSnapshot snapshot() {
        return current.get();
    }

    /** Replaces the snapshot, then tells the open tabs. */
    public void set(LongTestsSnapshot snapshot) {
        current.set(snapshot);
        bus.publish(new ChangeEvent.LongTestsChanged());
    }
}
