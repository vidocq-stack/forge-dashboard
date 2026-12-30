package io.vidocq.tools.dashboard.live;

import io.vidocq.tools.dashboard.domain.FuzzRun;
import io.vidocq.tools.dashboard.domain.LongRun;

import java.time.Instant;
import java.util.List;

/**
 * What the long tests tab shows, immutable: replaced as a whole by the long tests loop. Newest first in each list.
 *
 * @param status  see {@link Status}
 * @param repo    the repository the soak and bench files are read from, « owner/name »; {@code null} before the first pass
 * @param monorepo the repository whose commits the runs name, « owner/name », for the links to them
 * @param soaks   the latest soak results
 * @param benches the latest bench results
 * @param fuzz    the latest runs of the nightly fuzz job
 * @param readAt  when the last pass ended
 */
public record LongTestsSnapshot(Status status, String repo, String monorepo, List<LongRun> soaks,
                                List<LongRun> benches, List<FuzzRun> fuzz, Instant readAt) {

    public enum Status {
        /** No pass ended yet. */
        WAITING,
        /** The token cannot read the results repository; the fuzz runs are still shown. */
        NO_ACCESS,
        READY
    }

    public static final LongTestsSnapshot WAITING =
            new LongTestsSnapshot(Status.WAITING, null, null, List.of(), List.of(), List.of(), null);

    public LongTestsSnapshot {
        soaks = List.copyOf(soaks);
        benches = List.copyOf(benches);
        fuzz = List.copyOf(fuzz);
    }
}
