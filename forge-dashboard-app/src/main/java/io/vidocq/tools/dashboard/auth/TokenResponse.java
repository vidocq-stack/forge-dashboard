package io.vidocq.tools.dashboard.auth;

import java.time.Duration;

/**
 * The tokens of a code exchange or a refresh. The access token is the user's: the dashboard posts their
 * {@code /merge} with it, everything else is read with the service token. A refresh has no id_token.
 *
 * @param expiresIn null when the provider did not say
 */
public record TokenResponse(String idToken, String accessToken, String refreshToken, Duration expiresIn) {

    public TokenResponse(String idToken, String accessToken) {
        this(idToken, accessToken, null, null);
    }

    @Override
    public String toString() {
        return "TokenResponse[idToken=***, accessToken=***, refreshToken=***, expiresIn=" + expiresIn + "]";
    }
}
