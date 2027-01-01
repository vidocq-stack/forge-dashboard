package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.domain.FuzzRun;
import io.vidocq.tools.dashboard.domain.LongRun;
import io.vidocq.tools.dashboard.domain.LongRuns;
import io.vidocq.tools.dashboard.domain.RawCommit;
import io.vidocq.tools.dashboard.forge.ForgeApi;
import io.vidocq.tools.dashboard.forge.ForgeEntry;
import io.vidocq.tools.dashboard.forge.ForgeNotFoundException;
import io.vidocq.tools.dashboard.live.LongTestsSnapshot;
import io.vidocq.tools.dashboard.live.LongTestsState;
import io.vidocq.tools.dashboard.store.StatsQueries;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * The long tests loop (10 min): the soak and bench results, one JSON file each in {@code dashboard/soak/} and {@code
 * dashboard/bench/} of the benchmarks repository ({@code DASHBOARD_LONGTESTS_REPO}), and the latest runs of the nightly
 * fuzz job, from the run records the collector already keeps. The files are read again only when the repository's main
 * moves, at that commit; the fuzz runs at every pass. In memory only: the first pass after a start reads everything.
 * <p>
 * A repository the token cannot read (a 404) makes the tab say so, and the pass succeeds; a missing folder is an empty
 * list. Any other failure fails the pass and keeps the last snapshot.
 */
@ApplicationScoped
public class LongTestsLoop {

    private static final System.Logger LOG = System.getLogger(LongTestsLoop.class.getName());
    static final String BRANCH = "main";
    static final String SOAK = "soak";
    static final String BENCH = "bench";
    /** Runs kept of each kind: the tab is a summary, the reports hold the rest. */
    static final int KEPT = 10;

    /** The benches kept: their figures draw a course over the runs of a same bench, so they keep their history. */
    static final int BENCH_HISTORY = 200;
    /** The job of the nightly fuzz workflow. */
    static final String FUZZ_JOB = "fuzz";

    private final ForgeApi forge;
    private final LongTestsState state;
    private final Clock clock;
    private final Supplier<List<FuzzRun>> fuzzRuns;
    private final VidocqVersions versions;

    @Inject
    @ConfigProperty(name = "DASHBOARD_LONGTESTS_REPO", defaultValue = "Vidocq/vidocq-benchmarks")
    String resultsRepo;

    /** The repository whose nightly fuzz job is shown, and the one the commits belong to. */
    @Inject
    @ConfigProperty(name = "DASHBOARD_LONGTESTS_MONOREPO", defaultValue = "Vidocq/vidocq")
    String monorepo;

    /**
     * The folder where a runner outside the forge leaves one result file per nightly fuzz run. Absent or empty: no such
     * runs, the folder may be mounted after the dashboard starts.
     */
    @Inject
    @ConfigProperty(name = "DASHBOARD_FUZZ_DIR", defaultValue = "/data/fuzz")
    String fuzzDir;

    /** Touched by the loop's own thread only. */
    private String head;
    private List<LongRun> soaks = List.of();
    private List<LongRun> benches = List.of();

    @Inject
    public LongTestsLoop(ForgeApi forge, LongTestsState state, Clock clock, StatsQueries stats) {
        this.forge = forge;
        this.state = state;
        this.clock = clock;
        this.versions = new VidocqVersions(forge);
        // the monorepo is configuration, read when the supplier runs, after the injection
        this.fuzzRuns = () -> {
            Repo mono = Repo.of(this.monorepo);
            return FuzzFiles.merge(stats.lastRuns(mono.owner(), mono.name(), FUZZ_JOB, KEPT),
                    FuzzFiles.read(this.fuzzDir, KEPT), KEPT);
        };
    }

    /** For the tests: the fuzz runs and the repositories given. */
    LongTestsLoop(ForgeApi forge, LongTestsState state, Clock clock, Supplier<List<FuzzRun>> fuzzRuns,
                  String resultsRepo, String monorepo) {
        this.forge = forge;
        this.state = state;
        this.clock = clock;
        this.versions = new VidocqVersions(forge);
        this.fuzzRuns = fuzzRuns;
        this.resultsRepo = resultsRepo;
        this.monorepo = monorepo;
    }

