package io.vidocq.tools.dashboard.ui;

/**
 * The six views, toggled in the header; each one's label is the text of {@link #key()}. The security view is the same
 * for every org.
 */
public enum ViewMode {
    PROJECTS, PULLS, CI, COMMITTERS, STATS, SECURITY;

    public String key() {
        return "view." + name();
    }
}
