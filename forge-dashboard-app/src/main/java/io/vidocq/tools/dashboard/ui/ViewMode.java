package io.vidocq.tools.dashboard.ui;

/**
 * The seven views, toggled in the header; each one's label is the text of {@link #key()}. The roadmap and security views are the
 * same for every org.
 */
public enum ViewMode {
    PROJECTS, PULLS, CI, COMMITTERS, STATS, ROADMAP, SECURITY;

    public String key() {
        return "view." + name();
    }
}
