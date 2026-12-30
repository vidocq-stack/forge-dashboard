package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.auth.LoginAddresses;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.ChangeEvent;
import io.vidocq.tools.dashboard.live.LoopHealth;
import io.vidocq.tools.dashboard.store.StatsQueries;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Shutdown;
import jakarta.enterprise.event.Startup;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Starts the collector loops once the application is up, each on its own scheduler and virtual thread, and stops
 * them at shutdown. Every pass runs over the active organisations; {@code dashboard.collect.enabled=false} starts
 * none of them (the tests).
 * <p>
 * The repositories refresh and the commits loop both write {@code repo} rows, the first one from what CodeFloe says,
 * the second one its cursor: they take turns, so that one never saves a row the other read before its write.
 */
@ApplicationScoped
public class CollectorScheduler {

    private static final System.Logger LOG = System.getLogger(CollectorScheduler.class.getName());
    private static final Duration JOB_RETENTION = Duration.ofDays(180);
    private static final Duration QUEUE_RETENTION = Duration.ofDays(30);
    private static final Duration AFTER_ERROR = Duration.ofMinutes(15);
    /** One rescan of an organisation's pull requests per 30 s at most, whoever asks. */
    static final Duration RESCAN_COOLDOWN = Duration.ofSeconds(30);
    /** The key of the security rescans: the loop is not per organisation. */
    private static final String SECURITY = "security";
    /** The key of the long tests rescans: the loop is not per organisation. */
    private static final String LONG_TESTS = "tests";
    private static final String ROADMAP = "roadmap";

    private final OrgRegistry registry;
    private final RunnersLoop runners;
    private final PullsLoop pulls;
    private final SonarLoop sonar;
    private final CommitsLoop commits;
    private final SecurityLoop security;
    private final LongTestsLoop longTests;
    private final RoadmapLoop roadmap;
    private final StatsQueries stats;
    private final ChangeBus bus;
    private final Clock clock;
    private final Object repoRows = new Object();
    private final List<LoopRunner> loops = new CopyOnWriteArrayList<>();
    private final List<ScheduledExecutorService> executors = new CopyOnWriteArrayList<>();
    private final Rescans pullsRescans;
    private final Rescans securityRescans;
    private final Rescans longTestsRescans;
    private final Rescans roadmapRescans;

    @Inject
    @ConfigProperty(name = "dashboard.collect.enabled", defaultValue = "true")
    boolean enabled;

    @Inject
    @ConfigProperty(name = "dashboard.initial.orgs", defaultValue = "Vidocq,VidocqTools")
    String initialOrgs;

    @Inject
    @ConfigProperty(name = "dashboard.collect.runners.seconds", defaultValue = "15")
    long runnersSeconds;

    @Inject
    @ConfigProperty(name = "dashboard.collect.pulls.seconds", defaultValue = "90")
    long pullsSeconds;

    @Inject
    @ConfigProperty(name = "dashboard.collect.repos.seconds", defaultValue = "300")
    long reposSeconds;

    @Inject
    @ConfigProperty(name = "dashboard.collect.sonar.seconds", defaultValue = "900")
    long sonarSeconds;

    @Inject
    @ConfigProperty(name = "dashboard.collect.commits.seconds", defaultValue = "3600")
    long commitsSeconds;

    /** While a back-fill is left, the commits loop comes back after this delay instead of its cadence. */
    @Inject
    @ConfigProperty(name = "dashboard.collect.commits.backfill.seconds", defaultValue = "60")
    long backfillSeconds;

    @Inject
    @ConfigProperty(name = "dashboard.collect.purge.seconds", defaultValue = "86400")
    long purgeSeconds;

    @Inject
    @ConfigProperty(name = "dashboard.collect.security.seconds", defaultValue = "600")
    long securitySeconds;

    @Inject
    @ConfigProperty(name = "dashboard.collect.roadmap.seconds", defaultValue = "600")
    long roadmapSeconds;

    @Inject
    @ConfigProperty(name = "dashboard.collect.tests.seconds", defaultValue = "600")
    long testsSeconds;

    @Inject
    public CollectorScheduler(OrgRegistry registry, RunnersLoop runners, PullsLoop pulls, SonarLoop sonar,
                              CommitsLoop commits, SecurityLoop security, RoadmapLoop roadmap,
                              LongTestsLoop longTests, StatsQueries stats, ChangeBus bus, Clock clock) {
        this.registry = registry;
        this.runners = runners;
        this.pulls = pulls;
        this.sonar = sonar;
        this.commits = commits;
        this.security = security;
        this.longTests = longTests;
        this.roadmap = roadmap;
        this.stats = stats;
        this.bus = bus;
        this.clock = clock;
        this.pullsRescans = new Rescans("pulls", RESCAN_COOLDOWN, clock, pulls::tick);
        this.securityRescans = new Rescans("security", RESCAN_COOLDOWN, clock, key -> security.tick());
        this.roadmapRescans = new Rescans("roadmap", RESCAN_COOLDOWN, clock, key -> roadmap.tick());
        this.longTestsRescans = new Rescans("tests", RESCAN_COOLDOWN, clock, key -> longTests.tick());
    }

