package io.vidocq.tools.dashboard.ui;

/**
 * The eight views, toggled in the header; each one's label is the text of {@link #key()}. The roadmap, security and tests views are
 * the same for every org.
 */
public enum ViewMode {
    PROJECTS, PULLS, CI, COMMITTERS, STATS, ROADMAP, SECURITY, TESTS;

    public String key() {
        return "view." + name();
    }
}
