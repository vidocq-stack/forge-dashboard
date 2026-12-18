package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.domain.ComponentMap;
import io.vidocq.tools.dashboard.forge.FakeForgeApi;
import io.vidocq.tools.dashboard.forge.ForgeEntry;
import io.vidocq.tools.dashboard.forge.ForgeIssue;
import io.vidocq.tools.dashboard.forge.cyrano.ForgejoJson;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Snapshots of the scans repository, its issues (users reduced to their login), and the monorepo's components.json and
 * runtime extension folders of the same day. The {@code contents-*.json} files are the answers of the contents API,
 * reduced to name, path and type.
 * <ul>
 *   <li>{@link #DEC_12}, {@code fixtures/security/}: commit {@code 759b1c7}, 4 folders, 189 issues; its
 *   {@code STATUS.md}: 194 findings, 56 without an issue, 23 open, 115 fixed. The static methods read it.</li>
 *   <li>{@link #DEC_18}, {@code fixtures/security-20261218/}: commit {@code 3682135}, 20 folders, 290 issues, several
 *   folders of the same date reusing F1, F2…; its {@code STATUS.md}: 234 findings, all fixed.</li>
 * </ul>
 */
public final class SecurityFixtures {

    public static final String SCANS = "Vidocq/vidocq-security-scans";
    public static final String MONOREPO = "Vidocq/vidocq";
    public static final String RUNTIME_EXTENSIONS = "vidocq-runtime/vidocq-runtime-extensions";

    /** One day's data: its folder under {@code fixtures/}, the heads it was read at, its pages of issues. */
    public record Snapshot(String dir, String scansHead, String monorepoHead, int issuePages) {

        public String read(String name) {
            try (InputStream in = SecurityFixtures.class.getResourceAsStream("/fixtures/" + dir + "/" + name)) {
                return new String(Objects.requireNonNull(in, dir + "/" + name).readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        public List<ForgeEntry> root() {
            return ForgejoJson.toEntries(read("contents-root.json"));
        }

        public List<ForgeEntry> folder(String folder) {
            return ForgejoJson.toEntries(read("contents-" + folder + ".json"));
        }

        public List<ForgeIssue> issues() {
            List<ForgeIssue> all = new ArrayList<>();
            for (int page = 1; page <= issuePages; page++) {
                all.addAll(ForgejoJson.toIssues(read("issues-" + page + ".json")));
            }
            return all;
        }

        public ComponentMap components() {
            return ComponentMap.parse(read("components.json"));
        }

        /** The runtime extension groups, as the contents API lists them. */
        public List<ForgeEntry> runtimeGroups() {
            return ForgejoJson.toEntries(read("contents-runtime-extensions.json"));
        }

        public List<ForgeEntry> runtimeGroup(String name) {
            return ForgejoJson.toEntries(read("contents-runtime-" + name + ".json"));
        }

        /** The paths of the runtime extension modules: the folders of each group. */
        public List<String> runtimeModules() {
            return runtimeGroups().stream().filter(ForgeEntry::directory)
                    .flatMap(g -> runtimeGroup(g.name()).stream()).filter(ForgeEntry::directory)
                    .map(ForgeEntry::path).toList();
        }

        /** The scans, read as the loop reads them: the findings file and the revision of each scan folder. */
        public List<Scan> scans() {
            List<Scan> scans = new ArrayList<>();
            for (ForgeEntry entry : root()) {
                if (!entry.directory() || !ScanReports.isScanFolder(entry.name())) {
                    continue;
                }
                List<String> names = folder(entry.name()).stream().map(ForgeEntry::name).toList();
                String findings = ScanReports.findingsFile(names).orElseThrow();
                List<Finding> found = ScanReports.findings(ScanReports.date(entry.name()),
                        read(entry.name() + "/" + findings), findings.equals(ScanReports.TRIAGE));
                ScanRevision revision = ScanReports.revisionFile(names)
                        .flatMap(r -> ScanRevision.parse(read(entry.name() + "/" + r))).orElse(null);
                scans.add(new Scan(entry.name(), found, revision));
            }
            return scans;
        }

        /** The report the loop computes from this day's data. */
        public SecurityReport report() {
            return SecurityReport.of(scans(), issues(), components(), runtimeModules());
        }

        /** The whole scans repository and monorepo of that day on a fake forge. */
        public FakeForgeApi forge() {
            FakeForgeApi forge = new FakeForgeApi();
            forge.commits.put(SCANS, List.of(commit(scansHead)));
            forge.commits.put(MONOREPO, List.of(commit(monorepoHead)));
            forge.directories.put(SCANS + "@" + scansHead + ":", root());
            for (ForgeEntry entry : root()) {
                if (entry.directory()) {
                    List<ForgeEntry> files = folder(entry.name());
                    forge.directories.put(SCANS + "@" + scansHead + ":" + entry.path(), files);
                    for (ForgeEntry file : files) {
                        if (file.name().endsWith(".jsonl") || file.name().startsWith(ScanReports.REVISION)) {
                            forge.files.put(SCANS + "@" + scansHead + ":" + file.path(), read(file.path()));
                        }
                    }
                }
            }
            forge.issues.put(SCANS, issues());
            forge.files.put(MONOREPO + "@" + monorepoHead + ":components.json", read("components.json"));
            forge.directories.put(MONOREPO + "@" + monorepoHead + ":" + RUNTIME_EXTENSIONS, runtimeGroups());
            for (ForgeEntry group : runtimeGroups()) {
                if (group.directory()) {
                    forge.directories.put(MONOREPO + "@" + monorepoHead + ":" + group.path(),
                            runtimeGroup(group.name()));
                }
            }
            return forge;
        }
    }

    public static final Snapshot DEC_12 = new Snapshot("security", "759b1c7f724ed3e87f4a3272a107d89c53c61496",
            "27f2a14b6cd0d6304912ec31e2f0a3f35bacde45", 4);
    public static final Snapshot DEC_18 = new Snapshot("security-20261218", "3682135b437264bf0994811f8ea6639ed543d739",
            "c646f5e486d7a98ae79acd9b693d268c669ea2cc", 6);

    public static final String SCANS_HEAD = DEC_12.scansHead();
    public static final String MONOREPO_HEAD = DEC_12.monorepoHead();

    private SecurityFixtures() {
    }

    public static String read(String name) {
        return DEC_12.read(name);
    }

    public static List<ForgeEntry> root() {
        return DEC_12.root();
    }

    public static List<ForgeEntry> folder(String folder) {
        return DEC_12.folder(folder);
    }

    public static List<ForgeIssue> issues() {
        return DEC_12.issues();
    }

    public static ComponentMap components() {
        return DEC_12.components();
    }

    public static List<ForgeEntry> runtimeGroups() {
        return DEC_12.runtimeGroups();
    }

    public static List<ForgeEntry> runtimeGroup(String name) {
        return DEC_12.runtimeGroup(name);
    }

    public static List<String> runtimeModules() {
        return DEC_12.runtimeModules();
    }

    public static List<Scan> scans() {
        return DEC_12.scans();
    }

    public static FakeForgeApi forge() {
        return DEC_12.forge();
    }

    public static io.vidocq.tools.dashboard.domain.RawCommit commit(String sha) {
        return new io.vidocq.tools.dashboard.domain.RawCommit(sha, "Vidocq", "repo", null, "Yann", null, null, "x", 0, 0);
    }
}
