package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import io.vidocq.tools.dashboard.domain.CiState;
import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.LiveState;
import io.vidocq.tools.dashboard.live.MergeRequests;
import io.vidocq.tools.dashboard.live.OrgSnapshot;
import io.vidocq.tools.dashboard.live.ComponentTag;
import io.vidocq.tools.dashboard.live.PullView;
import io.vidocq.tools.dashboard.store.JobExecutionRepository;
import io.vidocq.tools.dashboard.store.RunnerRowRepository;
import io.vidocq.tools.dashboard.ui.model.ProjectsModel;
import io.vidocq.tools.dashboard.ui.model.ProjectsProgress;
import io.vidocq.tools.dashboard.ui.model.PullRow;
import io.vidocq.tools.dashboard.ui.model.PullsModel;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The open PRs of an org, every project together: state, project, PR (it opens its drawer), author, Sonar gate, last
 * change, progress of the running build, and a « Merge » button on a PR ready to merge (see {@link MergeRequests}). A filter by component sits above the grid. Refreshed by push on the PR and
 * Sonar changes of the org; the progress moves in place with the runners.
 */
@Dependent
public class PullsPanel extends Div {

    private final Messages messages = Texts.current();

    private final LiveState live;
    private final MergeRequests merges;
    private final ChangeBus bus;
    private final Clock clock;
    private final Grid<PullRow> grid = new Grid<>();
    private final ComboBox<String> componentFilter = new ComboBox<>();
    private final Drawers drawers;
    private final List<Grid.Column<PullRow>> wideOnly = new ArrayList<>();
    /** The choices of the component filter, in its list: its items are reset only when they change. */
    private List<String> components = List.of();
    /** While refresh() itself sets the filter's items or value: the value change must not run refresh() again. */
    private boolean settingFilter;
    /** The PRs on screen, in their order: the grid reloads only when they change. */
    private List<PullView> shown;
    /** What the « Merge » cell of each of them shows: a change reloads the grid too. */
    private List<MergeCell> shownMerges;
    private ProjectsProgress progress = ProjectsProgress.NONE;
    /** The cells that move in place: the state dots, the last changes and the progress of the rows on screen. */
    private final Map<PullKey, Dot> dots = new HashMap<>();
    private final Map<PullKey, Span> updated = new HashMap<>();
    private final Map<PullKey, Span> builds = new HashMap<>();
    private String org;

    @Inject
    public PullsPanel(LiveState live, MergeRequests merges, ChangeBus bus, JobExecutionRepository jobs,
            RunnerRowRepository runners, Clock clock) {
        this.live = live;
        this.merges = merges;
        this.bus = bus;
        this.clock = clock;
        this.drawers = new Drawers(live, bus, jobs, runners, clock);
        setWidthFull();

        grid.addThemeVariants(GridVariant.LUMO_COMPACT);
        grid.setPartNameGenerator(r -> r.error() ? Theme.ERROR_ROW : null);
        grid.setAllRowsVisible(true);
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        grid.addComponentColumn(this::dot).setHeader(messages.text("pulls.column.state")).setAutoWidth(true)
                .setFlexGrow(0);
        grid.addColumn(r -> r.pull().repo()).setHeader(messages.text("pulls.column.repo")).setAutoWidth(true)
                .setFlexGrow(0);
        // the room left, not the longest title's width: on a phone, a long title would push the grid off the screen.
        // Widths in rem: an em is each cell's, and the header's font is smaller than the rows'
        grid.addComponentColumn(this::pull).setHeader(messages.text("pulls.column.pull")).setWidth("10rem")
                .setFlexGrow(1);
        wideOnly.add(grid.addComponentColumn(r -> Parts.muted(r.pull().author()))
                .setHeader(messages.text("pulls.column.author")).setAutoWidth(true).setFlexGrow(0));
        wideOnly.add(grid.addComponentColumn(r -> Badges.gate(r.pull().sonarGate()))
                .setHeader(messages.text("pulls.column.gate")).setAutoWidth(true).setFlexGrow(0));
        // these two move in place, which does not measure the columns again: a width of their own, the longest text's
        // ("il y a 59 min", "10 min langer dan gewoonlijk"), or a build started after the first rendering is cut
        wideOnly.add(grid.addComponentColumn(this::updated).setHeader(messages.text("pulls.column.updated"))
                .setWidth("8.5rem").setFlexGrow(0));
        wideOnly.add(grid.addComponentColumn(this::build).setHeader(messages.text("pulls.column.build"))
                .setWidth("14.5rem").setFlexGrow(0));
        wideOnly.add(grid.addComponentColumn(this::mergeCell).setHeader(messages.text("pulls.column.merge"))
                .setAutoWidth(true).setFlexGrow(0));
        componentFilter.setLabel(messages.text("pulls.filter.component"));
        componentFilter.setPlaceholder(messages.text("pulls.filter.all"));
        componentFilter.setClearButtonVisible(true);
        // the default width cuts « Tous les composants »; on a phone, no wider than the screen
        componentFilter.setWidth("16rem");
        componentFilter.setMaxWidth("100%");
        componentFilter.addValueChangeListener(e -> {
            if (!settingFilter) {
                refresh();
            }
        });
        add(componentFilter, grid, drawers);
    }

