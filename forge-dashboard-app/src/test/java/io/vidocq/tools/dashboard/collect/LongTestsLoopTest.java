package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.domain.FuzzRun;
import io.vidocq.tools.dashboard.domain.LongRun;
import io.vidocq.tools.dashboard.forge.FakeForgeApi;
import io.vidocq.tools.dashboard.forge.ForgeEntry;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.LongTestsSnapshot;
import io.vidocq.tools.dashboard.live.LongTestsState;
import io.vidocq.tools.dashboard.testing.TestClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The long tests loop on a fake forge holding the benchmarks repository with its {@code dashboard/} folders. */
class LongTestsLoopTest {

    private static final String REPO = "Vidocq/vidocq-benchmarks";
    private static final Instant T0 = Instant.parse("2026-12-30T10:00:00Z");

    private FakeForgeApi forge;
    private LongTestsState state;
    private List<FuzzRun> fuzz;
    private LongTestsLoop loop;
    private int fuzzReads;

    @BeforeEach
    void setUp() {
        forge = new FakeForgeApi();
        state = new LongTestsState(new ChangeBus());
        fuzz = List.of(new FuzzRun("aaaaaaaaaa", T0.minusSeconds(7200), T0.minusSeconds(3600), "success", "u"));
        loop = new LongTestsLoop(forge, state, new TestClock(T0), () -> {
            fuzzReads++;
            return fuzz;
        }, REPO, "Vidocq/vidocq");
        head("h1");
    }

    private void head(String sha) {
        forge.commits.put(REPO, List.of(io.vidocq.tools.dashboard.security.SecurityFixtures.commit(sha)));
    }

    private static String file(String kind, String commit, String start) {
        return "{\"kind\":\"" + kind + "\",\"name\":\"n-" + start + "\",\"commit\":\"" + commit
                + "\",\"startedAt\":\"" + start + "\",\"verdict\":\"passed\",\"headline\":\"h\"}";
    }

    /** One file in {@code dashboard/<kind>/}, under the commit {@code sha}. */
    private void put(String sha, String kind, String name, String content) {
        String folder = "dashboard/" + kind;
        List<ForgeEntry> entries = new ArrayList<>(
                forge.directories.getOrDefault(REPO + "@" + sha + ":" + folder, List.of()));
        entries.add(new ForgeEntry(name, folder + "/" + name, false));
        forge.directories.put(REPO + "@" + sha + ":" + folder, entries);
        forge.files.put(REPO + "@" + sha + ":" + folder + "/" + name, content);
    }

    /** The version of every commit shown, soak, bench and fuzz, read in the monorepo at that commit. */
    @Test
    void theSnapshotCarriesTheVersionOfEachCommit() {
        put("h1", "soak", "20261220-1000-aaaaaaaaaa-r.json", file("soak", "aaaaaaaaaa", "2026-12-20T10:00:00Z"));
        put("h1", "bench", "20261228-0900-dddddddddd-w.json", file("bench", "dddddddddd", "2026-12-28T09:00:00Z"));
        forge.files.put("Vidocq/vidocq@aaaaaaaaaa:pom.xml", "<project><version>0.6.0-SNAPSHOT</version></project>");
        forge.files.put("Vidocq/vidocq@dddddddddd:pom.xml", "<project><version>1.0.0-SNAPSHOT</version></project>");

        loop.tick();

        assertEquals(java.util.Map.of("aaaaaaaaaa", "0.6.0-SNAPSHOT", "dddddddddd", "1.0.0-SNAPSHOT"),
                state.snapshot().versions());
    }

    /** The version a file states wins, and is there when the forge no longer knows the commit. */
    @Test
    void aVersionStatedInTheFileWinsOverTheCommit() {
        put("h1", "soak", "20261220-1000-aaaaaaaaaa-r.json",
                file("soak", "aaaaaaaaaa", "2026-12-20T10:00:00Z").replace("\"verdict\"", "\"version\":\"0.6.0-SNAPSHOT\",\"verdict\""));
        put("h1", "soak", "20261221-1000-bbbbbbbbbb-r.json",
                file("soak", "bbbbbbbbbb", "2026-12-21T10:00:00Z").replace("\"verdict\"", "\"version\":\"0.6.0-SNAPSHOT\",\"verdict\""));
        forge.files.put("Vidocq/vidocq@bbbbbbbbbb:pom.xml", "<project><version>9.9.9</version></project>");

        loop.tick();

        assertEquals(java.util.Map.of("aaaaaaaaaa", "0.6.0-SNAPSHOT", "bbbbbbbbbb", "0.6.0-SNAPSHOT"),
                state.snapshot().versions());
    }

    @Test
    void waitingBeforeThePass() {
        assertEquals(LongTestsSnapshot.Status.WAITING, state.snapshot().status());
    }

