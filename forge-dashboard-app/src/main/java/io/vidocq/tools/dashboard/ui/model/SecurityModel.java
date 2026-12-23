package io.vidocq.tools.dashboard.ui.model;

import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.security.Counts;
import io.vidocq.tools.dashboard.security.IssueState;
import io.vidocq.tools.dashboard.security.Profile;
import io.vidocq.tools.dashboard.security.ProfileStatus;
import io.vidocq.tools.dashboard.security.Remainder;
import io.vidocq.tools.dashboard.security.Remaining;
import io.vidocq.tools.dashboard.security.SecurityReport;
import io.vidocq.tools.dashboard.security.SecurityUnit;
import io.vidocq.tools.dashboard.security.UnitStatus;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The security tab, from a {@link SecurityReport}: one flat list of rows (a row per profile, its components under it
 * when unfolded, the files outside every component, the total), the components no scan covered yet, and the issues
 * with their filters. A flat list reads better on a phone than a tree.
 */
public final class SecurityModel {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
            .withZone(ZoneOffset.UTC);
    private static final int SHORT_SHA = 7;
    private static final String REPORT = "CLAUDE-SECURITY-RESULTS.md";
    private static final Comparator<IssueRow> ISSUES = Comparator
            .comparingInt((IssueRow i) -> i.state().ordinal()).thenComparingInt(IssueRow::number);

    private SecurityModel() {
    }

    /**
     * Where an issue comes from: a finding of a scan, found outside the scans, opened by an attack surface analysis
     * (labelled {@code attack-surface}) or found by a fuzz target (labelled {@code fuzzing}); neither of the last
     * two names a finding of a scan, so {@code OUTSIDE} holds them too.
     */
    public enum Origin {
        SCANS, OUTSIDE, ATTACK_SURFACE, FUZZING
    }

    public enum Kind {
        PROFILE, UNIT, OTHER, TOTAL
    }

    /**
     * A row of the grid.
     *
     * @param profile    the profile of a profile or component row; {@code null} for « other » and the total
     * @param unfoldable a profile row, which unfolds into its components
     * @param scanned    whether a scan covered it (for a profile, one of its components at least)
     * @param lastScan   the day of the latest scan, UTC, {@code null} for none
     * @param reportUrl  the report of that scan, {@code null} for none
     * @param commit     the first seven characters of the commit it read, {@code null} for none
     * @param codeUrl    the code as scanned: the component's folder, for a profile the whole tree
     * @param coverage   « N of M (%) » for a profile and the total, empty for the others
     * @param fixedPercent over the whole profile (the total: over everything), what no scan covered counted as not
     *                   fixed; for a component, the share of its findings, 100 when its scan found none;
     *                   {@code null} without a figure (a component never scanned)
     * @param remaining  the colour of its name: the worst severity remaining, clean, or neutral (never scanned)
     * @param remainingText why, « 2 medium, 5 low remaining »; {@code null} for a neutral name
     */
    public record Row(Kind kind, Profile profile, String name, boolean unfoldable, boolean unfolded, boolean scanned,
                      String lastScan, String reportUrl, String commit, String codeUrl, String coverage,
                      Integer fixedPercent, Counts counts,
                      Remaining remaining, String remainingText) {
    }

    /**
     * Where a scan is read: {@code reports}, the base of the folders of the scans repository; {@code code}, the base
     * of the monorepo at a commit. Each {@code null} when its repository is not known.
     */
    public record ScanLinks(String reports, String code) {

        public static ScanLinks of(String scansRepoUrl, String monorepoUrl) {
            return new ScanLinks(scansRepoUrl == null ? null : scansRepoUrl + "/src/branch/main/",
                    monorepoUrl == null ? null : monorepoUrl + "/src/commit/");
        }

        /** A file of the scans repository; {@code null} when the repository or the path is not known. */
        public String file(String path) {
            return reports == null || path == null ? null : reports + path;
        }

        /** The report of a scan folder; {@code null} for no folder. */
        String report(String folder) {
            return reports == null || folder == null ? null : reports + folder + "/" + REPORT;
        }

        /** The code as scanned: {@code path} at {@code sha}, the whole tree for no path; {@code null} for no sha. */
        String code(String sha, String path) {
            if (code == null || sha == null) {
                return null;
            }
            return path == null ? code + sha : code + sha + "/" + path;
        }
    }

