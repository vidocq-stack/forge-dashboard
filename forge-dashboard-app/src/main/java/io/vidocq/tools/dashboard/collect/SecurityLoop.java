package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.domain.ComponentMap;
import io.vidocq.tools.dashboard.domain.RawCommit;
import io.vidocq.tools.dashboard.forge.ForgeApi;
import io.vidocq.tools.dashboard.forge.ForgeEntry;
import io.vidocq.tools.dashboard.forge.ForgeIssue;
import io.vidocq.tools.dashboard.forge.ForgeNotFoundException;
import io.vidocq.tools.dashboard.forge.ForgeUnavailableException;
import io.vidocq.tools.dashboard.live.SecuritySnapshot;
import io.vidocq.tools.dashboard.live.SecurityState;
import io.vidocq.tools.dashboard.security.Finding;
import io.vidocq.tools.dashboard.security.Profile;
import io.vidocq.tools.dashboard.security.Scan;
import io.vidocq.tools.dashboard.security.ScanReports;
import io.vidocq.tools.dashboard.security.ScanRevision;
import io.vidocq.tools.dashboard.security.SecurityReport;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The security loop (10 min): the Claude Security scans of the monorepo, from the scans repository
 * ({@code DASHBOARD_SECURITY_REPO}), and its issues; the monorepo's components.json and runtime extension modules
 * ({@code DASHBOARD_SECURITY_MONOREPO}). The scan folders are read again only when the scans repository's main branch
 * moves, at that commit; components.json and the modules when the monorepo's main moves; the issues at every pass,
 * since closing one does not move main. In memory only: the first pass after a start reads everything.
 * <p>
 * The token cannot read the scans repository (Forgejo hides a private one behind a 404): the tab says so, and the pass
 * succeeds. An unreadable components.json or module listing keeps the last one read, and is read again at the next
 * pass. Any other failure fails the pass and keeps the last report; a rate limit ends it.
 */
@ApplicationScoped
public class SecurityLoop {

    private static final System.Logger LOG = System.getLogger(SecurityLoop.class.getName());
    static final String BRANCH = "main";
    static final String COMPONENTS = "components.json";
    /** The folder of the runtime extension groups, under the runtime's folder; each group holds modules. */
    static final String RUNTIME_EXTENSIONS = "vidocq-runtime-extensions";
    private static final String RUNTIME = "vidocq-runtime";

    private final ForgeApi forge;
    private final SecurityState state;
    private final Clock clock;

    @Inject
    @ConfigProperty(name = "DASHBOARD_SECURITY_REPO", defaultValue = "Vidocq/vidocq-security-scans")
    String scansRepo;

    @Inject
    @ConfigProperty(name = "DASHBOARD_SECURITY_MONOREPO", defaultValue = "Vidocq/vidocq")
    String monorepo;

    /** Touched by the loop's own thread only: its scheduled passes and its rescans share one executor. */
    private String scansHead;
    private List<Scan> scans = List.of();
    private String monorepoHead;
    private ComponentMap components = ComponentMap.EMPTY;
    private List<String> runtimeModules;

    @Inject
    public SecurityLoop(ForgeApi forge, SecurityState state, Clock clock) {
        this.forge = forge;
        this.state = state;
        this.clock = clock;
    }

    /** For the tests: the repositories given. */
    SecurityLoop(ForgeApi forge, SecurityState state, Clock clock, String scansRepo, String monorepo) {
        this(forge, state, clock);
        this.scansRepo = scansRepo;
        this.monorepo = monorepo;
    }

    public synchronized void tick() {
        Repo repo = Repo.of(scansRepo);
        Optional<RawCommit> head = latest(repo);
        if (head.isEmpty()) {
            state.set(SecuritySnapshot.noAccess(scansRepo, monorepo, clock.instant()));
            return;
        }
        String sha = head.get().sha();
        if (!sha.equals(scansHead)) {
            List<Scan> read = readScans(repo, sha);
            LOG.log(System.Logger.Level.INFO, "Security scans of " + scansRepo + " read at " + sha + ": "
                    + read.size() + " folders, " + read.stream().mapToInt(s -> s.findings().size()).sum()
                    + " findings");
            scans = read;
            scansHead = sha;
        }
        readMonorepo();
        List<ForgeIssue> issues;
        try {
            issues = forge.listIssues(repo.owner(), repo.name());
        } catch (ForgeNotFoundException hidden) {
            state.set(SecuritySnapshot.noAccess(scansRepo, monorepo, clock.instant()));
            return;
        }
        // Every issue counts: those of the scans, those found outside them and those of an attack surface analysis.
        SecurityReport report = SecurityReport.of(scans, issues, components, runtimeModules, true);
        state.set(SecuritySnapshot.ready(scansRepo, monorepo, report, scansHead, clock.instant()));
    }

