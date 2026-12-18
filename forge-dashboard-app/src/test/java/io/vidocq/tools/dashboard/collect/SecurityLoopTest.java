package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.forge.FakeForgeApi;
import io.vidocq.tools.dashboard.forge.ForgeIssue;
import io.vidocq.tools.dashboard.forge.ForgeUnavailableException;
import io.vidocq.tools.dashboard.forge.RateLimitedException;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.SecuritySnapshot;
import io.vidocq.tools.dashboard.live.SecurityState;
import io.vidocq.tools.dashboard.security.Profile;
import io.vidocq.tools.dashboard.security.ProfileStatus;
import io.vidocq.tools.dashboard.security.SecurityFixtures;
import io.vidocq.tools.dashboard.security.SecurityReport;
import io.vidocq.tools.dashboard.testing.TestClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static io.vidocq.tools.dashboard.security.SecurityFixtures.MONOREPO;
import static io.vidocq.tools.dashboard.security.SecurityFixtures.SCANS;
import static io.vidocq.tools.dashboard.security.SecurityFixtures.SCANS_HEAD;
import static io.vidocq.tools.dashboard.security.SecurityFixtures.commit;
import static io.vidocq.tools.dashboard.security.SecurityFixtures.forge;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The security loop on a fake forge holding the scans repository and the monorepo of 2026-12-12. */
class SecurityLoopTest {

    private static final Instant T0 = Instant.parse("2026-12-12T14:00:00Z");

    private FakeForgeApi forge;
    private SecurityState state;
    private TestClock clock;
    private SecurityLoop loop;

    @BeforeEach
    void setUp() {
        forge = forge();
        state = new SecurityState(new ChangeBus());
        clock = new TestClock(T0);
        loop = new SecurityLoop(forge, state, clock, SCANS, MONOREPO);
    }

    private SecurityReport report() {
        return state.snapshot().report();
    }

    private ProfileStatus runtime() {
        return report().profiles().stream().filter(p -> p.profile() == Profile.RUNTIME).findFirst().orElseThrow();
    }

    /** On the data of 2026-12-18 (20 folders, refs with the folder's time), a pass reaches STATUS.md: all fixed. */
    @Test
    void aPassOnTheDataOfDecember18() {
        SecurityLoop later = new SecurityLoop(SecurityFixtures.DEC_18.forge(), state, clock, SCANS, MONOREPO);
        later.tick();
        assertEquals(List.of(234, 0, 0, 234), List.of(report().total().findings(), report().total().noIssue(),
                report().total().open(), report().total().fixed()));
        assertEquals(List.of(53, 53), List.of(runtime().scanned(), runtime().total()));
    }

    /** Nothing read yet: waiting. */
    @Test
    void waitingBeforeThePass() {
        assertEquals(SecuritySnapshot.Status.WAITING, state.snapshot().status());
    }

    /** A pass reads the scans, the issues, components.json and the runtime modules: the figures of STATUS.md. */
    @Test
    void aPassReadsEverything() {
        loop.tick();

        SecuritySnapshot snapshot = state.snapshot();
        assertEquals(SecuritySnapshot.Status.READY, snapshot.status());
        assertEquals(SCANS, snapshot.repo());
        assertEquals(SCANS_HEAD, snapshot.scansHead());
        assertEquals(T0, snapshot.readAt());
        assertEquals(snapshot.report().total().findings() + 101, snapshot.withOutside().total().findings(),
                "the same report, the issues found outside the scans counted");
        assertEquals(List.of(194, 56, 23, 115), List.of(report().total().findings(), report().total().noIssue(),
                report().total().open(), report().total().fixed()));
        assertEquals(List.of(7, 53), List.of(runtime().scanned(), runtime().total()));
    }

