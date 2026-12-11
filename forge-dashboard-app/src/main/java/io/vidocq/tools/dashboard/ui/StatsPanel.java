package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import io.vidocq.tools.dashboard.domain.Formats;
import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.store.PullStat;
import io.vidocq.tools.dashboard.store.RunnerStat;
import io.vidocq.tools.dashboard.store.StatsQueries;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * The figures of an org over 7, 30 or 90 days (the period of the committers view): its pull requests closed, for all
 * its repositories then each one (time from opening to merge, CI runs, wait after the last job); then per runner, and
 * per job and runner, how many jobs finished, how many failed or were cancelled, and the spread of their durations.
 * Read when shown and when the period changes, not at each pass of the loops: the figures span days.
 */
@Dependent
public class StatsPanel extends Div {

    private final Messages messages = Texts.current();
    private final StatsQueries stats;
    private final Clock clock;
    private final Map<Integer, Button> periodButtons = new LinkedHashMap<>();
    private final Div body = new Div();
    private String org;
    private int periodDays;
    private IntConsumer savePeriod;

    @Inject
    public StatsPanel(StatsQueries stats, Clock clock) {
        this.stats = stats;
        this.clock = clock;
        setWidthFull();
        HorizontalLayout controls = new HorizontalLayout(new Span(messages.text("committers.period")));
        controls.setAlignItems(FlexComponent.Alignment.CENTER);
        controls.getStyle().set("gap", "var(--lumo-space-s)");
        controls.setSpacing(false);
        HorizontalLayout periods = Parts.toggle();
        for (int days : CommittersPanel.PERIODS) {
            Button b = new Button(messages.text("duration.days", days), e -> {
                periodDays = days;
                savePeriod.accept(days);
                markPeriod();
                refresh();
            });
            b.addThemeVariants(ButtonVariant.LUMO_SMALL);
            periodButtons.put(days, b);
            periods.add(b);
        }
        controls.add(periods);
        add(controls, body);
    }

    /** Shows {@code org} over {@code periodDays}; a period change is handed to {@code savePeriod}. */
    public StatsPanel forOrg(String org, int periodDays, IntConsumer savePeriod) {
        this.org = org;
        this.periodDays = periodDays;
        this.savePeriod = savePeriod;
        markPeriod();
        refresh();
        return this;
    }

    private void markPeriod() {
        periodButtons.forEach((days, b) -> {
            b.removeThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_CONTRAST);
            b.addThemeVariants(days == periodDays ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_CONTRAST);
        });
    }

    private void refresh() {
        Instant from = clock.instant().minus(Duration.ofDays(periodDays));
        List<PullStat> pulls = stats.pullStats(org, from);
        List<RunnerStat> perRunner = stats.runnerStats(org, from, false);
        body.removeAll();
        if (pulls.isEmpty() && perRunner.isEmpty()) {
            body.add(new Span(messages.text("stats.empty", periodDays, org)));
            return;
        }
        if (!pulls.isEmpty()) {
            body.add(Parts.section(messages.text("stats.pulls")), pullGrid(pulls),
                    Parts.muted(messages.text("stats.pullsNote")));
        }
        if (!perRunner.isEmpty()) {
            body.add(Parts.section(messages.text("stats.runners")), grid(perRunner, false),
                    Parts.section(messages.text("stats.jobs")), grid(stats.runnerStats(org, from, true), true),
                    Parts.muted(messages.text("stats.durationsNote")));
        }
    }

    private Component pullGrid(List<PullStat> rows) {
        Grid<PullStat> grid = new Grid<>();
        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_NO_BORDER);
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        grid.setAllRowsVisible(true);
        grid.addColumn(r -> r.repo() == null ? messages.text("stats.allRepos") : r.repo())
                .setHeader(messages.text("stats.column.repo")).setAutoWidth(true).setFlexGrow(1);
        column(grid, "stats.column.merged", r -> Long.toString(r.merged()));
        column(grid, "stats.column.givenUp", r -> Long.toString(r.closed()));
        column(grid, "stats.column.min", r -> duration(r.min()));
        column(grid, "stats.column.median", r -> duration(r.median()));
        column(grid, "stats.column.mean", r -> duration(r.mean()));
        column(grid, "stats.column.p90", r -> duration(r.p90()));
        column(grid, "stats.column.max", r -> duration(r.max()));
        column(grid, "stats.column.ciRuns", r -> runs(r.ciRuns()));
        column(grid, "stats.column.waitAfterCi", r -> duration(r.waitAfterCi()));
        grid.setItems(rows);
        return grid;
    }

    private Component grid(List<RunnerStat> rows, boolean perJob) {
        Grid<RunnerStat> grid = new Grid<>();
        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_NO_BORDER);
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        grid.setAllRowsVisible(true);
        if (perJob) {
            grid.addColumn(RunnerStat::job).setHeader(messages.text("stats.column.job")).setAutoWidth(true)
                    .setFlexGrow(1);
        }
        grid.addColumn(RunnerStat::runner).setHeader(messages.text("stats.column.runner")).setAutoWidth(true)
                .setFlexGrow(1);
        column(grid, "stats.column.jobs", r -> Long.toString(r.jobs()));
        column(grid, "stats.column.failures", r -> share(r.failures(), r.jobs()));
        column(grid, "stats.column.cancelled", r -> share(r.cancelled(), r.jobs()));
        column(grid, "stats.column.min", r -> duration(r.min()));
        column(grid, "stats.column.median", r -> duration(r.median()));
        column(grid, "stats.column.mean", r -> duration(r.mean()));
        column(grid, "stats.column.p90", r -> duration(r.p90()));
        column(grid, "stats.column.max", r -> duration(r.max()));
        grid.setItems(rows);
        return grid;
    }

    private <T> void column(Grid<T> grid, String header, Function<T, String> value) {
        grid.addColumn(value::apply).setHeader(messages.text(header)).setAutoWidth(true).setFlexGrow(0)
                .setTextAlign(ColumnTextAlign.END);
    }

    private String duration(Duration d) {
        return d == null ? "—" : Formats.duration(d, messages);
    }

    /** A median of runs: {@code 2}, or {@code 1.5} between two; {@code —} without a run. */
    private static String runs(Double median) {
        if (median == null) {
            return "—";
        }
        return median % 1 == 0 ? Long.toString(median.longValue()) : String.format(Locale.ROOT, "%.1f", median);
    }

    /** {@code 0}, or {@code 3 (12 %)}. */
    private static String share(long part, long total) {
        return part == 0 ? "0" : String.format(Locale.ROOT, "%d (%.0f %%)", part, 100.0 * part / total);
    }
}
