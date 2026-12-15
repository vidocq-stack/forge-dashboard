package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import io.vidocq.tools.dashboard.forge.ForgeIssue;
import io.vidocq.tools.dashboard.forge.ForgeLinks;
import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.ChangeEvent;
import io.vidocq.tools.dashboard.live.RoadmapSnapshot;
import io.vidocq.tools.dashboard.live.RoadmapState;
import io.vidocq.tools.dashboard.roadmap.RoadmapVersion;
import io.vidocq.tools.dashboard.roadmap.RoadmapWarning;
import io.vidocq.tools.dashboard.ui.model.RoadmapModel;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The roadmap, the same for every org: what is done and what remains per version of the monorepo, with how complete it
 * is, the versions already released, and a box of the inconsistencies between milestones, tags and release plan, to
 * fix in the tickets. A click on a version unfolds its issues. Refreshed by push when the roadmap loop reads again.
 */
@Dependent
public class RoadmapPanel extends Div {

    private static final DateTimeFormatter READ_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    private final Messages messages = Texts.current();
    private final RoadmapState state;
    private final ChangeBus bus;
    private final ForgeLinks links;
    private final Span status = new Span();
    private final Span source = Parts.muted("");
    private final Div warnings = new Div();
    private final Grid<RoadmapVersion> upcoming = new Grid<>();
    private final Span upcomingEmpty = Parts.muted("");
    private final Grid<RoadmapVersion> released = new Grid<>();
    private final Span releasedEmpty = Parts.muted("");
    private final Div body = new Div();
    private final List<Grid.Column<?>> wideOnly = new ArrayList<>();
    private String repo;

    @Inject
    public RoadmapPanel(RoadmapState state, ChangeBus bus, ForgeLinks links) {
        this.state = state;
        this.bus = bus;
        this.links = links;
        setWidthFull();
        configure(upcoming);
        configure(released);
        warnings.getStyle().set("border", "1px solid var(--lumo-warning-color)")
                .set("border-radius", "var(--lumo-border-radius-m)").set("padding", "var(--lumo-space-s)")
                .set("margin", "var(--lumo-space-s) 0");
        body.add(source, warnings, Parts.section(messages.text("roadmap.upcoming")), upcoming, upcomingEmpty,
                Parts.section(messages.text("roadmap.released")), released, releasedEmpty);
        add(status, body);
    }

    /** Shows the current state; called once, right after creation. */
    public RoadmapPanel forView() {
        refresh();
        LiveBinding.bind(this, bus, e -> e instanceof ChangeEvent.RoadmapChanged, this::refresh);
        return this;
    }

    /** On a narrow screen, the version and its progress only. */
    RoadmapPanel narrow(boolean narrow) {
        wideOnly.forEach(column -> column.setVisible(!narrow));
        upcoming.recalculateColumnWidths();
        released.recalculateColumnWidths();
        return this;
    }

