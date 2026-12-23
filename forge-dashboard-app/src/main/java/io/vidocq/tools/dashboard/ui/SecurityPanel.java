package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.AnchorTarget;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import io.vidocq.tools.dashboard.forge.ForgeLinks;
import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.ChangeEvent;
import io.vidocq.tools.dashboard.live.SecuritySnapshot;
import io.vidocq.tools.dashboard.live.SecurityState;
import io.vidocq.tools.dashboard.security.Counts;
import io.vidocq.tools.dashboard.security.IssueState;
import io.vidocq.tools.dashboard.security.Profile;
import io.vidocq.tools.dashboard.security.Remaining;
import io.vidocq.tools.dashboard.security.SecurityReport;
import io.vidocq.tools.dashboard.security.Tally;
import io.vidocq.tools.dashboard.ui.model.SecurityModel;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * The Claude Security scans of the monorepo components, the same for every org: a row per profile (Core, Web, Micro,
 * Transport, Runtime) that unfolds into its components, the total, what no scan covered yet, and the issues of the
 * scans repository with filters by profile, component and state. Refreshed by push when the security loop reads
 * them again. Every signed-in user sees everything. On a phone, the columns that matter at a glance.
 */
@Dependent
public class SecurityPanel extends Div {

    private static final DateTimeFormatter READ_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);
    private static final int SHORT_SHA = 7;

    private final Messages messages = Texts.current();
    private final SecurityState state;
    private final ChangeBus bus;
    private final ForgeLinks links;
    private final Span status = new Span();
    private final Span source = Parts.muted("");
    private final Grid<SecurityModel.Row> summary = new Grid<>();
    private final Span note = Parts.muted("");
    private final Div notScanned = new Div();
    private final ComboBox<Profile> profileFilter = new ComboBox<>();
    private final ComboBox<String> componentFilter = new ComboBox<>();
    private final ComboBox<IssueState> stateFilter = new ComboBox<>();
    private final ComboBox<SecurityModel.Origin> originFilter = new ComboBox<>();
    /** Whether the issues found outside the scans count in the figures; for this view only. */
    private final Grid<SecurityModel.IssueRow> issues = new Grid<>();
    private final Span issuesEmpty = Parts.muted("");
    private final Span unknownRefs = Parts.muted("");
    private final Div body = new Div();
    private static final List<String> SEVERITIES = List.of("CRITICAL", "HIGH", "MEDIUM", "LOW");
    private final List<Grid.Column<?>> wideOnly = new ArrayList<>();
    private final Set<Profile> unfolded = EnumSet.noneOf(Profile.class);
    /** While refresh() sets the component filter's items: its value change must not filter again. */
    private boolean settingFilter;
    private SecuritySnapshot shown;

    @Inject
    public SecurityPanel(SecurityState state, ChangeBus bus, ForgeLinks links) {
        this.state = state;
        this.bus = bus;
        this.links = links;
        setWidthFull();
        buildSummary();
        buildIssues();
        note.setText(messages.text("security.note"));
        note.getStyle().set("display", "block").set("font-size", "var(--lumo-font-size-s)");
        HorizontalLayout filters = new HorizontalLayout(profileFilter, componentFilter, stateFilter, originFilter);
        filters.setAlignItems(FlexComponent.Alignment.BASELINE);
        filters.getStyle().set("flex-wrap", "wrap");
        body.add(source, summary, note, Parts.section(messages.text("security.notScannedTitle")), notScanned,
                Parts.section(messages.text("security.issuesTitle")), filters, issues, issuesEmpty, unknownRefs);
        add(status, body);
    }

    /** Shows the current state; called once, right after creation. */
    public SecurityPanel forView() {
        refresh();
        LiveBinding.bind(this, bus, e -> e instanceof ChangeEvent.SecurityChanged, this::refresh);
        return this;
    }

    /** On a narrow screen, the name, last scan, coverage and fixed share; the issues' number, state and title. */
    SecurityPanel narrow(boolean narrow) {
        wideOnly.forEach(column -> column.setVisible(!narrow));
        summary.recalculateColumnWidths();
        issues.recalculateColumnWidths();
        return this;
    }

    /** Unfolds a profile into its components, or folds it back. */
    void toggle(Profile profile) {
        if (!unfolded.remove(profile)) {
            unfolded.add(profile);
        }
        showRows();
    }

    private void buildSummary() {
        summary.addThemeVariants(GridVariant.LUMO_COMPACT);
        summary.setSelectionMode(Grid.SelectionMode.NONE);
        summary.setAllRowsVisible(true);
        summary.setPartNameGenerator(r -> switch (r.kind()) {
            case PROFILE -> Theme.SUMMARY_ROW;
            case TOTAL -> Theme.TOTAL_ROW;
            default -> null;
        });
        summary.addComponentColumn(this::name).setHeader(messages.text("security.column.name")).setAutoWidth(true)
                .setFlexGrow(1);
        summary.addComponentColumn(this::lastScan).setHeader(messages.text("security.column.lastScan"))
                .setAutoWidth(true).setFlexGrow(0);
        summary.addColumn(SecurityModel.Row::coverage).setHeader(messages.text("security.column.coverage"))
                .setAutoWidth(true).setFlexGrow(0);
        wide(summary.addComponentColumn(this::detected).setHeader(messages.text("security.column.detected"))
                .setAutoWidth(true).setFlexGrow(0).setTextAlign(ColumnTextAlign.END));
        wide(summary.addComponentColumn(r -> figures(r, Tally::open, true))
                .setHeader(severityHeader("security.column.open")).setAutoWidth(true).setFlexGrow(0)
                .setTextAlign(ColumnTextAlign.END));
        wide(summary.addComponentColumn(r -> figures(r, Tally::fixed, false))
                .setHeader(severityHeader("security.column.fixed")).setAutoWidth(true).setFlexGrow(0)
                .setTextAlign(ColumnTextAlign.END));
        wide(summary.addComponentColumn(this::noIssue).setHeader(messages.text("security.column.noIssue"))
                .setAutoWidth(true).setFlexGrow(0).setTextAlign(ColumnTextAlign.END));
        summary.addComponentColumn(this::fixedShare).setHeader(messages.text("security.column.fixedPercent"))
                .setAutoWidth(true).setFlexGrow(0).setTextAlign(ColumnTextAlign.END);
    }

    /**
     * The share fixed, the number of findings behind it in the tooltip; a component scanned without a finding says so
     * under it.
     */
    Component fixedShare(SecurityModel.Row row) {
        Span share = new Span(SecurityModel.percent(row.fixedPercent()));
        share.getElement().setAttribute("title", messages.text("security.fixedOfFindings",
                row.counts().fixed(), row.counts().findings()));
        if (row.kind() != SecurityModel.Kind.UNIT || !row.scanned() || row.counts().findings() > 0) {
            return share;
        }
        Span none = Parts.muted(messages.text("security.noFinding"));
        none.getStyle().set("display", "block");
        return new Div(share, none);
    }

    /**
     * The header of a column of four figures: its name, and under it the initial of each severity (C, H, M, L in
     * English), above the figure it names, with the whole word in the tooltip.
     */
    Component severityHeader(String key) {
        Span name = new Span(messages.text(key));
        name.getStyle().set("display", "block");
        List<Component> initials = new ArrayList<>();
        for (String severity : SEVERITIES) {
            String lower = severity.toLowerCase(Locale.ROOT);
            Span initial = new Span(messages.text("security.initial." + lower));
            initial.addClassName(Theme.FIGURE);
            initial.getStyle().set("font-weight", "600");
            initial.getElement().setAttribute("title", messages.text("security.column." + lower));
            initials.add(initial);
        }
        Div letters = new Div(initials.toArray(Component[]::new));
        letters.getStyle().set("white-space", "nowrap");
        Div header = new Div(name, letters);
        header.getStyle().set("text-align", "end");
        return header;
    }

    /**
     * Every finding the scans detected; its tooltip says how they split: open, fixed, without an issue, dismissed.
     * « — » for a row no scan covered.
     */
    Component detected(SecurityModel.Row row) {
        Counts counts = row.counts();
        if (counts.findings() == 0) {
            return Parts.muted("—");
        }
        Span total = new Span(Integer.toString(counts.findings()));
        total.getStyle().set("font-weight", "600");
        total.getElement().setAttribute("title", messages.text("security.detectedTitle", counts.findings(),
                counts.open(), counts.fixed(), counts.noIssue(), counts.dismissed()));
        return total;
    }

    /**
     * One number per severity, critical, high, medium, low, side by side; the zero as « — ». {@code strong}: the
     * open ones in bold. Each number has the tint of its severity (red, orange, yellow, grey).
     */
    Component figures(SecurityModel.Row row, ToIntFunction<Tally> value, boolean strong) {
        List<Component> cells = new ArrayList<>();
        for (String severity : SEVERITIES) {
            int n = value.applyAsInt(row.counts().severity(severity));
            Span cell = n == 0 ? Parts.muted("—") : new Span(Integer.toString(n));
            cell.addClassName(Theme.FIGURE);
            if (n > 0) {
                cell.addClassName(figureClass(severity));
                cell.getElement().setAttribute("title", messages.text("security.figureTitle",
                        messages.text("security.column." + severity.toLowerCase(Locale.ROOT)), n));
                if (strong) {
                    cell.getStyle().set("font-weight", "700");
                }
            }
            cells.add(cell);
        }
        Div div = new Div(cells.toArray(Component[]::new));
        div.getStyle().set("white-space", "nowrap");
        return div;
    }

    /** The tint of a severity, the same in Open, Fixed and Without an issue: red, orange, yellow, grey. */
    private static String figureClass(String severity) {
        return switch (severity) {
            case "CRITICAL" -> Theme.FIGURE_CRITICAL;
            case "HIGH" -> Theme.FIGURE_HIGH;
            case "MEDIUM" -> Theme.FIGURE_MEDIUM;
            default -> Theme.FIGURE_LOW;
        };
    }

    /** The findings without an issue: a figure to act on, in the colour of the worst of them; « — » for none. */
    Component noIssue(SecurityModel.Row row) {
        int n = row.counts().noIssue();
        if (n == 0) {
            return Parts.muted("—");
        }
        Span span = new Span(Integer.toString(n));
        span.addClassName(Theme.FIGURE);
        for (String severity : SEVERITIES) {
            if (row.counts().severity(severity).noIssue() > 0) {
                span.addClassName(figureClass(severity));
                break;
            }
        }
        span.getStyle().set("font-weight", "700");
        return span;
    }

    private void wide(Grid.Column<?> column) {
        wideOnly.add(column);
    }

    /**
     * A profile: a button that folds or unfolds it; a component: its name, indented. Either is coloured by the worst
     * severity remaining, the reason in its tooltip; a clean one ends with a tick; one never scanned stays neutral.
     */
    Component name(SecurityModel.Row row) {
        String tick = row.remaining() == Remaining.CLEAN ? " ✓" : "";
        Component name;
        if (row.unfoldable()) {
            Button b = Parts.action((row.unfolded() ? "▾ " : "▸ ") + row.name() + tick, () -> toggle(row.profile()));
            String hint = messages.text(row.unfolded() ? "security.fold" : "security.unfold", row.name());
            String title = row.remainingText() == null ? hint : hint + "\n" + row.remainingText();
            b.getElement().setAttribute("title", title).setAttribute("aria-label", hint)
                    .setAttribute("aria-expanded", Boolean.toString(row.unfolded()));
            b.getStyle().set("font-weight", "inherit");
            name = b;
        } else {
            Span span = new Span(row.name() + tick);
            if (row.kind() == SecurityModel.Kind.UNIT) {
                span.getStyle().set("padding-left", "1.5em");
            }
            if (row.remainingText() != null) {
                span.getElement().setAttribute("title", row.remainingText());
            }
            name = span;
        }
        String colour = colourOf(row.remaining());
        if (colour != null) {
            name.getElement().getClassList().add(colour);
        }
        return name;
    }

    private static String colourOf(Remaining remaining) {
        return switch (remaining) {
            case REMAINING_CRITICAL -> Theme.REMAINING_CRITICAL;
            case REMAINING_HIGH -> Theme.REMAINING_HIGH;
            case REMAINING_MEDIUM -> Theme.REMAINING_MEDIUM;
            case REMAINING_LOW -> Theme.REMAINING_LOW;
            case CLEAN -> Theme.CLEAN;
            case PARTIAL, NOT_SCANNED -> null;
        };
    }

    /**
     * The day (its report) and commit (the code) of the latest scan; « not scanned » for a component or profile no
     * scan covered.
     */
    Component lastScan(SecurityModel.Row row) {
        if (row.lastScan() != null) {
            List<Component> parts = new ArrayList<>();
            parts.add(row.reportUrl() == null ? new Span(row.lastScan())
                    : Parts.link(row.lastScan(), row.reportUrl()));
            if (row.commit() != null && row.codeUrl() != null) {
                parts.add(Parts.link(row.commit(), row.codeUrl()));
            }
            return Parts.line(parts.toArray(Component[]::new));
        }
        if (row.kind() == SecurityModel.Kind.PROFILE || row.kind() == SecurityModel.Kind.UNIT && !row.scanned()) {
            Span pill = new Span(messages.text("security.notScanned"));
            pill.addClassNames(Theme.PILL, Theme.PILL_WARN);
            return pill;
        }
        return new Span();
    }

    private void buildIssues() {
        issues.addThemeVariants(GridVariant.LUMO_COMPACT);
        issues.setSelectionMode(Grid.SelectionMode.NONE);
        issues.setAllRowsVisible(true);
        issues.addComponentColumn(i -> Parts.link("#" + i.number(), i.url()))
                .setHeader(messages.text("security.issue.column.number")).setAutoWidth(true).setFlexGrow(0);
        issues.addComponentColumn(i -> statePill(i.state()))
                .setHeader(messages.text("security.issue.column.state")).setAutoWidth(true).setFlexGrow(0);
        wide(issues.addComponentColumn(i -> severityPill(i.severity()))
                .setHeader(messages.text("security.issue.column.severity")).setAutoWidth(true).setFlexGrow(0));
        wide(issues.addColumn(i -> String.join(", ", i.components()))
                .setHeader(messages.text("security.issue.column.components")).setAutoWidth(true).setFlexGrow(0));
        // the room left, not the longest title: on a phone a long title would push the grid off the screen
        issues.addColumn(SecurityModel.IssueRow::title).setHeader(messages.text("security.issue.column.title"))
                .setWidth("12rem").setFlexGrow(1);
        wide(issues.addComponentColumn(i -> i.outside() ? outsideCell(i) : Parts.muted(i.refs()))
                .setHeader(messages.text("security.issue.column.refs")).setWidth("14rem").setFlexGrow(0));

        originFilter.setLabel(messages.text("security.filter.origin"));
        originFilter.setItems(SecurityModel.Origin.values());
        originFilter.setItemLabelGenerator(o -> messages.text("security.origin." + o.name()));
        originFilter.addValueChangeListener(e -> showIssues());
        profileFilter.setLabel(messages.text("security.filter.profile"));
        profileFilter.setItems(Profile.values());
        profileFilter.setItemLabelGenerator(p -> SecurityModel.profileName(p, messages));
        componentFilter.setLabel(messages.text("security.filter.component"));
        stateFilter.setLabel(messages.text("security.filter.state"));
        stateFilter.setItems(IssueState.values());
        stateFilter.setItemLabelGenerator(s -> messages.text("security.state." + s.name()));
        for (ComboBox<?> box : List.of(profileFilter, componentFilter, stateFilter, originFilter)) {
            box.setPlaceholder(messages.text("security.filter.all"));
            box.setClearButtonVisible(true);
            box.setMaxWidth("100%");
        }
        profileFilter.addValueChangeListener(e -> {
            updateComponents();
            showIssues();
        });
        componentFilter.addValueChangeListener(e -> {
            if (!settingFilter) {
                showIssues();
            }
        });
        stateFilter.addValueChangeListener(e -> showIssues());
    }

    /** « outside the scans » or « fuzzing », or « attack surface » linking to the evidence record of the analysis when it has one. */
    private Component outsideCell(SecurityModel.IssueRow issue) {
        Span pill = outsidePill(issue);
        String url = shown == null ? null : scanLinks(shown).file(issue.evidence());
        if (url == null) {
            return pill;
        }
        Anchor link = new Anchor(url);
        link.setTarget(AnchorTarget.BLANK);
        link.add(pill);
        return link;
    }

    private Span outsidePill(SecurityModel.IssueRow issue) {
        String key = issue.attackSurface() ? "security.attackSurfacePill"
                : issue.fuzzing() ? "security.fuzzingPill" : "security.outsidePill";
        Span pill = new Span(messages.text(key));
        pill.addClassNames(Theme.PILL, Theme.PILL_ZERO);
        return pill;
    }

    private Span statePill(IssueState state) {
        Span pill = new Span(messages.text("security.state." + state.name()));
        pill.addClassNames(Theme.PILL, switch (state) {
            case OPEN -> Theme.PILL_ERR;
            case FIXED -> Theme.PILL_OK;
            case DISMISSED -> Theme.PILL_ZERO;
        });
        return pill;
    }

    private static Span severityPill(String severity) {
        if (severity == null) {
            return Parts.muted("—");
        }
        Span pill = new Span(severity);
        pill.addClassNames(Theme.PILL, switch (severity) {
            case "CRITICAL", "HIGH" -> Theme.PILL_ERR;
            case "MEDIUM" -> Theme.PILL_WARN;
            default -> Theme.PILL_ZERO;
        });
        return pill;
    }

    /** Reloads only when the loop left a new snapshot: a reload loses the keyboard focus. */
    void refresh() {
        SecuritySnapshot snapshot = state.snapshot();
        if (snapshot == shown) {
            return;
        }
        shown = snapshot;
        switch (snapshot.status()) {
            case WAITING -> only(messages.text("security.waiting"));
            case NO_ACCESS -> only(messages.text("security.noAccess", snapshot.repo()));
            case READY -> show(snapshot);
        }
    }

    /** A state without data: its text alone. */
    private void only(String text) {
        status.setText(text);
        status.setVisible(true);
        body.setVisible(false);
        summary.setVisible(false);
        issues.setVisible(false);
    }

    private void show(SecuritySnapshot snapshot) {
        status.setVisible(false);
        body.setVisible(true);
        summary.setVisible(true);
        issues.setVisible(true);
        String head = snapshot.scansHead() == null ? "—"
                : snapshot.scansHead().substring(0, Math.min(SHORT_SHA, snapshot.scansHead().length()));
        source.setText(messages.text("security.source", snapshot.repo(), head,
                snapshot.readAt() == null ? "—" : READ_AT.format(snapshot.readAt())));
        source.getStyle().set("display", "block").set("margin-bottom", "var(--lumo-space-s)");
        showRows();
        SecurityReport report = snapshot.report();
        notScanned.removeAll();
        for (SecurityModel.NotScanned n : SecurityModel.notScanned(report)) {
            Span line = new Span(messages.text("security.notScannedLine", SecurityModel.profileName(n.profile(),
                    messages), String.join(", ", n.names())));
            line.getStyle().set("display", "block");
            notScanned.add(line);
        }
        updateComponents();
        showIssues();
        unknownRefs.setText(messages.text("security.unknownRefs", String.join(", ", report.unknownRefs())));
        unknownRefs.setVisible(!report.unknownRefs().isEmpty());
    }

    private void showRows() {
        if (shown == null || shown.report() == null) {
            return;
        }
        summary.setItems(SecurityModel.rows(shown.report(), unfolded, scanLinks(shown), messages));
        summary.recalculateColumnWidths();
    }

    private SecurityModel.ScanLinks scanLinks(SecuritySnapshot snapshot) {
        return SecurityModel.ScanLinks.of(repoUrl(snapshot.repo()), repoUrl(snapshot.monorepo()));
    }

    /** The page of a repository on the forge, from « owner/name »; {@code null} when it is not one. */
    private String repoUrl(String repository) {
        int slash = repository == null ? -1 : repository.indexOf('/');
        return slash <= 0 ? null : links.repo(repository.substring(0, slash), repository.substring(slash + 1));
    }

    /** The components with an issue, within the profile chosen; the one chosen stays while it is there. */
    private void updateComponents() {
        if (shown == null || shown.report() == null) {
            return;
        }
        List<String> next = SecurityModel.components(shown.report(), profileFilter.getValue());
        String chosen = componentFilter.getValue();
        settingFilter = true;
        try {
            componentFilter.setItems(next);
            componentFilter.setValue(chosen != null && next.contains(chosen) ? chosen : null);
        } finally {
            settingFilter = false;
        }
    }

    private void showIssues() {
        if (shown == null || shown.report() == null) {
            return;
        }
        List<SecurityModel.IssueRow> rows = SecurityModel.issues(shown.report(), profileFilter.getValue(),
                componentFilter.getValue(), stateFilter.getValue(), originFilter.getValue());
        issues.setItems(rows);
        issues.setVisible(!rows.isEmpty());
        issuesEmpty.setText(messages.text("security.issuesEmpty"));
        issuesEmpty.setVisible(rows.isEmpty());
    }
}
