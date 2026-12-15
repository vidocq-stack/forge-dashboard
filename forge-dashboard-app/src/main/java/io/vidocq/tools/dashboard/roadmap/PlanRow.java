package io.vidocq.tools.dashboard.roadmap;

/** A row of the release plan table of the roadmap file: the version, what it holds and its estimate (or release). */
public record PlanRow(String version, String content, String estimate) {
}