    private Optional<RawCommit> latest(Repo repo) {
        try {
            return forge.latestCommit(repo.owner(), repo.name(), BRANCH);
        } catch (ForgeNotFoundException hidden) {
            return Optional.empty();
        }
    }

    /** The scan folders at the root, in name order, as {@code status.py} sorts them. */
    private List<Scan> readScans(Repo repo, String sha) {
        List<ForgeEntry> folders = forge.listDirectory(repo.owner(), repo.name(), sha, "").stream()
                .filter(e -> e.directory() && ScanReports.isScanFolder(e.name()))
                .sorted(Comparator.comparing(ForgeEntry::name)).toList();
        List<Scan> out = new ArrayList<>();
        for (ForgeEntry folder : folders) {
            List<String> files = forge.listDirectory(repo.owner(), repo.name(), sha, folder.path()).stream()
                    .filter(e -> !e.directory()).map(ForgeEntry::name).toList();
            List<Finding> findings = ScanReports.findingsFile(files)
                    .map(f -> ScanReports.findings(ScanReports.date(folder.name()),
                            read(repo, sha, folder.path() + "/" + f), f.equals(ScanReports.TRIAGE)))
                    .orElse(List.of());
            ScanRevision revision = ScanReports.revisionFile(files)
                    .flatMap(f -> ScanRevision.parse(read(repo, sha, folder.path() + "/" + f))).orElse(null);
            out.add(new Scan(folder.name(), findings, revision));
        }
        return out;
    }

    private String read(Repo repo, String sha, String path) {
        return forge.readFile(repo.owner(), repo.name(), sha, path).orElse("");
    }

    /**
     * components.json and the runtime modules, read again when the monorepo's main moved; what cannot be read keeps
     * its last value, and both are read again at the next pass.
     */
    private void readMonorepo() {
        Repo repo = Repo.of(monorepo);
        String sha;
        try {
            Optional<RawCommit> head = forge.latestCommit(repo.owner(), repo.name(), BRANCH);
            if (head.isEmpty()) {
                return;
            }
            sha = head.get().sha();
        } catch (ForgeNotFoundException | ForgeUnavailableException unreadable) {
            LOG.log(System.Logger.Level.WARNING, "Main of " + monorepo + " unreadable: " + unreadable.getMessage());
            return;
        }
        if (sha.equals(monorepoHead)) {
            return;
        }
        boolean complete = true;
        try {
            components = forge.readFile(repo.owner(), repo.name(), sha, COMPONENTS).map(ComponentMap::parse)
                    .orElse(ComponentMap.EMPTY);
        } catch (ForgeNotFoundException | ForgeUnavailableException unreadable) {
            LOG.log(System.Logger.Level.WARNING, COMPONENTS + " of " + monorepo + " unreadable, the last one stays: "
                    + unreadable.getMessage());
            complete = false;
        }
        try {
            runtimeModules = modules(repo, sha);
        } catch (ForgeNotFoundException | ForgeUnavailableException unreadable) {
            LOG.log(System.Logger.Level.WARNING, "Runtime modules of " + monorepo + " unreadable, the last ones stay: "
                    + unreadable.getMessage());
            complete = false;
        }
        if (complete) {
            monorepoHead = sha;
        }
    }

    /** The folders of each group of {@code <runtime>/vidocq-runtime-extensions/}: the extension modules. */
    private List<String> modules(Repo repo, String sha) {
        String runtime = components.components().stream()
                .filter(c -> Profile.ofGroup(c.group()).filter(p -> p == Profile.RUNTIME).isPresent())
                .map(ComponentMap.Component::path).findFirst().orElse(RUNTIME);
        List<String> modules = new ArrayList<>();
        for (ForgeEntry group : forge.listDirectory(repo.owner(), repo.name(), sha, runtime + "/" + RUNTIME_EXTENSIONS)) {
            if (group.directory()) {
                forge.listDirectory(repo.owner(), repo.name(), sha, group.path()).stream()
                        .filter(ForgeEntry::directory).map(ForgeEntry::path).forEach(modules::add);
            }
        }
        return List.copyOf(modules);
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