    public void onStart(@Observes Startup event) {
        if (!enabled) {
            LOG.log(System.Logger.Level.INFO, "Collector loops disabled (dashboard.collect.enabled=false)");
            return;
        }
        registry.seedIfEmpty(Arrays.asList(initialOrgs.split(",")));
        restore(registry.activeOrgs());
        Supplier<List<String>> orgs = registry::activeOrgs;
        Duration backfill = Duration.ofSeconds(backfillSeconds);

        schedule("runners", runnersSeconds, Duration.ZERO, LoopRunner.eachOrg(orgs, runners::tick), UnaryOperator.identity());
        schedule("repos", reposSeconds, Duration.ZERO,
                LoopRunner.eachOrg(orgs, org -> inTurn(() -> pulls.refreshRepos(org))), UnaryOperator.identity());
        pullsRescans.attach(schedule("pulls", pullsSeconds, Duration.ofSeconds(10),
                pullsRescans.scheduled(LoopRunner.eachOrg(orgs, pulls::tick)), UnaryOperator.identity()));
        schedule("sonar", sonarSeconds, Duration.ofSeconds(30), LoopRunner.eachOrg(orgs, sonar::tick),
                UnaryOperator.identity());
        schedule("commits", commitsSeconds, Duration.ofSeconds(45),
                LoopRunner.eachOrg(orgs, org -> inTurn(() -> commits.tick(org))),
                next -> next.equals(Duration.ofSeconds(commitsSeconds)) && commits.backfillPending()
                        ? backfill : next);
        securityRescans.attach(schedule("security", securitySeconds, Duration.ofSeconds(20),
                securityRescans.scheduled(security::tick), UnaryOperator.identity()));
        roadmapRescans.attach(schedule("roadmap", roadmapSeconds, Duration.ofSeconds(25),
                roadmapRescans.scheduled(roadmap::tick), UnaryOperator.identity()));
        longTestsRescans.attach(schedule("tests", testsSeconds, Duration.ofSeconds(35),
                longTestsRescans.scheduled(longTests::tick), UnaryOperator.identity()));
        schedule("purge", purgeSeconds, Duration.ofMinutes(5), this::purge, UnaryOperator.identity());
        LOG.log(System.Logger.Level.INFO, "Collector loops started for " + registry.activeOrgs());
    }

    public void onStop(@Observes Shutdown event) {
        executors.forEach(ScheduledExecutorService::shutdownNow);
        executors.clear();
    }

    /**
     * A pass of the pull requests and main loop for {@code org} now, rather than at its next turn (up to 90 s): on
     * the loop's own executor, so never at the same time as one of its passes; at most one per organisation every
     * {@link #RESCAN_COOLDOWN}, and none while a pass runs or CodeFloe asks to wait.
     */
    public Rescan rescanPulls(String org) {
        return pullsRescans.request(org);
    }

    /**
     * A pass of the security loop now: the scans repository's main, its issues, and the monorepo's map; on the loop's
     * own executor, with the same guards as {@link #rescanPulls}.
     */
    public Rescan rescanSecurity() {
        return securityRescans.request(SECURITY);
    }

    /** A pass of the roadmap loop now: the milestones, tags and release plan; the same guards as above. */
    public Rescan rescanRoadmap() {
        return roadmapRescans.request(ROADMAP);
    }

    /** A pass of the long tests loop now: the result files and the fuzz runs; the same guards as above. */
    public Rescan rescanLongTests() {
        return longTestsRescans.request(LONG_TESTS);
    }

    public List<LoopHealth> health() {
        return loops.stream().map(LoopRunner::health).toList();
    }

    private ScheduledExecutorService schedule(String name, long cadenceSeconds, Duration firstDelay, Runnable tick,
                                              UnaryOperator<Duration> adjust) {
        Duration cadence = Duration.ofSeconds(cadenceSeconds);
        var runner = new LoopRunner(name, cadence, tick, clock, h -> bus.publish(new ChangeEvent.HealthChanged()));
        var executor = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("collect-" + name).factory());
        loops.add(runner);
        executors.add(executor);
        submit(executor, () -> pass(executor, runner, adjust), firstDelay);
        return executor;
    }

    private void pass(ScheduledExecutorService executor, LoopRunner runner, UnaryOperator<Duration> adjust) {
        Duration next;
        try {
            next = nextDelay(runner, runner.runOnce(), adjust);
        } catch (Throwable t) {   // an Error must not end the loop for good
            LOG.log(System.Logger.Level.ERROR, "Collector loop " + runner.name() + " crashed", t);
            next = AFTER_ERROR;
        }
        submit(executor, () -> pass(executor, runner, adjust), next);
    }

    /**
     * The delay before the next pass of {@code runner}: what its pass returned, as {@code adjust} changes it after a
     * success. After a failure the backoff (or the Retry-After of a rate limit) stands.
     */
    static Duration nextDelay(LoopRunner runner, Duration next, UnaryOperator<Duration> adjust) {
        return runner.failing() ? next : adjust.apply(next);
    }

    private static void submit(ScheduledExecutorService executor, Runnable task, Duration delay) {
        if (executor.isShutdown()) {
            return;
        }
        try {
            executor.schedule(task, delay.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException stopping) {
            // shut down meanwhile
        }
    }

    /** The last stored state of each organisation, shown until the first passes (spec §5.4). */
    private void restore(List<String> orgs) {
        for (String org : orgs) {
            try {
                pulls.restore(org);
                runners.restore(org);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "Restoring the stored state of " + org + " failed", e);
            }
        }
    }

    private void inTurn(Runnable writesRepoRows) {
        synchronized (repoRows) {
            writesRepoRows.run();
        }
    }

    private void purge() {
        Instant now = clock.instant();
        int removed = stats.purge(now.minus(JOB_RETENTION), now.minus(QUEUE_RETENTION));
        removed += stats.purgeAddresses(now.minus(LoginAddresses.RETENTION));
        LOG.log(System.Logger.Level.INFO, "Purge: " + removed + " rows removed");
    }
}
