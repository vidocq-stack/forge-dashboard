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
 * The scans repository as it stood on 2026-12-12 (commit {@code 759b1c7}), its 189 issues (users reduced to their login),
 * and the monorepo's components.json and runtime extension folders of the same day, under
 * {@code fixtures/security/}. The {@code contents-*.json} files are the answers of the contents API, reduced to name,
 * path and type. {@code STATUS.md} of that commit: 194 findings, 56 without an issue, 23 open, 115 fixed.
 */
public final class SecurityFixtures {

    public static final String SCANS = "Vidocq/vidocq-security-scans";
    public static final String MONOREPO = "Vidocq/vidocq";
    public static final String SCANS_HEAD = "759b1c7f724ed3e87f4a3272a107d89c53c61496";
    public static final String MONOREPO_HEAD = "27f2a14b6cd0d6304912ec31e2f0a3f35bacde45";
    public static final String RUNTIME_EXTENSIONS = "vidocq-runtime/vidocq-runtime-extensions";

    private SecurityFixtures() {
    }

    public static String read(String name) {
        try (InputStream in = SecurityFixtures.class.getResourceAsStream("/fixtures/security/" + name)) {
            return new String(Objects.requireNonNull(in, name).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static List<ForgeEntry> root() {
        return ForgejoJson.toEntries(read("contents-root.json"));
    }

    public static List<ForgeEntry> folder(String folder) {
        return ForgejoJson.toEntries(read("contents-" + folder + ".json"));
    }

    public static List<ForgeIssue> issues() {
        List<ForgeIssue> all = new ArrayList<>();
        for (int page = 1; page <= 4; page++) {
            all.addAll(ForgejoJson.toIssues(read("issues-" + page + ".json")));
        }
        return all;
    }

    public static ComponentMap components() {
        return ComponentMap.parse(read("components.json"));
    }

    /** The runtime extension groups, as the contents API lists them. */
    public static List<ForgeEntry> runtimeGroups() {
        return ForgejoJson.toEntries(read("contents-runtime-extensions.json"));
    }

    public static List<ForgeEntry> runtimeGroup(String name) {
        return ForgejoJson.toEntries(read("contents-runtime-" + name + ".json"));
    }

    /** The paths of the runtime extension modules: the folders of each group. */
    public static List<String> runtimeModules() {
        return runtimeGroups().stream().filter(ForgeEntry::directory)
                .flatMap(g -> runtimeGroup(g.name()).stream()).filter(ForgeEntry::directory)
                .map(ForgeEntry::path).toList();
    }

    /** The scans, read as the loop reads them: the findings file and the revision of each scan folder. */
    public static List<Scan> scans() {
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

    /** The whole scans repository and monorepo of 2026-12-12 on a fake forge. */
    public static FakeForgeApi forge() {
        FakeForgeApi forge = new FakeForgeApi();
        forge.commits.put(SCANS, List.of(commit(SCANS_HEAD)));
        forge.commits.put(MONOREPO, List.of(commit(MONOREPO_HEAD)));
        forge.directories.put(SCANS + "@" + SCANS_HEAD + ":", root());
        for (ForgeEntry entry : root()) {
            if (entry.directory()) {
                List<ForgeEntry> files = folder(entry.name());
                forge.directories.put(SCANS + "@" + SCANS_HEAD + ":" + entry.path(), files);
                for (ForgeEntry file : files) {
                    if (file.name().endsWith(".jsonl") || file.name().startsWith(ScanReports.REVISION)) {
                        forge.files.put(SCANS + "@" + SCANS_HEAD + ":" + file.path(), read(file.path()));
                    }
                }
            }
        }
        forge.issues.put(SCANS, issues());
        forge.files.put(MONOREPO + "@" + MONOREPO_HEAD + ":components.json", read("components.json"));
        forge.directories.put(MONOREPO + "@" + MONOREPO_HEAD + ":" + RUNTIME_EXTENSIONS, runtimeGroups());
        for (ForgeEntry group : runtimeGroups()) {
            if (group.directory()) {
                forge.directories.put(MONOREPO + "@" + MONOREPO_HEAD + ":" + group.path(), runtimeGroup(group.name()));
            }
        }
        return forge;
    }

    public static io.vidocq.tools.dashboard.domain.RawCommit commit(String sha) {
        return new io.vidocq.tools.dashboard.domain.RawCommit(sha, "Vidocq", "repo", null, "Yann", null, null, "x", 0, 0);
    }
}
