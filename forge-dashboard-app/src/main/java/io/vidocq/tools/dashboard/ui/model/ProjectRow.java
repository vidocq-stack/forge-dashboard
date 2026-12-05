package io.vidocq.tools.dashboard.ui.model;

import io.vidocq.tools.dashboard.domain.CiState;
import io.vidocq.tools.dashboard.sonar.GateStatus;

import java.time.Instant;

/**
 * A line of the projects grid: the Sonar figures already formatted, « — » when Sonar has none; {@code error} when the
 * project is one the sort puts first (red main, red pull request other than a draft, failed gate). The PRs ready for
 * review count by state (green, red, running); the drafts, whatever their state, count apart ({@code prWip}).
 *
 * @param mainUrl     the CodeFloe page of the job behind the main state; null: the dot is no link
 * @param locUrl      the Sonar page of the lines of code; null: plain text
 * @param coverageUrl the Sonar page of the coverage; null: plain text
 * @param build       how long the last build of main took; « — » unknown or running
 * @param buildSince  when the last build of main started, while it runs; null otherwise. Its running time is
 *                    {@link ProjectsModel#build}'s: the row stays the same while it runs, the grid is not reloaded
 */
public record ProjectRow(String repo, CiState main, String loc, String tests, String coverage, GateStatus gate,
                         int prGreen, int prRed, int prPending, int prWip, String lastCommit, String htmlUrl,
                         boolean error, String mainUrl, String locUrl, String coverageUrl,
                         String build, Instant buildSince) {

    /** Without links. */
    public ProjectRow(String repo, CiState main, String loc, String tests, String coverage, GateStatus gate,
                      int prGreen, int prRed, int prPending, int prWip, String lastCommit, String htmlUrl,
                      boolean error) {
        this(repo, main, loc, tests, coverage, gate, prGreen, prRed, prPending, prWip, lastCommit, htmlUrl, error,
                null, null, null, ProjectsModel.DASH, null);
    }

    public int pulls() {
        return prGreen + prRed + prPending + prWip;
    }
}
