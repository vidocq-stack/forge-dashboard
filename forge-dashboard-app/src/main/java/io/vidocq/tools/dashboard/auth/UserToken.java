package io.vidocq.tools.dashboard.auth;

import java.io.Serial;
import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;

/**
 * The signed-in user's own CodeFloe token, kept in the HTTP session (never in a log, never sent to the browser): the
 * dashboard posts {@code /merge} with it, as the user. CodeFloe gives it for an hour; its refresh token, valid once,
 * gets the next one.
 *
 * @param expiresAt null when CodeFloe did not say
 */
public record UserToken(String accessToken, String refreshToken, Instant expiresAt) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String ATTR = "dashboard.forgeToken";

    /** Refreshed this long before it expires, so that it does not expire on the way. */
    static final Duration MARGIN = Duration.ofMinutes(1);

    /** The token of a response; null without an access token. */
    static UserToken of(TokenResponse response, Instant now) {
        if (response.accessToken() == null || response.accessToken().isBlank()) {
            return null;
        }
        return new UserToken(response.accessToken(), response.refreshToken(),
                response.expiresIn() == null ? null : now.plus(response.expiresIn()));
    }

    /** Usable now, with the margin. */
    boolean fresh(Instant now) {
        return expiresAt == null || now.plus(MARGIN).isBefore(expiresAt);
    }

    @Override
    public String toString() {
        return "UserToken[accessToken=***, refreshToken=***, expiresAt=" + expiresAt + "]";
    }
}
