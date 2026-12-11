package io.vidocq.tools.dashboard.auth;

import io.vidocq.tools.dashboard.testing.TestClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** A comment posted with the signed-in user's own token, refreshed when it is about to expire. */
class ForgeAsUserTest {

    private static final Instant T0 = Instant.parse("2026-12-11T12:00:00Z");

    private final TestClock clock = new TestClock(T0);
    private final List<String> posted = new ArrayList<>();
    private final List<String> refreshed = new ArrayList<>();
    private int status = 201;
    private RuntimeException refreshFailure;

    private final CommentApi api = (accessToken, org, repo, number, body) -> {
        posted.add(accessToken + " " + org + "/" + repo + "#" + number + " " + body);
        return status;
    };
    private final TokenEndpoint tokens = new TokenEndpoint() {
        @Override
        public TokenResponse exchange(String code, String codeVerifier, java.net.URI redirectUri) {
            throw new AssertionError("no exchange");
        }

        @Override
        public TokenResponse refresh(String refreshToken) {
            refreshed.add(refreshToken);
            if (refreshFailure != null) {
                throw refreshFailure;
            }
            return new TokenResponse(null, "new-access", "new-refresh", Duration.ofHours(1));
        }
    };
    private final ForgeAsUser forge = new ForgeAsUser(tokens, api, clock);

    /** The session's token, as a holder sees it. */
    private static final class Holder implements TokenHolder {
        UserToken token;

        Holder(UserToken token) {
            this.token = token;
        }

        @Override
        public UserToken get() {
            return token;
        }

        @Override
        public void set(UserToken token) {
            this.token = token;
        }
    }

    @Test
    void postsWithTheUsersToken() {
        Holder holder = new Holder(new UserToken("access", "refresh", T0.plus(Duration.ofMinutes(30))));

        assertEquals(ForgeAsUser.Outcome.POSTED, forge.comment(holder, "Vidocq", "vauban", 12, "/merge"));

        assertEquals(List.of("access Vidocq/vauban#12 /merge"), posted);
        assertEquals(List.of(), refreshed);
    }

    /** A token about to expire is refreshed first; the new one, refresh token included, replaces it. */
    @Test
    void refreshesAnExpiringToken() {
        Holder holder = new Holder(new UserToken("access", "refresh", T0.plusSeconds(30)));

        assertEquals(ForgeAsUser.Outcome.POSTED, forge.comment(holder, "Vidocq", "vauban", 12, "/merge"));

        assertEquals(List.of("refresh"), refreshed);
        assertEquals(List.of("new-access Vidocq/vauban#12 /merge"), posted);
        assertEquals(new UserToken("new-access", "new-refresh", T0.plus(Duration.ofHours(1))), holder.token);
    }

    /** No token in the session, a refresh refused, or a token CodeFloe rejects: the user signs in again. */
    @Test
    void signInAgain() {
        assertEquals(ForgeAsUser.Outcome.SIGN_IN_AGAIN, forge.comment(new Holder(null), "Vidocq", "vauban", 1, "/merge"));

        refreshFailure = new IllegalStateException("400");
        Holder expired = new Holder(new UserToken("access", "refresh", T0.minusSeconds(1)));
        assertEquals(ForgeAsUser.Outcome.SIGN_IN_AGAIN, forge.comment(expired, "Vidocq", "vauban", 1, "/merge"));
        assertNull(expired.token, "a refresh token used once is gone");

        status = 401;
        Holder rejected = new Holder(new UserToken("access", "refresh", T0.plus(Duration.ofMinutes(30))));
        assertEquals(ForgeAsUser.Outcome.SIGN_IN_AGAIN, forge.comment(rejected, "Vidocq", "vauban", 1, "/merge"));
    }

    @Test
    void forbiddenOrFailed() {
        Holder holder = new Holder(new UserToken("access", "refresh", T0.plus(Duration.ofMinutes(30))));
        status = 403;
        assertEquals(ForgeAsUser.Outcome.FORBIDDEN, forge.comment(holder, "Vidocq", "vauban", 1, "/merge"));
        status = 404;
        assertEquals(ForgeAsUser.Outcome.FORBIDDEN, forge.comment(holder, "Vidocq", "vauban", 1, "/merge"));
        status = 502;
        assertEquals(ForgeAsUser.Outcome.FAILED, forge.comment(holder, "Vidocq", "vauban", 1, "/merge"));
    }
}