    private void configure(Grid<RoadmapVersion> grid) {
        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_NO_BORDER);
        grid.setAllRowsVisible(true);
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        grid.addComponentColumn(v -> Parts.link(v.title(), milestoneUrl(v.milestone().id())))
                .setHeader(messages.text("roadmap.col.version")).setAutoWidth(true).setFlexGrow(0);
        wideOnly.add(grid.addComponentColumn(this::statusCell).setHeader(messages.text("roadmap.col.status"))
                .setAutoWidth(true).setFlexGrow(0));
        grid.addComponentColumn(RoadmapPanel::progressCell).setHeader(messages.text("roadmap.col.progress"))
                .setAutoWidth(true).setFlexGrow(0);
        grid.addColumn(RoadmapModel::counts).setHeader(messages.text("roadmap.col.done")).setAutoWidth(true)
                .setFlexGrow(0);
        wideOnly.add(grid.addColumn(RoadmapModel::date).setHeader(messages.text("roadmap.col.date"))
                .setAutoWidth(true).setFlexGrow(0));
        wideOnly.add(grid.addColumn(v -> v.plan() == null ? "" : v.plan().content())
                .setHeader(messages.text("roadmap.col.content")).setFlexGrow(1));
        grid.setItemDetailsRenderer(new ComponentRenderer<>(this::details));
        grid.setDetailsVisibleOnClick(true);
    }

    private Component statusCell(RoadmapVersion v) {
        HorizontalLayout cell = new HorizontalLayout();
        cell.setSpacing(false);
        cell.getStyle().set("gap", "var(--lumo-space-xs)");
        Span pill = new Span(messages.text("roadmap.status." + v.status().name()));
        pill.addClassNames(Theme.PILL, switch (v.status()) {
            case RELEASED -> Theme.PILL_OK;
            case COMPLETE -> Theme.PILL_WARN;
            case IN_PROGRESS -> Theme.PILL_WIP;
            default -> Theme.PILL_PENDING;
        });
        cell.add(pill);
        if (!v.warnings().isEmpty()) {
            Span warn = new Span("⚠ " + v.warnings().size());
            warn.addClassNames(Theme.PILL, Theme.PILL_WARN);
            warn.getElement().setAttribute("title", String.join("\n", v.warnings().stream()
                    .map(w -> RoadmapModel.warning(w, messages)).toList()));
            cell.add(warn);
        }
        return cell;
    }

    /** A bar and its percentage when there are enough issues to say; the counts are in the next column. */
    private static Component progressCell(RoadmapVersion v) {
        HorizontalLayout cell = new HorizontalLayout();
        cell.setAlignItems(FlexComponent.Alignment.CENTER);
        cell.getStyle().set("gap", "var(--lumo-space-xs)");
        if (v.percent() != null) {
            Div fill = new Div();
            fill.getStyle().set("width", v.percent() + "%").set("height", "100%")
                    .set("background", "var(--lumo-success-color)").set("border-radius", "inherit");
            Div bar = new Div(fill);
            bar.getStyle().set("width", "6em").set("height", "0.6em").set("background", "var(--lumo-contrast-10pct)")
                    .set("border-radius", "var(--lumo-border-radius-s)");
            cell.add(bar);
        }
        cell.add(new Span(RoadmapModel.percent(v)));
        return cell;
    }

    /** The issues remaining and those done, as links, with the milestone's own page. */
    private Component details(RoadmapVersion v) {
        VerticalLayout box = new VerticalLayout();
        box.setPadding(false);
        box.setSpacing(false);
        box.add(Parts.link(messages.text("roadmap.milestone") + " " + v.title(), milestoneUrl(v.milestone().id())));
        box.add(issueList(messages.text("roadmap.remaining", v.remainingIssues().size()), v.remainingIssues()));
        box.add(issueList(messages.text("roadmap.done", v.doneIssues().size()), v.doneIssues()));
        return box;
    }

    private Component issueList(String title, List<ForgeIssue> issues) {
        Div list = new Div(Parts.section(title));
        if (issues.isEmpty()) {
            list.add(Parts.muted(messages.text("roadmap.noIssue")));
        }
        for (ForgeIssue issue : issues) {
            Div line = new Div(Parts.link("#" + issue.number() + " " + issue.title(), issue.htmlUrl()));
            line.getStyle().set("font-size", "var(--lumo-font-size-s)");
            list.add(line);
        }
        return list;
    }

    private String milestoneUrl(int id) {
        int slash = repo == null ? -1 : repo.indexOf('/');
        return slash < 0 ? "#" : links.repo(repo.substring(0, slash), repo.substring(slash + 1)) + "/milestone/" + id;
    }

    void refresh() {
        RoadmapSnapshot snapshot = state.snapshot();
        repo = snapshot.repo();
        switch (snapshot.status()) {
            case WAITING -> {
                status.setText(messages.text("roadmap.waiting"));
                body.setVisible(false);
            }
            case NO_ACCESS -> {
                status.setText(messages.text("roadmap.noAccess", snapshot.repo()));
                body.setVisible(false);
            }
            case READY -> {
                status.setText("");
                body.setVisible(true);
                source.setText(messages.text("roadmap.source", snapshot.repo(), READ_AT.format(snapshot.readAt())));
                show(snapshot);
            }
        }
    }

    private void show(RoadmapSnapshot snapshot) {
        List<RoadmapWarning> found = snapshot.report().warnings();
        warnings.removeAll();
        warnings.setVisible(!found.isEmpty());
        if (!found.isEmpty()) {
            Span title = new Span("⚠ " + messages.text("roadmap.warnings", found.size()));
            title.getStyle().set("font-weight", "600");
            warnings.add(title, new Div(Parts.muted(messages.text("roadmap.warnings.hint"))));
            for (RoadmapWarning w : found) {
                Div line = new Div(new Span(RoadmapModel.warning(w, messages) + " "));
                if (w.milestoneId() > 0) {
                    line.add(Parts.link(messages.text("roadmap.milestone") + " " + w.version(),
                            milestoneUrl(w.milestoneId())));
                }
                line.getStyle().set("font-size", "var(--lumo-font-size-s)");
                warnings.add(line);
            }
        }
        upcoming.setItems(snapshot.report().upcoming());
        upcoming.setVisible(!snapshot.report().upcoming().isEmpty());
        upcomingEmpty.setText(snapshot.report().upcoming().isEmpty() ? messages.text("roadmap.none") : "");
        released.setItems(snapshot.report().released());
        released.setVisible(!snapshot.report().released().isEmpty());
        releasedEmpty.setText(snapshot.report().released().isEmpty() ? messages.text("roadmap.none") : "");
    }
}
