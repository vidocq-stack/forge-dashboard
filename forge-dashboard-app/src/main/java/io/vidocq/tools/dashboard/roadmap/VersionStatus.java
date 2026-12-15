package io.vidocq.tools.dashboard.roadmap;

/**
 * Where a version stands: {@code RELEASED} (its tag exists), {@code COMPLETE} (every issue closed, not released),
 * {@code IN_PROGRESS} (some closed), {@code PLANNED} (none closed), {@code BACKLOG} (a milestone that is no version).
 */
public enum VersionStatus {
    RELEASED, COMPLETE, IN_PROGRESS, PLANNED, BACKLOG
}