    /** The components (runtime: modules) of a profile that no scan covered yet. */
    public record NotScanned(Profile profile, List<String> names) {
    }

    /**
     * An issue of the list: its number and page, its state, the highest severity of its findings, their components,
     * its title and the refs it lists ({@code 20261201-F7, 20261201-F8}); {@code outside}: found outside the scans, it
     * lists no ref and its severity and component come from its labels; {@code attackSurface}: it comes from an
     * attack surface analysis, {@code fuzzing}: a fuzz target found it, and {@code evidence} the path of the evidence record its body names, if it does.
     */
    public record IssueRow(int number, String url, IssueState state, String severity, List<String> components,
                           List<Profile> profiles, String title, String refs, boolean outside,
                           boolean attackSurface, boolean fuzzing, String evidence) {
    }

    /**
     * The rows: each profile, followed by its components when it is in {@code unfolded} (the runtime: the modules a
     * scan covered or with findings, then the rest of the runtime when it has findings); then « other files » when
     * there are any; then the total. {@code links}: where the reports and the scanned code are read.
     */
    public static List<Row> rows(SecurityReport report, Set<Profile> unfolded, ScanLinks links, Messages m) {
        List<Row> rows = new ArrayList<>();
        for (ProfileStatus p : report.profiles()) {
            boolean open = unfolded.contains(p.profile());
            rows.add(new Row(Kind.PROFILE, p.profile(), profileName(p.profile(), m), true, open, p.scanned() > 0,
                    day(p.lastScan()), links.report(p.folder()), shortSha(p.commit()),
                    links.code(p.commit(), null), coverage(p, m),
                    p.fixedPercent(), p.counts(), p.remaining(), remainingText(p.remaining(), p.remainder(), m)));
            if (open) {
                shown(p).forEach(u -> rows.add(unitRow(u, links, m)));
            }
        }
        if (report.other().findings() > 0) {
            rows.add(new Row(Kind.OTHER, null, m.text("security.other"), false, false, false, null, null, null, null,
                    "", report.other().fixedPercent(), report.other(), Remaining.NOT_SCANNED, null));
        }
        rows.add(new Row(Kind.TOTAL, null, m.text("security.total"), false, false, report.scanned() > 0,
                null, null, null, null, totalCoverage(report, m), report.fixedPercent(), report.total(),
                report.remaining(), remainingText(report.remaining(), report.remainder(), m)));
        return rows;
    }

    /** The rows of an unfolded profile; the runtime keeps those that carry information. */
    private static List<UnitStatus> shown(ProfileStatus p) {
        if (p.profile() != Profile.RUNTIME) {
            return p.units();
        }
        return p.units().stream().filter(u -> u.unit().counted() ? u.scanned() || u.counts().findings() > 0
                : u.counts().findings() > 0).toList();
    }

    private static Row unitRow(UnitStatus u, ScanLinks links, Messages m) {
        String name = u.unit().counted() ? u.unit().name() : m.text("security.runtimeRest");
        return new Row(Kind.UNIT, u.unit().profile(), name, false, false, u.scanned(), day(u.lastScan()),
                links.report(u.folder()), shortSha(u.commit()), links.code(u.commit(), u.unit().path()), "",
                fixedPercent(u), u.counts(),
                u.remaining(),
                remainingText(u.remaining(), u.counts().remainder(), m));
    }

    /** A component's own share: all of it when its scan found nothing, none without a scan. */
    private static Integer fixedPercent(UnitStatus u) {
        if (!u.scanned()) {
            return null;
        }
        return u.counts().findings() == 0 ? 100 : u.counts().fixedPercent();
    }

    /**
     * Why a name has its colour: « 2 medium, 5 low remaining », worst first; « nothing remaining » when clean;
     * {@code null} for a neutral name (never scanned).
     */
    public static String remainingText(Remaining remaining, Remainder remainder, Messages m) {
        if (remaining == Remaining.NOT_SCANNED) {
            return null;
        }
        if (remaining == Remaining.PARTIAL) {
            return m.text("security.remaining.partial");
        }
        if (remaining == Remaining.CLEAN) {
            return m.text("security.remaining.none");
        }
        List<String> parts = new ArrayList<>();
        add(parts, "CRITICAL", remainder.critical(), m);
        add(parts, "HIGH", remainder.high(), m);
        add(parts, "MEDIUM", remainder.medium(), m);
        add(parts, "LOW", remainder.low(), m);
        return m.text("security.remaining", String.join(", ", parts));
    }

