package io.vidocq.tools.dashboard.live;

import io.vidocq.tools.dashboard.auth.CommentApi;
import io.vidocq.tools.dashboard.auth.ForgeAsUser;
import io.vidocq.tools.dashboard.auth.TokenEndpoint;
import io.vidocq.tools.dashboard.auth.TokenHolder;
import io.vidocq.tools.dashboard.auth.UserToken;
import io.vidocq.tools.dashboard.domain.CiState;
import io.vidocq.tools.dashboard.sonar.GateStatus;
import io.vidocq.tools.dashboard.testing.TestClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The « Merge » button's rules: which pull request may get a /merge, and only once. */
class MergeRequestsTest {

    private static final Instant T0 = Instant.parse("2026-12-11T12:00:00Z");

    private final TestClock clock = new TestClock(T0);
    private final LiveState live = new LiveState(new ChangeBus());
    private final List<String> posted = new ArrayList<>();
    private int status = 201;
    private final CommentApi api = (token, org, repo, number, body) -> {
        posted.add(org + "/" + repo + "#" + number + " " + body);
        return status;
    };
    private final TokenEndpoint tokens = (code, verifier, uri) -> {
        throw new AssertionError();
    };
    private final MergeRequests merges = new MergeRequests(new ForgeAsUser(tokens, api, clock), live, clock);
    private final TokenHolder holder = new TokenHolder() {
        private UserToken token = new UserToken("access", "refresh", T0.plus(Duration.ofMinutes(30)));

        @Override
        public UserToken get() {
            return token;
        }

        @Override
        public void set(UserToken token) {
            this.token = token;
        }
    };

    private static PullView pull(String title, CiState state, GateStatus gate) {
        return new PullView("vauban", 12, title, "yblazart", "h12", state, List.of(), gate,
                "https://codefloe.com/Vidocq/vauban/pulls/12", T0);
    }

    /** Ready: a merge-bot in the repository, not a draft, CI green, the gate passed or no Sonar for it. */
    @Test
    void readyToMerge() {
        live.mergeBot("Vidocq", "vauban", true);

        assertTrue(merges.ready("Vidocq", pull("feat: x", CiState.SUCCESS, GateStatus.OK)));
        assertTrue(merges.ready("Vidocq", pull("feat: x", CiState.SUCCESS, null)), "no Sonar for the repository");
        assertFalse(merges.ready("Vidocq", pull("[WIP] feat: x", CiState.SUCCESS, GateStatus.OK)), "a draft");
        assertFalse(merges.ready("Vidocq", pull("feat: x", CiState.PENDING, GateStatus.OK)), "CI running");
        assertFalse(merges.ready("Vidocq", pull("feat: x", CiState.FAILURE, GateStatus.OK)), "CI red");
        assertFalse(merges.ready("Vidocq", pull("feat: x", CiState.SUCCESS, GateStatus.ERROR)), "gate red");
        assertFalse(merges.ready("Vidocq", pull("feat: x", CiState.SUCCESS, GateStatus.NONE)), "not analysed yet");

        live.mergeBot("Vidocq", "vauban", false);
        assertFalse(merges.ready("Vidocq", pull("feat: x", CiState.SUCCESS, GateStatus.OK)), "no merge-bot");
    }

    /** One /merge per head: a second click, by anyone, waits for a new head or for 15 minutes. */
    @Test
    void askedOncePerHead() {
        live.mergeBot("Vidocq", "vauban", true);
        PullView ready = pull("feat: x", CiState.SUCCESS, GateStatus.OK);

        assertEquals(MergeRequests.Outcome.SENT, merges.ask(holder, "Vidocq", ready));
        assertTrue(merges.asked("Vidocq", ready));
        assertEquals(MergeRequests.Outcome.ALREADY_ASKED, merges.ask(holder, "Vidocq", ready));
        assertEquals(List.of("Vidocq/vauban#12 /merge"), posted);

        clock.advance(MergeRequests.HOLD.plusSeconds(1));
        assertFalse(merges.asked("Vidocq", ready));
        assertEquals(MergeRequests.Outcome.SENT, merges.ask(holder, "Vidocq", ready));
        assertEquals(2, posted.size());
    }

    /** A pull request no longer ready when clicked (its CI went red since the page was drawn) gets nothing. */
    @Test
    void notReadyGetsNothing() {
        live.mergeBot("Vidocq", "vauban", true);
        assertEquals(MergeRequests.Outcome.NOT_READY,
                merges.ask(holder, "Vidocq", pull("feat: x", CiState.FAILURE, GateStatus.OK)));
        assertEquals(List.of(), posted);
    }

    /** CodeFloe refused: nothing is held, the user may try again. */
    @Test
    void aRefusalHoldsNothing() {
        live.mergeBot("Vidocq", "vauban", true);
        PullView ready = pull("feat: x", CiState.SUCCESS, GateStatus.OK);
        status = 403;

        assertEquals(MergeRequests.Outcome.FORBIDDEN, merges.ask(holder, "Vidocq", ready));
        assertFalse(merges.asked("Vidocq", ready));
    }
}
