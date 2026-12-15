package io.vidocq.tools.dashboard.ui.model;

import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.roadmap.RoadmapVersion;
import io.vidocq.tools.dashboard.roadmap.RoadmapWarning;

import java.time.Instant;
import java.time.ZoneOffset;

/** The texts of the roadmap tab, from a {@link io.vidocq.tools.dashboard.roadmap.RoadmapReport}. */
public final class RoadmapModel {

    private static final String NONE = "—";

    private RoadmapModel() {
    }

    /** « 59 % », « — » when there are too few issues to say. */
    public static String percent(RoadmapVersion v) {
        return v.percent() == null ? NONE : v.percent() + " %";
    }

    /** « 2/4 »: the issues closed over all of them. */
    public static String counts(RoadmapVersion v) {
        return v.done() + "/" + v.total();
    }

    /** The release date; for a version not released, its due date; « — » for none. */
    public static String date(RoadmapVersion v) {
        Instant at = v.releasedAt() != null ? v.releasedAt() : v.milestone().dueOn();
        return at == null ? NONE : at.atZone(ZoneOffset.UTC).toLocalDate().toString();
    }

    /** What a disagreement says, to act on it. */
    public static String warning(RoadmapWarning w, Messages m) {
        return m.text("roadmap.warning." + w.kind().name(), w.version(), w.detail());
    }
}