    private static void add(List<String> parts, String severity, int count, Messages m) {
        if (count > 0) {
            parts.add(m.text("security.remaining." + severity, count));
        }
    }

    /** « 2 of 3 (67 %) »; the runtime counts modules, « 7 modules » when their total is not known. */
    private static String coverage(ProfileStatus p, Messages m) {
        if (p.total() == null) {
            return m.text("security.coverage.modulesUnknown", p.scanned());
        }
        String key = p.profile() == Profile.RUNTIME ? "security.coverage.modules" : "security.coverage";
        return m.text(key, p.scanned(), p.total(), percentNumber(Counts.percent(p.scanned(), p.total())));
    }

    private static String totalCoverage(SecurityReport report, Messages m) {
        Integer total = report.units();
        return total == null ? m.text("security.coverage.modulesUnknown", report.scanned())
                : m.text("security.coverage", report.scanned(), total,
                percentNumber(Counts.percent(report.scanned(), total)));
    }

    public static String profileName(Profile profile, Messages m) {
        return m.text("security.profile." + profile.name());
    }

    /** Per profile, what no scan covered yet; the profiles fully covered aside. */
    public static List<NotScanned> notScanned(SecurityReport report) {
        return report.profiles().stream().map(p -> new NotScanned(p.profile(), p.notScanned()))
                .filter(n -> !n.names().isEmpty()).toList();
    }

    /**
     * The issues, open first, then fixed, then dismissed, each by number: those that name findings, and those found
     * outside the scans; only those of {@code profile}, {@code component} and {@code state} when given ({@code null}:
     * any).
     */
    public static List<IssueRow> issues(SecurityReport report, Profile profile, String component, IssueState state) {
        return issues(report, profile, component, state, null);
    }

    /** As above, within {@code origin} when given. */
    public static List<IssueRow> issues(SecurityReport report, Profile profile, String component, IssueState state,
                                        Origin origin) {
        List<IssueRow> rows = new ArrayList<>();
        report.issues().forEach(i -> rows.add(new IssueRow(i.issue().number(), i.issue().htmlUrl(), i.state(),
                i.severity(), i.units().stream().map(SecurityUnit::name).toList(),
                i.units().stream().map(SecurityUnit::profile).distinct().toList(), i.issue().title(),
                String.join(", ", i.refs()), false, false, false, null)));
        report.outside().forEach(o -> rows.add(new IssueRow(o.issue().number(), o.issue().htmlUrl(), o.state(),
                o.severity(), o.unit() != null ? List.of(o.unit().name())
                : o.component() != null ? List.of(o.component()) : List.of(),
                o.unit() == null ? List.of() : List.of(o.unit().profile()), o.issue().title(), "", true, o.attackSurface(), o.fuzzing(),
                o.evidence())));
        return rows.stream()
                .filter(i -> profile == null || i.profiles().contains(profile))
                .filter(i -> component == null || i.components().contains(component))
                .filter(i -> state == null || i.state() == state)
                .filter(i -> origin == null || switch (origin) {
                    case SCANS -> !i.outside();
                    case OUTSIDE -> i.outside();
                    case ATTACK_SURFACE -> i.attackSurface();
                    case FUZZING -> i.fuzzing();
                })
                .sorted(ISSUES).toList();
    }

    /** The components that have an issue, in the order of the rows; within {@code profile} when given. */
    public static List<String> components(SecurityReport report, Profile profile) {
        Set<String> withIssue = new java.util.HashSet<>();
        report.issues().forEach(i -> i.units().forEach(u -> withIssue.add(u.name())));
        report.outside().stream().filter(o -> o.unit() != null).forEach(o -> withIssue.add(o.unit().name()));
        return report.profiles().stream().filter(p -> profile == null || p.profile() == profile)
                .flatMap(p -> p.units().stream()).map(u -> u.unit().name()).filter(withIssue::contains).distinct()
                .toList();
    }

    /** « 59 % », « — » without a figure. */
    public static String percent(Integer percent) {
        return percent == null ? "—" : percent + " %";
    }

    private static String percentNumber(Integer percent) {
        return percent == null ? "—" : percent.toString();
    }

    private static String day(Instant at) {
        return at == null ? null : DAY.format(at);
    }

    private static String shortSha(String sha) {
        return sha == null ? null : sha.length() > SHORT_SHA ? sha.substring(0, SHORT_SHA) : sha;
    }
}