    /** Shows {@code org}; called once, right after creation. */
    public PullsPanel forOrg(String org) {
        this.org = org;
        refresh();
        LiveBinding.bind(this, bus, ProjectsPanel.rowsInterest(org), this::refresh);
        LiveBinding.bind(this, bus, ProjectsPanel.progressInterest(org), this::refreshProgress);
        return this;
    }

    /** On a narrow screen, only the state, project and PR columns; may be called before {@link #forOrg}. */
    PullsPanel narrow(boolean narrow) {
        wideOnly.forEach(column -> column.setVisible(!narrow));
        grid.recalculateColumnWidths();
        return this;
    }

    /** Reloads the grid only when a PR changed: a reload loses the keyboard focus. The last changes move in place. */
    void refresh() {
        OrgSnapshot snapshot = live.snapshot(org);
        Instant now = clock.instant();
        progress = ProjectsModel.progress(snapshot, now, messages);
        List<PullRow> all = PullsModel.rows(snapshot, now, messages);
        List<PullRow> rows = PullsModel.of(all, updateComponents(PullsModel.components(all)));
        List<PullView> next = rows.stream().map(PullRow::pull).toList();
        List<MergeCell> nextMerges = next.stream().map(this::mergeState).toList();
        if (next.equals(shown) && nextMerges.equals(shownMerges)) {
            rows.forEach(r -> {
                Span when = updated.get(PullKey.of(r.pull()));
                if (when != null) {
                    when.setText(r.updated());
                }
            });
            showProgress();
        } else {
            shown = next;
            shownMerges = nextMerges;
            // the grid renders its rows anew, with the progress just computed
            dots.clear();
            updated.clear();
            builds.clear();
            grid.setItems(rows);
            // the auto widths were measured with the first rows: a project with a longer name would be cut
            grid.recalculateColumnWidths();
        }
        if (rows.isEmpty()) {
            grid.setVisible(false);
            if (getChildren().noneMatch(Span.class::isInstance)) {
                addComponentAsFirst(new Span(messages.text("pulls.empty", org)));
            }
        } else {
            grid.setVisible(true);
            getChildren().filter(Span.class::isInstance).toList().forEach(this::remove);
        }
    }

    /**
     * The components of the open PRs as the filter's choices, reset only when they change; returns the chosen
     * component, which stays chosen while it has an open PR. Without any PR, no filter.
     */
    private String updateComponents(List<String> next) {
        String chosen = componentFilter.getValue();
        String kept = chosen != null && next.contains(chosen) ? chosen : null;
        if (!next.equals(components) || !Objects.equals(chosen, kept)) {
            settingFilter = true;
            try {
                if (!next.equals(components)) {
                    components = next;
                    componentFilter.setItems(next);   // which drops the value
                }
                componentFilter.setValue(kept);
            } finally {
                settingFilter = false;
            }
        }
        componentFilter.setVisible(!next.isEmpty());
        return kept;
    }

    /** On each pass of the runners: the progress moves in the dots and the build cells; the grid is not reloaded. */
    void refreshProgress() {
        progress = ProjectsModel.progress(live.snapshot(org), clock.instant(), messages);
        showProgress();
    }

    private void showProgress() {
        dots.forEach((pr, d) -> Badges.describe(d.dot(), d.state(), progress.pull(pr.repo(), pr.number()), messages));
        builds.forEach((pr, span) -> show(span, progress.pull(pr.repo(), pr.number())));
    }

    private static void show(Span span, String progress) {
        span.setText(progress == null ? "" : progress);
        span.setVisible(progress != null);
    }

    private Span dot(PullRow row) {
        PullView pr = row.pull();
        Span dot = Badges.dot(pr.state(), progress.pull(pr.repo(), pr.number()), messages);
        dots.put(PullKey.of(pr), new Dot(dot, pr.state()));
        return dot;
    }

    /**
     * The component tags of the PR as neutral pills, then « #n short title », which opens the PR's drawer, then the
     * WIP pill of a draft. Short of room, the title shrinks to an ellipsis (the whole title in its tooltip); the pills
     * keep their size, and the line wraps.
     */
    private Component pull(PullRow row) {
        PullView pr = row.pull();
        String full = "#" + pr.number() + " " + pr.title();
        List<ComponentTag> tags = pr.componentTags();
        List<Component> parts = new ArrayList<>(tags.size() + 3);
        tags.forEach(tag -> parts.add(Badges.tag(tag, messages)));
        parts.add(Parts.title("#" + pr.number() + " " + pr.shortTitle(), full, () -> drawers.openPull(org, pr)));
        if (pr.draft()) {
            parts.add(Badges.wip(messages));
        }
        HorizontalLayout cell = new HorizontalLayout(parts.toArray(Component[]::new));
        cell.setAlignItems(FlexComponent.Alignment.CENTER);
        cell.getStyle().set("min-width", "0").set("flex-wrap", "wrap");
        return cell;
    }

