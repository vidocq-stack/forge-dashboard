package io.vidocq.tools.dashboard.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The address of the person at the other end: behind the reverse proxy the socket's peer is the proxy, and the
 * forwarding headers are the client's to write unless the proxy appended them.
 */
class ClientAddressTest {

    /** What the proxy network of the prod stack (Nginx Proxy Manager on a Docker network) looks like. */
    private static final TrustedProxies PROXIES = TrustedProxies.parse("172.20.0.0/16, 127.0.0.1/32, fc00::/7");

    @Test
    void aDirectClientIsItsOwnAddressWhateverItsHeadersSay() {
        assertEquals("203.0.113.9",
                ClientAddress.resolve("203.0.113.9", List.of("198.51.100.1"), "198.51.100.2", PROXIES),
                "no proxy: the headers are the client's own words");
    }

    @Test
    void aTrustedProxyNamesTheClientItSaw() {
        assertEquals("203.0.113.9", ClientAddress.resolve("172.20.0.2", List.of("203.0.113.9"), null, PROXIES));
    }

    /** The client wrote a first hop; the proxy appended the address it saw: the last one that is not ours counts. */
    @Test
    void aSpoofedFirstHopIsNotBelieved() {
        assertEquals("203.0.113.9",
                ClientAddress.resolve("172.20.0.2", List.of("1.2.3.4, 203.0.113.9"), null, PROXIES));
        assertEquals("203.0.113.9",
                ClientAddress.resolve("172.20.0.2", List.of("1.2.3.4", "203.0.113.9"), null, PROXIES),
                "several header lines are one list");
    }

    @Test
    void ourOwnHopsAreSkipped() {
        assertEquals("203.0.113.9",
                ClientAddress.resolve("172.20.0.2", List.of("203.0.113.9, 172.20.0.5"), null, PROXIES));
    }

    /** A client inside the trusted network (the whole chain is ours): the first address of the list. */
    @Test
    void aChainOfOurOwnHopsNamesItsFirst() {
        assertEquals("172.20.0.77", ClientAddress.resolve("172.20.0.2", List.of("172.20.0.77, 172.20.0.5"), null, PROXIES));
    }

    @Test
    void withoutForwardedForTheProxysRealIpHeaderIsUsed() {
        assertEquals("203.0.113.9", ClientAddress.resolve("172.20.0.2", List.of(), "203.0.113.9", PROXIES));
        assertEquals("172.20.0.2", ClientAddress.resolve("172.20.0.2", List.of(), null, PROXIES),
                "nothing said: the proxy's own address, never a guess");
    }

    /** A header that is not an address is never looked up (no DNS) nor believed: the walk stops there. */
    @Test
    void aHeaderThatIsNotAnAddressIsNotBelieved() {
        assertEquals("172.20.0.2",
                ClientAddress.resolve("172.20.0.2", List.of("evil.example.com"), null, PROXIES));
        assertEquals("172.20.0.2",
                ClientAddress.resolve("172.20.0.2", List.of("203.0.113.9, <script>"), null, PROXIES));
        assertEquals("172.20.0.2", ClientAddress.resolve("172.20.0.2", List.of(""), "nonsense", PROXIES));
    }

    @Test
    void anIpv6AddressIsWrittenInOneForm() {
        assertEquals(ClientAddress.resolve("172.20.0.2", List.of("2001:db8::1"), null, PROXIES),
                ClientAddress.resolve("172.20.0.2", List.of("2001:0db8:0:0:0:0:0:1"), null, PROXIES));
        assertEquals("203.0.113.9", ClientAddress.resolve("172.20.0.2", List.of("::ffff:203.0.113.9"), null, PROXIES),
                "an IPv4 client seen through an IPv6 socket is the IPv4 address");
    }

    /** An IPv4 address is compared whole; an IPv6 one by its /64, whose end changes all by itself (privacy addresses). */
    @Test
    void theNetworkOfAnAddressIsTheWholeIpv4OrTheIpv6Prefix() {
        assertEquals(ClientAddress.network("203.0.113.9"), ClientAddress.network("203.0.113.9"));
        assertNotEquals(ClientAddress.network("203.0.113.9"), ClientAddress.network("203.0.113.10"));
        assertEquals(ClientAddress.network("2001:db8:1:2:aaaa:bbbb:cccc:dddd"),
                ClientAddress.network("2001:db8:1:2::1"));
        assertNotEquals(ClientAddress.network("2001:db8:1:2::1"), ClientAddress.network("2001:db8:1:3::1"));
        assertEquals(ClientAddress.network("203.0.113.9"), ClientAddress.network("::ffff:203.0.113.9"));
        assertNotEquals(ClientAddress.network("203.0.113.9"), ClientAddress.network("2001:db8:1:2::1"));
    }

    @Test
    void trustedProxiesAreCidrRangesOfBothFamilies() {
        assertTrue(PROXIES.contains("172.20.5.5"));
        assertFalse(PROXIES.contains("172.21.0.1"));
        assertTrue(PROXIES.contains("127.0.0.1"));
        assertTrue(PROXIES.contains("fd12:3456::1"));
        assertFalse(PROXIES.contains("2001:db8::1"));
        assertFalse(TrustedProxies.parse("").contains("172.20.0.2"), "nothing listed, nobody trusted");
        assertTrue(TrustedProxies.parse("10.0.0.1").contains("10.0.0.1"), "a lone address is a /32");
    }

    /** A typo in the list stops the start rather than silently trusting less, or more, than meant. */
    @Test
    void aMalformedRangeStopsTheStart() {
        assertThrows(IllegalArgumentException.class, () -> TrustedProxies.parse("172.20.0.0/99"));
        assertThrows(IllegalArgumentException.class, () -> TrustedProxies.parse("proxy.example.com"));
    }
}
