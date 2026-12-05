package io.vidocq.tools.dashboard.live;

import io.vidocq.tools.dashboard.domain.CiState;
import io.vidocq.tools.dashboard.sonar.SonarMeasures;

import java.time.Instant;
import java.util.List;

/**
 * A repository: the state of its default branch, its last commit, its Sonar measures (null without) and open PRs.
 *
 * @param mainJobUrl the CodeFloe page of the job behind the main state, absolute; null when unknown
 * @param sonarKey   its Sonar project ({@code SonarKeys.keyFor}); null without one
 * @param mainBuild  the last build of the default branch's head; null when unknown
 */
public record RepoView(String name, CiState mainState, String mainSha, String lastCommitTitle, Instant lastCommitAt,
                       SonarMeasures sonar, List<PullView> pulls, String htmlUrl, String mainJobUrl,
                       String sonarKey, MainBuild mainBuild) {

    public RepoView {
        pulls = List.copyOf(pulls);
    }

    /** Without a link to main's job, a Sonar key nor main's build. */
    public RepoView(String name, CiState mainState, String mainSha, String lastCommitTitle, Instant lastCommitAt,
                    SonarMeasures sonar, List<PullView> pulls, String htmlUrl) {
        this(name, mainState, mainSha, lastCommitTitle, lastCommitAt, sonar, pulls, htmlUrl, null, null, null);
    }

    /** The same repository with other Sonar measures and pull requests; the rest is kept. */
    public RepoView withSonar(SonarMeasures sonar, List<PullView> pulls) {
        return new RepoView(name, mainState, mainSha, lastCommitTitle, lastCommitAt, sonar, pulls, htmlUrl,
                mainJobUrl, sonarKey, mainBuild);
    }

    public RepoView withMainJobUrl(String mainJobUrl) {
        return new RepoView(name, mainState, mainSha, lastCommitTitle, lastCommitAt, sonar, pulls, htmlUrl,
                mainJobUrl, sonarKey, mainBuild);
    }

    public RepoView withSonarKey(String sonarKey) {
        return new RepoView(name, mainState, mainSha, lastCommitTitle, lastCommitAt, sonar, pulls, htmlUrl,
                mainJobUrl, sonarKey, mainBuild);
    }

    public RepoView withMainBuild(MainBuild mainBuild) {
        return new RepoView(name, mainState, mainSha, lastCommitTitle, lastCommitAt, sonar, pulls, htmlUrl,
                mainJobUrl, sonarKey, mainBuild);
    }
}