    /**
     * main has not moved: the folders are not read again, the issues are (closing one does not move main); a new
     * commit on main reads them again.
     */
    @Test
    void theScansAreReadAgainOnlyWhenMainMoves() {
        loop.tick();
        int listings = forge.calls.get("listDirectory");
        int files = forge.calls.get("readFile");

        List<ForgeIssue> issues = new ArrayList<>(forge.issues.get(SCANS));
        ForgeIssue cervantes = issues.stream().filter(i -> "open".equals(i.state()) && i.body().contains("20261212-F"))
                .findFirst().orElseThrow();
        issues.set(issues.indexOf(cervantes), new ForgeIssue(cervantes.number(), cervantes.title(), "closed",
                cervantes.labels(), cervantes.body(), cervantes.htmlUrl()));
        forge.issues.put(SCANS, issues);
        clock.advance(Duration.ofMinutes(10));
        loop.tick();

        assertEquals(listings, forge.calls.get("listDirectory"), "no folder listed again");
        assertEquals(files, forge.calls.get("readFile"), "no file read again");
        assertEquals(2, forge.calls.get("listIssues"));
        assertTrue(report().total().open() < 23, "the findings of the closed issue are no longer open");
        assertEquals(194 - 56 - report().total().open(), report().total().fixed(), "they are fixed");
        assertEquals(clock.instant(), state.snapshot().readAt());

        forge.commits.put(SCANS, List.of(commit("0123456789abcdef0123456789abcdef01234567")));
        forge.directories.put(SCANS + "@0123456789abcdef0123456789abcdef01234567:", List.of());
        loop.tick();
        assertEquals(0, report().total().findings(), "the new main has no scan folder");
        assertEquals("0123456789abcdef0123456789abcdef01234567", state.snapshot().scansHead());
    }

    /** The token cannot read the private repository: Forgejo hides it (404), and the tab says so. */
    @Test
    void noAccess() {
        forge.commits.remove(SCANS);
        loop.tick();
        assertEquals(SecuritySnapshot.Status.NO_ACCESS, state.snapshot().status());
        assertEquals(SCANS, state.snapshot().repo());
        assertNull(report());
        assertEquals(null, forge.calls.get("listIssues"));
    }

    /** The issues answer 404 though main was read: no access either. */
    @Test
    void noAccessToTheIssues() {
        forge.issues.remove(SCANS);
        loop.tick();
        assertEquals(SecuritySnapshot.Status.NO_ACCESS, state.snapshot().status());
    }

    /** The repository to read is configuration. */
    @Test
    void anotherRepository() {
        new SecurityLoop(forge, state, clock, "Other/scans", MONOREPO).tick();
        assertEquals(SecuritySnapshot.Status.NO_ACCESS, state.snapshot().status());
        assertEquals("Other/scans", state.snapshot().repo());
    }

    /** CodeFloe fails on the scans: the pass fails, the last report stays, and main is read again next time. */
    @Test
    void aFailureKeepsTheLastReport() {
        loop.tick();
        SecuritySnapshot before = state.snapshot();
        forge.commits.put(SCANS, List.of(commit("0123456789abcdef0123456789abcdef01234567")));
        forge.failAlways("listDirectory", SCANS, new ForgeUnavailableException("down", null));

        assertThrows(ForgeUnavailableException.class, loop::tick);
        assertSame(before, state.snapshot());

        forge.recover();
        forge.directories.put(SCANS + "@0123456789abcdef0123456789abcdef01234567:", List.of());
        loop.tick();
        assertEquals("0123456789abcdef0123456789abcdef01234567", state.snapshot().scansHead());
    }

    /** A rate limit ends the pass, for the loop to wait as CodeFloe asks. */
    @Test
    void aRateLimitEndsThePass() {
        forge.failNext("listIssues", new RateLimitedException(Duration.ofSeconds(30)));
        assertThrows(RateLimitedException.class, loop::tick);
        assertEquals(SecuritySnapshot.Status.WAITING, state.snapshot().status());
    }

    /**
     * An unreadable components.json or runtime listing keeps the last one read, and they are read again at the next
     * pass; never read, the runtime falls back to the modules its scopes name, with no total.
     */
    @Test
    void anUnreadableMapKeepsTheLastOne() {
        forge.failAlways("listDirectory", MONOREPO, new ForgeUnavailableException("down", null));
        loop.tick();
        assertEquals(SecuritySnapshot.Status.READY, state.snapshot().status());
        assertNull(runtime().total());
        assertEquals(7, runtime().scanned());

        forge.recover();
        loop.tick();
        assertEquals(53, runtime().total(), "read again at the next pass");

        String next = "fedcba9876543210fedcba9876543210fedcba98";
        forge.commits.put(MONOREPO, List.of(commit(next)));
        forge.failAlways("readFile", MONOREPO, new ForgeUnavailableException("down", null));
        loop.tick();
        assertEquals(53, runtime().total(), "the last map and modules stay");
        assertEquals(194, report().total().findings());
    }
}