    public synchronized void tick() {
        List<FuzzRun> fuzz = fuzzRuns.get();
        Repo repo = Repo.of(resultsRepo);
        Optional<RawCommit> latest;
        try {
            latest = forge.latestCommit(repo.owner(), repo.name(), BRANCH);
        } catch (ForgeNotFoundException hidden) {
            latest = Optional.empty();
        }
        if (latest.isEmpty()) {
            state.set(new LongTestsSnapshot(LongTestsSnapshot.Status.NO_ACCESS, resultsRepo, monorepo, List.of(),
                    List.of(), fuzz, versionsOf(List.of(), List.of(), fuzz), clock.instant()));
            return;
        }
        String sha = latest.get().sha();
        if (!sha.equals(head)) {
            soaks = read(repo, sha, SOAK, KEPT);
            benches = read(repo, sha, BENCH, BENCH_HISTORY);
            LOG.log(System.Logger.Level.INFO, "Long test results of " + resultsRepo + " read at " + sha + ": "
                    + soaks.size() + " soaks, " + benches.size() + " benches");
            head = sha;
        }
        state.set(new LongTestsSnapshot(LongTestsSnapshot.Status.READY, resultsRepo, monorepo, soaks, benches, fuzz,
                versionsOf(soaks, benches, fuzz), clock.instant()));
    }

    /** The Vidocq version of every commit shown, read in the monorepo; what cannot be read is left out. */
    private Map<String, String> versionsOf(List<LongRun> soaks, List<LongRun> benches, List<FuzzRun> fuzz) {
        Repo mono = Repo.of(monorepo);
        List<String> commits = new ArrayList<>();
        soaks.forEach(r -> commits.add(r.commit()));
        benches.forEach(r -> commits.add(r.commit()));
        fuzz.forEach(r -> commits.add(r.commit()));
        Map<String, String> found = new HashMap<>(versions.of(mono.owner(), mono.name(), commits));
        // a version the file states names what was tested when the commit is gone from the forge (a rebased branch)
        Stream.concat(soaks.stream(), benches.stream()).filter(r -> r.version() != null)
                .forEach(r -> found.put(r.commit(), r.version()));
        return found;
    }

    /** The newest {@code keep} valid result files of {@code dashboard/<kind>/}; none if the folder does not exist. */
    private List<LongRun> read(Repo repo, String sha, String kind, int keep) {
        List<ForgeEntry> entries;
        try {
            entries = forge.listDirectory(repo.owner(), repo.name(), sha, "dashboard/" + kind);
        } catch (ForgeNotFoundException none) {
            return List.of();
        }
        List<LongRun> runs = new ArrayList<>();
        for (ForgeEntry entry : entries) {
            if (entry.directory() || !entry.name().endsWith(".json")) {
                continue;
            }
            Optional<String> json = forge.readFile(repo.owner(), repo.name(), sha, entry.path());
            Optional<LongRun> run = json.flatMap(text -> LongRuns.parse(text, kind));
            run.ifPresent(runs::add);
            if (json.isPresent() && run.isEmpty()) {
                LOG.log(System.Logger.Level.WARNING, "Long test result file refused: " + entry.path());
            }
        }
        runs.sort(Comparator.comparing(LongRun::startedAt).reversed());
        return runs.size() <= keep ? List.copyOf(runs) : List.copyOf(runs.subList(0, keep));
    }

    /** « owner/name ». */
    private record Repo(String owner, String name) {
        static Repo of(String ownerSlashName) {
            int slash = ownerSlashName == null ? -1 : ownerSlashName.indexOf('/');
            if (slash <= 0 || slash == ownerSlashName.length() - 1) {
                throw new IllegalStateException("A repository is « owner/name », not « " + ownerSlashName + " »");
            }
            return new Repo(ownerSlashName.substring(0, slash), ownerSlashName.substring(slash + 1));
        }
    }
}
