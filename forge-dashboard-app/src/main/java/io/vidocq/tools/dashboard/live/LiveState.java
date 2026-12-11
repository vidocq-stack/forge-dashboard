package io.vidocq.tools.dashboard.live;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;

/** The current snapshot of each organisation, replaced atomically by the loops. */
@ApplicationScoped
public class LiveState {

    private final Map<String, AtomicReference<OrgSnapshot>> snapshots = new ConcurrentHashMap<>();
    /** "org/repo" of the repositories whose merge-bot answers {@code /merge}. */
    private final Set<String> mergeBots = ConcurrentHashMap.newKeySet();
    private final ChangeBus bus;

    @Inject
    public LiveState(ChangeBus bus) {
        this.bus = bus;
    }

    /** The current snapshot, {@link OrgSnapshot#empty} for an organisation not collected yet. */
    public OrgSnapshot snapshot(String org) {
        AtomicReference<OrgSnapshot> ref = snapshots.get(org);
        return ref == null ? OrgSnapshot.empty(org) : ref.get();
    }

    /** Whether {@code /merge} in a comment of a pull request of the repository starts its merge-bot. */
    public boolean hasMergeBot(String org, String repo) {
        return mergeBots.contains(org + "/" + repo);
    }

    /** Set by the pull requests loop, from the repository's workflows. */
    public void mergeBot(String org, String repo, boolean present) {
        if (present) {
            mergeBots.add(org + "/" + repo);
        } else {
            mergeBots.remove(org + "/" + repo);
        }
    }

    /** Replaces the snapshot of {@code org} with {@code change} applied to it, then publishes {@code event}. */
    public void update(String org, UnaryOperator<OrgSnapshot> change, ChangeEvent event) {
        snapshots.computeIfAbsent(org, o -> new AtomicReference<>(OrgSnapshot.empty(o))).updateAndGet(change);
        bus.publish(event);
    }
}
