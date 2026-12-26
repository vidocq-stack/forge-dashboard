package io.vidocq.tools.dashboard.auth;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.vidocq.tools.dashboard.testing.TestClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Merge button's token life, over real HTTP: a token that expired is refreshed at CodeFloe's token endpoint (a
 * fake server that rotates the refresh token and honours each one once, as CodeFloe does), then the comment goes
 * out with the new access token. {@link ForgeAsUserTest} covers the same decisions with a fake in-process endpoint;
 * this covers the form the dashboard sends, the response it reads and the status codes it maps.
 */
class TokenRefreshOverHttpTest {

    private static final Instant T0 = Instant.parse("2026-12-26T01:00:00Z");

    private final TestClock clock = new TestClock(T0);
    private final List<Map<String, String>> refreshForms = new ArrayList<>();
    private final List<String> comments = new ArrayList<>();

    /** The one refresh token CodeFloe still honours, and the one access token it still accepts. */
    private String validRefresh = "refresh-0";
    private String validAccess = "access-0";
    private int rotation;
    /** CodeFloe turns down every access token, whatever it is. */
    private boolean rejectEveryAccessToken;

    private HttpServer server;
    private ForgeAsUser forge;
    private HttpTokenEndpoint endpoint;

    @BeforeEach
    void startFakeCodeFloe() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/login/oauth/access_token", this::tokenEndpoint);
        server.createContext("/api/v1/repos/Vidocq/vidocq/issues/7/comments", this::commentEndpoint);
        server.start();
        URI issuer = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        OidcSettings settings = new OidcSettings(issuer, "cid", "s3cret", URI.create("http://localhost:8080"),
                Set.of("g"), Set.of());
        endpoint = new HttpTokenEndpoint(settings);
        forge = new ForgeAsUser(endpoint, new HttpCommentApi(settings), clock);
    }

    @AfterEach
    void stopFakeCodeFloe() {
        server.stop(0);
    }

    private void tokenEndpoint(HttpExchange exchange) throws IOException {
        Map<String, String> form = form(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        refreshForms.add(form);
        boolean accepted = "POST".equals(exchange.getRequestMethod())
                && "refresh_token".equals(form.get("grant_type"))
                && "cid".equals(form.get("client_id"))
                && "s3cret".equals(form.get("client_secret"))
                && validRefresh.equals(form.get("refresh_token"));
        if (!accepted) {
            reply(exchange, 400, "{\"error\":\"invalid_grant\"}");
            return;
        }
        rotation++;
        validRefresh = "refresh-" + rotation;
        validAccess = "access-" + rotation;
        reply(exchange, 200, "{\"access_token\":\"" + validAccess + "\",\"token_type\":\"bearer\","
                + "\"expires_in\":3600,\"refresh_token\":\"" + validRefresh + "\"}");
    }

    private void commentEndpoint(HttpExchange exchange) throws IOException {
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (rejectEveryAccessToken || !("Bearer " + validAccess).equals(authorization)) {
            reply(exchange, 401, "{\"message\":\"token is expired\"}");
            return;
        }
        comments.add(authorization + " " + body);
        reply(exchange, 201, "{}");
    }

    private static void reply(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static Map<String, String> form(String body) {
        Map<String, String> form = new LinkedHashMap<>();
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            form.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return form;
    }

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

    /** CodeFloe's token lives an hour: signed in at T0, the access token is stale when the button is used later. */
    private Holder signedInAtT0() {
        return new Holder(new UserToken(validAccess, validRefresh, T0.plus(Duration.ofHours(1))));
    }

    @Test
    void anExpiredTokenIsRefreshedThenTheCommentIsPosted() {
        Holder holder = signedInAtT0();
        clock.advance(Duration.ofMinutes(61));

        ForgeAsUser.Outcome outcome = forge.comment(holder, "Vidocq", "vidocq", 7, "/merge");

        assertEquals(ForgeAsUser.Outcome.POSTED, outcome);
        assertEquals(1, refreshForms.size());
        assertEquals(Map.of("grant_type", "refresh_token", "refresh_token", "refresh-0", "client_id", "cid",
                "client_secret", "s3cret"), refreshForms.get(0));
        assertEquals(List.of("Bearer access-1 {\"body\":\"/merge\"}"), comments);
        assertEquals("access-1", holder.token.accessToken());
        assertEquals("refresh-1", holder.token.refreshToken());
        assertEquals(clock.instant().plus(Duration.ofHours(1)), holder.token.expiresAt());
    }

    /** A token that still has more than its margin is used as it is: no call to the token endpoint. */
    @Test
    void aFreshTokenIsNotRefreshed() {
        Holder holder = signedInAtT0();
        clock.advance(Duration.ofMinutes(30));

        assertEquals(ForgeAsUser.Outcome.POSTED, forge.comment(holder, "Vidocq", "vidocq", 7, "/merge"));

        assertEquals(List.of(), refreshForms);
        assertEquals(List.of("Bearer access-0 {\"body\":\"/merge\"}"), comments);
    }

    /** The refresh token works once: the one the first refresh returned must serve the next hour's refresh. */
    @Test
    void theRotatedRefreshTokenServesTheNextRefresh() {
        Holder holder = signedInAtT0();
        clock.advance(Duration.ofMinutes(61));
        assertEquals(ForgeAsUser.Outcome.POSTED, forge.comment(holder, "Vidocq", "vidocq", 7, "/merge"));

        clock.advance(Duration.ofMinutes(61));
        assertEquals(ForgeAsUser.Outcome.POSTED, forge.comment(holder, "Vidocq", "vidocq", 7, "/merge"));

        assertEquals(List.of("refresh-0", "refresh-1"),
                refreshForms.stream().map(f -> f.get("refresh_token")).toList());
        assertEquals("Bearer access-2 {\"body\":\"/merge\"}", comments.get(1));
        assertEquals("refresh-2", holder.token.refreshToken());
    }

    /** A refresh token already spent (a session that kept the old one) is refused: sign in again, token dropped. */
    @Test
    void aSpentRefreshTokenMeansSignInAgain() {
        Holder spent = signedInAtT0();
        Holder winner = signedInAtT0();
        clock.advance(Duration.ofMinutes(61));
        assertEquals(ForgeAsUser.Outcome.POSTED, forge.comment(winner, "Vidocq", "vidocq", 7, "/merge"));

        assertEquals(ForgeAsUser.Outcome.SIGN_IN_AGAIN, forge.comment(spent, "Vidocq", "vidocq", 7, "/merge"));

        assertNull(spent.token);
        assertEquals(1, comments.size());
    }

    /**
     * CodeFloe turns down an access token the dashboard still thought fresh (revoked, or its clock is ahead): the
     * refresh token is spent once, and the comment is posted again with the new access token.
     */
    @Test
    void anAccessTokenCodeFloeRejectsIsRefreshedAndTheCommentSentAgain() {
        Holder holder = signedInAtT0();
        clock.advance(Duration.ofMinutes(10));
        validAccess = "access-revoked-at-codefloe";

        assertEquals(ForgeAsUser.Outcome.POSTED, forge.comment(holder, "Vidocq", "vidocq", 7, "/merge"));

        assertEquals(1, refreshForms.size());
        assertEquals(List.of("Bearer access-1 {\"body\":\"/merge\"}"), comments);
        assertEquals("refresh-1", holder.token.refreshToken());
    }

    /** Refreshed once, rejected again: the user signs in again, and the dashboard does not loop on the endpoint. */
    @Test
    void anAccessTokenRejectedAfterItsRefreshMeansSignInAgain() {
        Holder holder = signedInAtT0();
        clock.advance(Duration.ofMinutes(10));
        rejectEveryAccessToken = true;

        assertEquals(ForgeAsUser.Outcome.SIGN_IN_AGAIN, forge.comment(holder, "Vidocq", "vidocq", 7, "/merge"));

        assertEquals(1, refreshForms.size());
        assertEquals(List.of(), comments);
        assertNull(holder.token);
    }

    /** A rejected access token whose refresh token is spent too: nothing left to try. */
    @Test
    void aRejectedAccessTokenWithASpentRefreshTokenMeansSignInAgain() {
        Holder holder = new Holder(new UserToken("revoked", "spent", T0.plus(Duration.ofHours(1))));

        assertEquals(ForgeAsUser.Outcome.SIGN_IN_AGAIN, forge.comment(holder, "Vidocq", "vidocq", 7, "/merge"));

        assertEquals(List.of(), comments);
        assertNull(holder.token);
    }

    /** What the logs say when a refresh is refused: CodeFloe's error code, never a token nor the client secret. */
    @Test
    void aRefusedRefreshNamesTheErrorCodeAndLeaksNoSecret() {
        IllegalStateException refused = assertThrows(IllegalStateException.class, () -> endpoint.refresh("spent-token"));

        assertTrue(refused.getMessage().contains("400"), refused.getMessage());
        assertTrue(refused.getMessage().contains("invalid_grant"), refused.getMessage());
        assertFalse(refused.getMessage().contains("spent-token") || refused.getMessage().contains("s3cret"));
    }

    /** The token endpoint cannot be reached: no token to be had, the user signs in again. */
    @Test
    void aTokenEndpointThatIsDownMeansSignInAgain() {
        Holder holder = signedInAtT0();
        clock.advance(Duration.ofMinutes(61));
        server.stop(0);

        assertEquals(ForgeAsUser.Outcome.SIGN_IN_AGAIN, forge.comment(holder, "Vidocq", "vidocq", 7, "/merge"));

        assertNull(holder.token);
    }
}