    /** The newest run first, whatever the order of the folder; a file that is not a result is skipped. */
    @Test
    void aPassReadsTheResultsNewestFirst() {
        put("h1", "soak", "20261220-1000-aaaaaaaaaa-r.json", file("soak", "aaaaaaaaaa", "2026-12-20T10:00:00Z"));
        put("h1", "soak", "20261227-1800-bbbbbbbbbb-r.json", file("soak", "bbbbbbbbbb", "2026-12-27T18:00:00Z"));
        put("h1", "soak", "README.md", "# not a result");
        put("h1", "soak", "20261225-0000-cccccccccc-x.json", "not json");
        put("h1", "bench", "20261228-0900-dddddddddd-w.json", file("bench", "dddddddddd", "2026-12-28T09:00:00Z"));
        forge.directories.putIfAbsent(REPO + "@h1:dashboard/bench", List.of());

        loop.tick();

        LongTestsSnapshot snapshot = state.snapshot();
        assertEquals(LongTestsSnapshot.Status.READY, snapshot.status());
        assertEquals(List.of("bbbbbbbbbb", "aaaaaaaaaa"), snapshot.soaks().stream().map(LongRun::commit).toList());
        assertEquals(List.of("dddddddddd"), snapshot.benches().stream().map(LongRun::commit).toList());
        assertEquals(fuzz, snapshot.fuzz());
        assertEquals(T0, snapshot.readAt());
    }

    /** The benches keep their whole history (the figures draw their course from it); the soaks keep the newest ten. */
    @Test
    void theBenchesKeepTheirHistoryAndTheSoaksTheNewestTen() {
        for (int i = 1; i <= 15; i++) {
            String day = String.format("202612%02d", i);
            String sha = String.format("%010d", i);
            String start = String.format("2026-12-%02dT10:00:00Z", i);
            put("h1", "bench", day + "-1000-" + sha + "-w.json", file("bench", sha, start));
            put("h1", "soak", day + "-1000-" + sha + "-w.json", file("soak", sha, start));
        }

        loop.tick();

        LongTestsSnapshot snapshot = state.snapshot();
        assertEquals(15, snapshot.benches().size());
        assertEquals(LongTestsLoop.KEPT, snapshot.soaks().size());
        assertEquals("0000000015", snapshot.benches().get(0).commit());
    }

    /** A file saying it is a bench, in the soak folder, is somebody's mistake. */
    @Test
    void aFileOfTheWrongKindIsNotShown() {
        put("h1", "soak", "20261220-1000-aaaaaaaaaa-r.json", file("bench", "aaaaaaaaaa", "2026-12-20T10:00:00Z"));
        forge.directories.putIfAbsent(REPO + "@h1:dashboard/bench", List.of());

        loop.tick();

        assertTrue(state.snapshot().soaks().isEmpty());
    }

    /** Ten each: the tab is a summary, the reports and BENCH.md hold the rest. */
    @Test
    void tenRunsAtMostOfEachKind() {
        for (int i = 10; i < 25; i++) {
            put("h1", "soak", "202612" + i + "-1000-aaaaaaaaaa-r.json",
                    file("soak", "aaaaaaaaaa", "2026-12-" + i + "T10:00:00Z"));
        }
        forge.directories.putIfAbsent(REPO + "@h1:dashboard/bench", List.of());

        loop.tick();

        assertEquals(10, state.snapshot().soaks().size());
        assertEquals(Instant.parse("2026-12-24T10:00:00Z"), state.snapshot().soaks().getFirst().startedAt());
    }

    /** The folders are read again when the repository's main moved, not at every pass. */
    @Test
    void theFilesAreReadAgainOnlyWhenMainMoves() {
        put("h1", "soak", "20261220-1000-aaaaaaaaaa-r.json", file("soak", "aaaaaaaaaa", "2026-12-20T10:00:00Z"));
        forge.directories.putIfAbsent(REPO + "@h1:dashboard/bench", List.of());
        loop.tick();
        int reads = forge.calls.getOrDefault("readFile", 0);

        loop.tick();

        assertEquals(reads, forge.calls.getOrDefault("readFile", 0), "main did not move: no file read");
        assertEquals(2, fuzzReads, "the fuzz runs come from the database, read at every pass");
    }

    /** No results folder yet (nobody wrote one): an empty tab, not a failure. */
    @Test
    void noResultFolderIsAnEmptyTab() {
        loop.tick();

        assertEquals(LongTestsSnapshot.Status.READY, state.snapshot().status());
        assertTrue(state.snapshot().soaks().isEmpty());
        assertTrue(state.snapshot().benches().isEmpty());
        assertEquals(1, state.snapshot().fuzz().size());
    }

    /** A repository the token cannot read: the tab says so, and still shows the fuzz runs. */
    @Test
    void anUnreadableRepositoryStillShowsTheFuzzRuns() {
        forge.commits.remove(REPO);

        loop.tick();

        assertEquals(LongTestsSnapshot.Status.NO_ACCESS, state.snapshot().status());
        assertEquals(1, state.snapshot().fuzz().size());
    }
}
