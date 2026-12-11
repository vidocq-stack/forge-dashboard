package io.vidocq.tools.dashboard.live;

import io.vidocq.tools.dashboard.auth.ForgeAsUser;
import io.vidocq.tools.dashboard.auth.TokenHolder;
import io.vidocq.tools.dashboard.domain.CiState;
import io.vidocq.tools.dashboard.sonar.GateStatus;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The « Merge » button: a {@code /merge} comment, posted as the signed-in user, which the repository's merge-bot
 * answers (it checks that the user may merge, rebases, re-signs and merges). Offered on a pull request ready to
 * merge, once per head: a second click, by anyone, waits for a new head or for {@link #HOLD}.
 */
@ApplicationScoped
public class MergeRequests {

    /** How long a /merge holds the button of its pull request, for the same head. */
    public static final Duration HOLD = Duration.ofMinutes(15);
    static final String COMMENT = "/merge";

    /** What became of a click. */
    public enum Outcome {
        SENT, ALREADY_ASKED, NOT_READY, SIGN_IN_AGAIN, FORBIDDEN, FAILED
    }

    private record Asked(String headSha, Instant at) {
    }

    private final ForgeAsUser forge;
    private final LiveState live;
    private final Clock clock;
    /** "org/repo#n" → the head it was asked for, and when. */
    private final Map<String, Asked> asked = new ConcurrentHashMap<>();

    @Inject
    public MergeRequests(ForgeAsUser forge, LiveState live, Clock clock) {
        this.forge = forge;
        this.live = live;
        this.clock = clock;
    }

    /**
     * Ready to merge: the repository has a merge-bot, the pull request is not a draft, its CI is green, and its
     * Sonar gate passed (or the repository has no Sonar project: a null gate).
     */
    public boolean ready(String org, PullView pull) {
        return live.hasMergeBot(org, pull.repo()) && !pull.draft() && pull.state() == CiState.SUCCESS
                && (pull.sonarGate() == null || pull.sonarGate() == GateStatus.OK);
    }

    /** A /merge was posted for this head of the pull request less than {@link #HOLD} ago. */
    public boolean asked(String org, PullView pull) {
        return holds(asked.get(key(org, pull)), pull, clock.instant());
    }

    private static boolean holds(Asked a, PullView pull, Instant now) {
        return a != null && a.headSha() != null && a.headSha().equals(pull.headSha())
                && now.isBefore(a.at().plus(HOLD));
    }

    /** Posts {@code /merge} on the pull request as the holder's user, if it is still ready and not asked yet. */
    public Outcome ask(TokenHolder holder, String org, PullView pull) {
        if (!ready(org, pull)) {
            return Outcome.NOT_READY;
        }
        String key = key(org, pull);
        Instant now = clock.instant();
        Asked mine = new Asked(pull.headSha(), now);
        // taken before the post, so that two clicks at once post once; given back if CodeFloe refuses
        Asked held = asked.compute(key, (k, a) -> holds(a, pull, now) ? a : mine);
        if (held != mine) {
            return Outcome.ALREADY_ASKED;
        }
        ForgeAsUser.Outcome outcome = forge.comment(holder, org, pull.repo(), pull.number(), COMMENT);
        if (outcome != ForgeAsUser.Outcome.POSTED) {
            asked.remove(key, mine);
        }
        return switch (outcome) {
            case POSTED -> Outcome.SENT;
            case SIGN_IN_AGAIN -> Outcome.SIGN_IN_AGAIN;
            case FORBIDDEN -> Outcome.FORBIDDEN;
            case FAILED -> Outcome.FAILED;
        };
    }

    private static String key(String org, PullView pull) {
        return org + "/" + pull.repo() + "#" + pull.number();
    }
}
