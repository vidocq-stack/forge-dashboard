package io.vidocq.tools.dashboard.live;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.concurrent.atomic.AtomicReference;

/** The current {@link SecuritySnapshot}, in memory only: rebuilt by the first pass of the loop after a start. */
@ApplicationScoped
public class SecurityState {

    private final AtomicReference<SecuritySnapshot> current = new AtomicReference<>(SecuritySnapshot.WAITING);
    private final ChangeBus bus;

    @Inject
    public SecurityState(ChangeBus bus) {
        this.bus = bus;
    }

    public SecuritySnapshot snapshot() {
        return current.get();
    }

    /** Replaces the snapshot, then tells the open tabs. */
    public void set(SecuritySnapshot snapshot) {
        current.set(snapshot);
        bus.publish(new ChangeEvent.SecurityChanged());
    }
}
