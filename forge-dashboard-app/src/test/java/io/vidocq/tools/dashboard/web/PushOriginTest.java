package io.vidocq.tools.dashboard.web;

import io.vidocq.tools.dashboard.testing.DashboardTest;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The page pushes its updates over a WebSocket. Behind the proxy that ends TLS the connection arrives in clear
 * text while the browser's origin is the public https one: Foy refuses it (403, in production: "origin ... is not
 * allowed") unless {@code vidocq.websocket.allowed-origins} lists it. The origin of the browser is the public URL.
 */
@DashboardTest
class PushOriginTest {

    /** The public URL of the tests, {@code DASHBOARD_PUBLIC_URL} of {@link DashboardTest}. */
    private static final String PUBLIC_URL = "http://localhost:8080";

    @Inject
    @ConfigProperty(name = "vidocq.websocket.allowed-origins")
    String allowedOrigins;

    @Test
    void thePublicUrlIsTheOnlyOriginAllowedToPush() {
        assertEquals(PUBLIC_URL, allowedOrigins);
    }
}