    private Span updated(PullRow row) {
        Span when = Parts.muted(row.updated());
        updated.put(PullKey.of(row.pull()), when);
        return when;
    }

    private Span build(PullRow row) {
        PullView pr = row.pull();
        Span build = Parts.muted("");
        builds.put(PullKey.of(pr), build);
        show(build, progress.pull(pr.repo(), pr.number()));
        return build;
    }

    /** What the « Merge » cell of a PR shows. */
    private enum MergeCell {
        NONE, BUTTON, ASKED
    }

    private MergeCell mergeState(PullView pr) {
        if (merges.asked(org, pr)) {
            return MergeCell.ASKED;
        }
        return merges.ready(org, pr) ? MergeCell.BUTTON : MergeCell.NONE;
    }

    /** The « Merge » button of a PR ready to merge; « /merge sent » once it was; nothing otherwise. */
    private Div mergeCell(PullRow row) {
        PullView pr = row.pull();
        Div cell = new Div();
        switch (mergeState(pr)) {
            case ASKED -> cell.add(Parts.muted(messages.text("pulls.merge.asked")));
            case BUTTON -> {
                Button merge = new Button(messages.text("pulls.merge"), e -> confirmMerge(pr, cell));
                merge.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_SUCCESS);
                merge.getElement().setAttribute("title", messages.text("pulls.merge.hint"));
                cell.add(merge);
            }
            case NONE -> { }
        }
        return cell;
    }

    /** Asks first: the merge-bot merges for real, as the signed-in user. */
    private void confirmMerge(PullView pr, Div cell) {
        String which = org + "/" + pr.repo() + "#" + pr.number();
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(messages.text("pulls.merge.title", which));
        Span text = new Span(messages.text("pulls.merge.confirm", which, pr.title()));
        text.getStyle().set("display", "block").set("max-width", "28rem");
        dialog.add(text);
        Button post = new Button(messages.text("pulls.merge.ok"), e -> {
            dialog.close();
            merge(pr, cell);
        });
        post.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SUCCESS);
        dialog.getFooter().add(new Button(messages.text("pulls.merge.cancel"), e -> dialog.close()), post);
        dialog.open();
    }

    /** Posts /merge as the signed-in user and says in the cell what became of it. */
    void merge(PullView pr, Div cell) {
        MergeRequests.Outcome outcome = merges.ask(SessionTokens.current(), org, pr);
        cell.removeAll();
        if (outcome == MergeRequests.Outcome.SIGN_IN_AGAIN) {
            cell.add(signInAgain());
            if (UI.getCurrent() != null) {
                signInNotice().open();
            }
            return;
        }
        cell.add(Parts.muted(messages.text("pulls.merge.outcome." + outcome.name())));
    }

    /** Where « Sign in again » leads: it ends the dashboard session, the next page asks CodeFloe again. */
    static final String SIGN_IN_PATH = "/oauth2/logout";

    /** The session holds no CodeFloe token any more: a red pill with the reason and, under it, the way back. */
    Component signInAgain() {
        Span reason = new Span(messages.text("pulls.merge.outcome.SIGN_IN_AGAIN"));
        reason.addClassNames(Theme.PILL, Theme.PILL_ERR);
        Anchor again = new Anchor(SIGN_IN_PATH, messages.text("auth.signInAgain"));
        again.getStyle().set("display", "block").set("font-weight", "700");
        return new Div(reason, again);
    }

    /** The same, as a notice at the top of the page that stays until closed: a muted line in a cell goes unseen. */
    Notification signInNotice() {
        Notification notice = new Notification();
        notice.setPosition(Notification.Position.TOP_CENTER);
        notice.setDuration(0);
        notice.addThemeVariants(NotificationVariant.LUMO_ERROR);
        Anchor again = new Anchor(SIGN_IN_PATH, messages.text("auth.signInAgain"));
        again.getStyle().set("font-weight", "700").set("color", "inherit").set("text-decoration", "underline");
        Button close = new Button("✕", e -> notice.close());
        close.addThemeVariants(ButtonVariant.LUMO_TERTIARY_INLINE);
        close.getElement().setAttribute("aria-label", messages.text("notice.close"));
        HorizontalLayout line = new HorizontalLayout(new Span(messages.text("pulls.merge.outcome.SIGN_IN_AGAIN")),
                again, close);
        line.setAlignItems(FlexComponent.Alignment.CENTER);
        notice.add(line);
        return notice;
    }

    private record Dot(Span dot, CiState state) {
    }

    private record PullKey(String repo, int number) {
        static PullKey of(PullView pr) {
            return new PullKey(pr.repo(), pr.number());
        }
    }
}
