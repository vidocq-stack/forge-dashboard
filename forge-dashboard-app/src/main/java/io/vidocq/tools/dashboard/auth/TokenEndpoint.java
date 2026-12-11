package io.vidocq.tools.dashboard.auth;

import java.net.URI;

/** The provider's token endpoint: exchanges an authorization code, refreshes. Fails with an unchecked exception. */
public interface TokenEndpoint {

    TokenResponse exchange(String code, String codeVerifier, URI redirectUri);

    /** A new access token for a refresh token, which is then spent. */
    default TokenResponse refresh(String refreshToken) {
        throw new UnsupportedOperationException("refresh");
    }
}
