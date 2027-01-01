package io.vidocq.tools.dashboard.security;

import io.vidocq.tools.dashboard.domain.ComponentMap;
import io.vidocq.tools.dashboard.forge.ForgeIssue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the security tab shows, computed from the scan folders, the issues of the scans repository, the monorepo's
 * components.json and its runtime extension modules. The findings and their states follow {@code status.py} of the
 * scans repository; see {@code docs/superpowers/specs/2026-12-12-security-tab-design.md} for where they differ (the
 * runtime row, unknown refs) and for the coverage, which the script does not compute.
 *
 * @param profiles      Core, Web, Micro, Transport and Runtime, those components.json has
 * @param total         every finding, « other » included
 * @param other         the findings outside every tracked component (vidocq-parent, the incubator, the root)
 * @param outside       the issues that name no finding (found outside the scans, or by an attack surface
 *                      analysis); counted as findings of their own only in the report made for it, see
 *                      {@link #of(List, List, ComponentMap, List, boolean)}
 * @param unknownRefs   refs that issues name and no report holds
 */
public record SecurityReport(List<ProfileStatus> profiles, Counts total, int componentsScanned, int componentsTotal,
                             Counts other, List<TrackedFinding> findings, List<TrackedIssue> issues,
                             List<OutsideIssue> outside,
                             List<String> unknownRefs) {

    /**
     * An issue tracks the refs its body lists, one per line: {@code - `20261201-F7`}, or with the time of the folder
     * after the date, {@code - `20261213230140-F1`}.
     */
    private static final Pattern REFERENCE = Pattern.compile("^- `(\\d{8}(?:\\d{6})?-F\\d+)`",
            Pattern.MULTILINE | Pattern.UNIX_LINES);
    /** The evidence record of a finding of an analysis, as an issue body names it: {@code <folder>/<stage>/findings/F1.md}. */
    private static final Pattern EVIDENCE = Pattern.compile("`(CLAUDE-SECURITY-[^`\\s]*/findings/F\\d+\\.md)`");
    private static final List<String> SEVERITIES = List.of("CRITICAL", "HIGH", "MEDIUM", "LOW");
    private static final String INCUBATOR = "incubator";
    private static final String RUNTIME_LABEL = "runtime";

    public SecurityReport {
        outside = List.copyOf(outside);
        profiles = List.copyOf(profiles);
        findings = List.copyOf(findings);
        issues = List.copyOf(issues);
        unknownRefs = List.copyOf(unknownRefs);
    }

    /** How many issues were found outside the scans. */
    public int outsideIssues() {
        return outside.size();
    }

    /** What remains in the scanned rows of every profile; the files outside the components are left out. */
    public Remainder remainder() {
        return profiles.stream().map(ProfileStatus::remainder).reduce(Remainder.NONE, Remainder::plus);
    }

    /** The worst severity remaining in the scanned rows of every profile. */
    public Remaining remaining() {
        return Remaining.of(profiles.stream().anyMatch(p -> p.units().stream().anyMatch(UnitStatus::scanned)),
                remainder()).unlessPartly(profiles.stream().allMatch(ProfileStatus::complete));
    }

    /** The components and runtime modules scanned, over every profile. */
    public int scanned() {
        return profiles.stream().mapToInt(ProfileStatus::scanned).sum();
    }

    /** The components and runtime modules of every profile; {@code null} when the modules could not be listed. */
    public Integer units() {
        return profiles.stream().anyMatch(p -> p.total() == null) ? null
                : profiles.stream().mapToInt(ProfileStatus::total).sum();
    }

    /** The share fixed over everything, « other » findings included, see {@link Coverage}. */
    public Integer fixedPercent() {
        return Coverage.fixedPercent(total.fixed(), total.findings(), scanned(), units());
    }

    /** The refs an issue's body lists, each once, in their order. */
    public static List<String> refs(String body) {
        Set<String> refs = new LinkedHashSet<>();
        Matcher m = REFERENCE.matcher(body == null ? "" : body);
        while (m.find()) {
            refs.add(m.group(1));
        }
        return List.copyOf(refs);
    }

    /**
     * @param runtimeModules the paths of the runtime extension modules; {@code null} when they could not be listed:
     *                       the runtime then has the modules that a scope names, and no total
     */
    public static SecurityReport of(List<Scan> scans, List<ForgeIssue> issues, ComponentMap components,
                                    List<String> runtimeModules) {
        return of(scans, issues, components, runtimeModules, false);
    }

    /**
     * As above; {@code countOutside}: the issues found outside the scans, or by an attack surface analysis, count as
     * findings of their own. The tab counts them; {@code status.py} does not, and the tests that compare with its
     * STATUS.md do not either.
     */
    public static SecurityReport of(List<Scan> scans, List<ForgeIssue> issues, ComponentMap components,
                                    List<String> runtimeModules, boolean countOutside) {
        List<SecurityUnit> units = units(scans, components, runtimeModules);

        Map<String, Finding> byRef = byRef(scans);
        Map<String, List<ForgeIssue>> issuesOf = new LinkedHashMap<>();
        List<ForgeIssue> sorted = issues.stream().sorted(Comparator.comparingInt(ForgeIssue::number)).toList();
        Set<String> unknown = new LinkedHashSet<>();
        List<OutsideIssue> outside = new ArrayList<>();
        Map<ForgeIssue, List<String>> tracked = new LinkedHashMap<>();
                for (ForgeIssue issue : sorted) {
            List<String> refs = refs(issue.body());
            if (refs.isEmpty()) {
                outside.add(outside(issue, units));
                continue;
            }
            tracked.put(issue, refs);
            for (String ref : refs) {
                if (byRef.containsKey(ref)) {
                    issuesOf.computeIfAbsent(ref, r -> new ArrayList<>()).add(issue);
                } else {
                    unknown.add(ref);
                }
            }
        }

        List<TrackedFinding> findings = new ArrayList<>();
        Map<String, TrackedFinding> trackedByRef = new LinkedHashMap<>();
        for (Finding f : byRef.values()) {
            List<ForgeIssue> its = issuesOf.getOrDefault(f.ref(), List.of());
            TrackedFinding t = new TrackedFinding(f, unitOf(f.file(), units), its,
                    FindingState.of(its.stream().map(IssueState::of).toList()));
            findings.add(t);
            trackedByRef.put(f.ref(), t);
        }

        if (countOutside) {
            outside.forEach(o -> findings.add(o.asFinding()));
        }

        List<ProfileStatus> profiles = new ArrayList<>();
        for (Profile profile : Profile.values()) {
            List<SecurityUnit> mine = units.stream().filter(u -> u.profile() == profile).toList();
            if (!mine.isEmpty()) {
                profiles.add(profile(profile, mine, scans, findings,
                        profile == Profile.RUNTIME && runtimeModules == null));
            }
        }

        List<TrackedIssue> trackedIssues = new ArrayList<>();
        tracked.forEach((issue, refs) -> {
            List<TrackedFinding> its = refs.stream().map(trackedByRef::get).filter(Objects::nonNull).toList();
            String severity = its.stream().map(t -> t.finding().severity()).filter(SEVERITIES::contains)
                    .min(Comparator.comparingInt(SEVERITIES::indexOf)).orElse(null);
            trackedIssues.add(new TrackedIssue(issue, IssueState.of(issue), refs, severity,
                    its.stream().map(TrackedFinding::unit).filter(Objects::nonNull).distinct().toList()));
        });

        List<UnitStatus> components4 = profiles.stream().filter(p -> p.profile() != Profile.RUNTIME)
                .flatMap(p -> p.units().stream()).filter(u -> u.unit().counted()).toList();
        return new SecurityReport(profiles, Counts.of(findings),
                (int) components4.stream().filter(UnitStatus::scanned).count(), components4.size(),
                Counts.of(findings.stream().filter(f -> f.unit() == null).toList()), findings, trackedIssues, outside,
                List.copyOf(unknown));
    }

    /**
     * The findings of every folder, by ref, as {@code status.py} reads them: the oldest scan first; an id that an
     * earlier folder of the same date already holds is {@code <date><time>-<id>}.
     */
    private static Map<String, Finding> byRef(List<Scan> scans) {
        Map<String, Finding> byRef = new LinkedHashMap<>();
        for (Scan scan : scans.stream().sorted(Scan.OLDEST_FIRST).toList()) {
            for (Finding f : scan.findings()) {
                Finding named = byRef.containsKey(f.ref()) ? new Finding(scan.longRef(f.ref()), f.severity(),
                        f.file(), f.title()) : f;
                byRef.putIfAbsent(named.ref(), named);
            }
        }
        return byRef;
    }

    /**
     * The components of the profiles, in the order of components.json; for the runtime, its extension modules, then
     * the rest of it. Build and incubator entries are none.
     */
    private static List<SecurityUnit> units(List<Scan> scans, ComponentMap components, List<String> runtimeModules) {
        List<SecurityUnit> units = new ArrayList<>();
        for (ComponentMap.Component c : components.components()) {
            if (INCUBATOR.equals(c.level())) {
                continue;
            }
            Profile profile = Profile.ofGroup(c.group()).orElse(null);
            if (profile == null) {
                continue;
            }
            if (profile != Profile.RUNTIME) {
                units.add(new SecurityUnit(lastPart(c.path()), c.path(), profile, true));
                continue;
            }
            List<String> modules = runtimeModules != null
                    ? runtimeModules.stream().map(p -> ScanReports.current(p + "/")).map(p -> p.substring(0, p.length() - 1))
                            .distinct().toList()
                    : scans.stream()
                    .filter(s -> s.revision() != null).flatMap(s -> s.revision().scope().stream())
                    .filter(p -> !p.equals(c.path()) && ComponentMap.holds(c.path(), p)).distinct().toList();
            modules.stream().filter(p -> ComponentMap.holds(c.path(), p) && !p.equals(c.path()))
                    .forEach(p -> units.add(new SecurityUnit(lastPart(p), p, Profile.RUNTIME, true)));
            units.add(new SecurityUnit(lastPart(c.path()), c.path(), Profile.RUNTIME, false));
        }
        return units;
    }

    /**
     * An issue that names no finding: the severity and the component of its labels {@code severity/*} and
     * {@code component/*}; without a severity label it is {@code LOW};
     * the component is the first label that names a row (« runtime »: the rest of the runtime),
     * else the first label.
     */
    private static OutsideIssue outside(ForgeIssue issue, List<SecurityUnit> units) {
        String severity = labels(issue, "severity/").stream().map(s -> s.toUpperCase(Locale.ROOT)).findFirst()
                .orElse(OutsideIssue.DEFAULT_SEVERITY);
        List<String> components = labels(issue, "component/");
        boolean attackSurface = issue.labels().contains(OutsideIssue.ATTACK_SURFACE_LABEL);
        boolean fuzzing = issue.labels().contains(OutsideIssue.FUZZING_LABEL);
        Matcher found = EVIDENCE.matcher(issue.body());
        String evidence = found.find() ? found.group(1) : null;
        for (String name : components) {
            SecurityUnit unit = unitNamed(name, units);
            if (unit != null) {
                return new OutsideIssue(issue, IssueState.of(issue), severity, unit, name, attackSurface, fuzzing, evidence);
            }
        }
        return new OutsideIssue(issue, IssueState.of(issue), severity, null,
                components.isEmpty() ? null : components.getFirst(), attackSurface, fuzzing, evidence);
    }

    private static List<String> labels(ForgeIssue issue, String prefix) {
        return issue.labels().stream().filter(l -> l.startsWith(prefix)).map(l -> l.substring(prefix.length()))
                .toList();
    }

    private static SecurityUnit unitNamed(String name, List<SecurityUnit> units) {
        return units.stream().filter(u -> u.counted() && u.name().equals(name)).findFirst()
                .orElseGet(() -> RUNTIME_LABEL.equals(name) ? units.stream()
                        .filter(u -> !u.counted() && u.profile() == Profile.RUNTIME).findFirst().orElse(null) : null);
    }

    /** The unit with the longest folder that holds {@code file}; {@code null} for none. */
    private static SecurityUnit unitOf(String file, List<SecurityUnit> units) {
        SecurityUnit best = null;
        for (SecurityUnit u : units) {
            if (ComponentMap.holds(u.path(), file) && (best == null || u.path().length() > best.path().length())) {
                best = u;
            }
        }
        return best;
    }

    private static ProfileStatus profile(Profile profile, List<SecurityUnit> units, List<Scan> scans,
                                         List<TrackedFinding> findings, boolean totalUnknown) {
        List<UnitStatus> statuses = new ArrayList<>();
        for (SecurityUnit unit : units) {
            Scan latest = scans.stream().filter(s -> s.revision() != null && s.revision().covers(unit.path()))
                    .max(Comparator.comparing(Scan::when, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .orElse(null);
            statuses.add(new UnitStatus(unit, latest != null, latest == null ? null : latest.when(),
                    latest == null ? null : latest.revision().commit(), latest == null ? null : latest.folder(),
                    Counts.of(findings.stream().filter(f -> unit.equals(f.unit())).toList())));
        }
        List<UnitStatus> counted = statuses.stream().filter(u -> u.unit().counted()).toList();
        UnitStatus latest = counted.stream().filter(u -> u.lastScan() != null)
                .max(Comparator.comparing(UnitStatus::lastScan)).orElse(null);
        Instant lastScan = latest == null ? null : latest.lastScan();
        return new ProfileStatus(profile, statuses, (int) counted.stream().filter(UnitStatus::scanned).count(),
                totalUnknown ? null : counted.size(), lastScan, latest == null ? null : latest.commit(), latest == null ? null : latest.folder(),
                Counts.of(findings.stream().filter(f -> f.unit() != null && f.unit().profile() == profile).toList()));
    }

    private static String lastPart(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
