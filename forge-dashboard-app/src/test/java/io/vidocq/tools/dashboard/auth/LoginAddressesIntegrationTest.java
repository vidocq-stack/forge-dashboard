package io.vidocq.tools.dashboard.auth;

import io.vidocq.tools.dashboard.store.LoginAddress;
import io.vidocq.tools.dashboard.store.StatsQueries;
import io.vidocq.tools.dashboard.testing.DashboardTest;
import io.vidocq.tools.dashboard.testing.InProcessApp;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The address log, against the PostgreSQL of the dev services: a line when an account's address changes. */
@DashboardTest
class LoginAddressesIntegrationTest {

    private static LoginAddresses log;
    private static StatsQueries stats;

    private final Instant t0 = Instant.parse("2026-12-29T09:00:00Z").truncatedTo(ChronoUnit.MILLIS);

    @BeforeAll
    static void startApplication() {
        log = InProcessApp.bean(LoginAddresses.class);
        stats = InProcessApp.bean(StatsQueries.class);
    }

    @BeforeEach
    void emptyTable() {
        InProcessApp.truncate("login_address");
    }

    private static DashboardUser user(String login, boolean admin) {
        return new DashboardUser(login, login, null, Set.of(), admin);
    }

    /** The first sight of an account is a line; the same address again is not, it only moves « last seen ». */
    @Test
    void aSameAddressAddsNoLine() {
        assertTrue(log.seen("yann", "203.0.113.9", t0));
        assertFalse(log.seen("yann", "203.0.113.9", t0.plus(Duration.ofHours(3))));

        List<LoginAddress> lines = log.list(user("yann", true));
        assertEquals(1, lines.size());
        assertEquals("203.0.113.9", lines.getFirst().getAddress());
        assertEquals(t0, lines.getFirst().getFirstSeen());
        assertEquals(t0.plus(Duration.ofHours(3)), lines.getFirst().getLastSeen(), "until when it served");
    }

    /** Seen again within a few minutes: nothing is written, the table is not hit on every request. */
    @Test
    void lastSeenIsRefreshedAtMostEveryFewMinutes() {
        log.seen("yann", "203.0.113.9", t0);
        log.seen("yann", "203.0.113.9", t0.plus(Duration.ofMinutes(2)));

        assertEquals(t0, log.list(user("yann", true)).getFirst().getLastSeen());
    }

    @Test
    void aNewAddressAddsALineAndKeepsTheOldOne() {
        log.seen("yann", "203.0.113.9", t0);
        assertTrue(log.seen("yann", "198.51.100.7", t0.plus(Duration.ofDays(1))));
        assertFalse(log.seen("yann", "198.51.100.7", t0.plus(Duration.ofDays(1)).plusSeconds(30)));

        List<LoginAddress> lines = log.list(user("yann", true));
        assertEquals(List.of("198.51.100.7", "203.0.113.9"), lines.stream().map(LoginAddress::getAddress).toList(),
                "the latest seen first");
        assertEquals(t0, lines.get(1).getLastSeen(), "the old address keeps the last time it served");
    }

    /** An address back after another is a change like any other: the line says when it came back. */
    @Test
    void anAddressThatComesBackIsALineAgain() {
        log.seen("yann", "203.0.113.9", t0);
        log.seen("yann", "198.51.100.7", t0.plus(Duration.ofHours(1)));

        assertTrue(log.seen("yann", "203.0.113.9", t0.plus(Duration.ofHours(2))));
        assertEquals(3, log.list(user("yann", true)).size());
    }

    /** The end of an IPv6 address changes by itself: the same /64 is the same place, and the first address stays. */
    @Test
    void anIpv6AddressIsComparedByItsPrefix() {
        log.seen("yann", "2001:db8:1:2:aaaa:bbbb:cccc:dddd", t0);

        assertFalse(log.seen("yann", "2001:db8:1:2:1111:2222:3333:4444", t0.plus(Duration.ofHours(1))));
        assertTrue(log.seen("yann", "2001:db8:1:3::1", t0.plus(Duration.ofHours(2))));

        List<LoginAddress> lines = log.list(user("yann", true));
        assertEquals(2, lines.size());
        assertEquals("2001:db8:1:2:aaaa:bbbb:cccc:dddd", lines.get(1).getAddress(), "the full address is kept");
    }

    @Test
    void accountsAreSeparate() {
        log.seen("yann", "203.0.113.9", t0);
        assertTrue(log.seen("claire", "203.0.113.9", t0), "the same address for another account is its own line");

        assertEquals(2, log.list(user("yann", true)).size());
    }

    /** The list is for the administrators alone: asked for by anyone else, it is empty. */
    @Test
    void onlyAdministratorsReadTheLog() {
        log.seen("yann", "203.0.113.9", t0);

        assertTrue(log.list(user("claire", false)).isEmpty());
        assertTrue(log.list(null).isEmpty());
        assertEquals(1, log.list(user("claire", true)).size());
    }

    /** What is not seen any more for 6 months goes; an address still in use stays whatever its age. */
    @Test
    void linesNotSeenForSixMonthsArePurged() {
        log.seen("old", "203.0.113.9", t0.minus(Duration.ofDays(200)));
        log.seen("yann", "198.51.100.7", t0.minus(Duration.ofDays(200)));
        log.seen("yann", "198.51.100.7", t0.minus(Duration.ofDays(2)));

        assertEquals(1, stats.purgeAddresses(t0.minus(LoginAddresses.RETENTION)));

        assertEquals(List.of("198.51.100.7"), log.list(user("yann", true)).stream().map(LoginAddress::getAddress).toList());
    }
}
