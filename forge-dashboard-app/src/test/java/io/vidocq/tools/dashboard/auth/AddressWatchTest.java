package io.vidocq.tools.dashboard.auth;

import io.vidocq.tools.dashboard.domain.TrustedProxies;
import io.vidocq.tools.dashboard.testing.TestClock;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * When the address log is asked: at the login, and at each request of a session the first time its address changes or
 * after a few minutes (a session lives for days). The proxy's headers are believed from the proxy alone.
 */
class AddressWatchTest {

    private static final Instant T0 = Instant.parse("2026-12-29T09:00:00Z");

    private final TestClock clock = new TestClock(T0);
    private final List<String> asked = new ArrayList<>();
    private boolean failing;

    private final LoginAddresses log = new LoginAddresses() {
        @Override
        public boolean seen(String login, String address, Instant now) {
            if (failing) {
                throw new IllegalStateException("could not insert " + address);
            }
            asked.add(login + " " + address + " " + now);
            return true;
        }
    };
    private final AddressWatch watch = new AddressWatch(log, TrustedProxies.parse("172.20.0.0/16"), clock);
    private final DashboardUser yann = new DashboardUser("yann", "Yann", null, Set.of(), true);

    /** A request from {@code peer}, with these headers; the session keeps its attributes in a map. */
    private static HttpServletRequest request(String peer, Map<String, String> headers) {
        return (HttpServletRequest) Proxy.newProxyInstance(AddressWatchTest.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getRemoteAddr" -> peer;
                    case "getHeader" -> headers.get((String) args[0]);
                    case "getHeaders" -> Collections.enumeration(
                            headers.get((String) args[0]) == null ? List.of() : List.of(headers.get((String) args[0])));
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static HttpSession session() {
        Map<String, Object> attributes = new HashMap<>();
        return (HttpSession) Proxy.newProxyInstance(AddressWatchTest.class.getClassLoader(),
                new Class<?>[]{HttpSession.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getAttribute" -> attributes.get((String) args[0]);
                    case "setAttribute" -> attributes.put((String) args[0], args[1]);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static HttpServletRequest viaProxy(String client) {
        return request("172.20.0.2", Map.of("X-Forwarded-For", client));
    }

    @Test
    void theLoginRecordsTheAddressBehindTheProxy() {
        watch.atLogin(viaProxy("203.0.113.9"), session(), yann);

        assertEquals(List.of("yann 203.0.113.9 " + T0), asked);
    }

    /** A header from anyone but the proxy is the client's own word: it does not name the address. */
    @Test
    void aForgedHeaderFromAnOutsiderIsNotTheAddress() {
        watch.atLogin(request("198.51.100.20", Map.of("X-Forwarded-For", "203.0.113.9")), session(), yann);

        assertEquals(List.of("yann 198.51.100.20 " + T0), asked);
    }

    /** Every request of a session passes here: the same address is not asked again before the refresh delay. */
    @Test
    void aSessionIsCheckedOnlyWhenItsAddressChangesOrAfterAWhile() {
        HttpSession session = session();
        watch.atLogin(viaProxy("203.0.113.9"), session, yann);

        clock.advance(Duration.ofMinutes(2));
        watch.onRequest(viaProxy("203.0.113.9"), session, yann);
        assertEquals(1, asked.size(), "the same address, a few minutes later: nothing to ask");

        clock.advance(Duration.ofMinutes(9));
        watch.onRequest(viaProxy("203.0.113.9"), session, yann);
        assertEquals(2, asked.size(), "a while later: « last seen » is moved");

        clock.advance(Duration.ofSeconds(5));
        watch.onRequest(viaProxy("198.51.100.7"), session, yann);
        assertEquals(3, asked.size(), "another address: asked at once, whatever the delay");
        assertEquals("yann 198.51.100.7 " + clock.instant(), asked.get(2));
    }

    /** A session that predates the log (opened before a restart) is noted at its first request. */
    @Test
    void aSessionWithoutARecordIsNotedAtItsFirstRequest() {
        watch.onRequest(viaProxy("203.0.113.9"), session(), yann);

        assertEquals(1, asked.size());
    }

    /** The IPv6 end changing by itself is no change: the log decides, the session only spares it requests. */
    @Test
    void anIpv6SessionMovingWithinItsPrefixIsNotAskedAgain() {
        HttpSession session = session();
        watch.atLogin(viaProxy("2001:db8:1:2:aaaa:bbbb:cccc:dddd"), session, yann);

        clock.advance(Duration.ofMinutes(1));
        watch.onRequest(viaProxy("2001:db8:1:2:1111:2222:3333:4444"), session, yann);

        assertEquals(1, asked.size());
    }

    /** A log that cannot be written must not stop anyone from signing in: the request goes on, nothing is thrown. */
    @Test
    void aFailingLogNeverStopsARequest() {
        failing = true;

        watch.atLogin(viaProxy("203.0.113.9"), session(), yann);
        watch.onRequest(viaProxy("203.0.113.9"), session(), yann);

        assertEquals(List.of(), asked);
    }
}
