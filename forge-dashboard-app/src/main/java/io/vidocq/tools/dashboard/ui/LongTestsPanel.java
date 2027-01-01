package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Html;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import io.vidocq.tools.dashboard.domain.FuzzRun;
import io.vidocq.tools.dashboard.domain.LongRun;
import io.vidocq.tools.dashboard.forge.ForgeLinks;
import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.ChangeEvent;
import io.vidocq.tools.dashboard.live.LongTestsSnapshot;
import io.vidocq.tools.dashboard.live.LongTestsState;
import io.vidocq.tools.dashboard.ui.model.BenchFigures;
import io.vidocq.tools.dashboard.ui.model.LongTestsModel;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * The long tests, the same for every org: the nightly fuzz runs, the soaks and the benches, each with when it started,
 * how long it ran, the commit it measured and its verdict. The soaks and benches come from result files in the
 * benchmarks repository, the fuzz runs from the forge's run records, which say nothing of what the fuzzers found.
 * Refreshed by push when the long tests loop reads again.
 */
@Dependent
public class LongTestsPanel extends Div {

    /** The runs of a kind listed; the bench figures draw their course from all the runs the snapshot holds. */
    private static final int SHOWN = 10;
    private static final DateTimeFormatter READ_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    private final Messages messages = Texts.current();
    private final LongTestsState state;
    private final ChangeBus bus;
    private final ForgeLinks links;
    private final Span status = new Span();
    private final Span source = Parts.muted("");
    private final Div fuzzSection = new Div();
    private final Div resultsSection = new Div();
    private final Grid<FuzzRun> fuzz = new Grid<>();
    private final Span fuzzEmpty = Parts.muted("");
    private final Grid<LongRun> soaks = new Grid<>();
    private final Span soaksEmpty = Parts.muted("");
    private final Grid<LongRun> benches = new Grid<>();
    private final Span benchesEmpty = Parts.muted("");
    private final Grid<BenchFigures.Row> figures = new Grid<>();
    private final Div figuresSection = new Div();
    private final List<Grid.Column<?>> wideOnly = new ArrayList<>();
    private String monorepo;
    private Map<String, String> versions = Map.of();

    @Inject
    public LongTestsPanel(LongTestsState state, ChangeBus bus, ForgeLinks links) {
        this.state = state;
        this.bus = bus;
        this.links = links;
        setWidthFull();
        configureFuzz();
        configure(soaks);
        configure(benches);
        configureFigures();
        fuzzSection.add(Parts.section(messages.text("tests.fuzz.title")), Parts.muted(messages.text("tests.fuzz.about") + " "
                + messages.text("tests.fuzz.note")), fuzz, fuzzEmpty);
        figuresSection.add(Parts.section(messages.text("tests.figures.title")),
                Parts.muted(messages.text("tests.figures.about")), figures);
        resultsSection.add(source, Parts.section(messages.text("tests.soak.title")),
                Parts.muted(messages.text("tests.soak.about")), soaks, soaksEmpty,
                Parts.section(messages.text("tests.bench.title")), Parts.muted(messages.text("tests.bench.about")),
                benches, benchesEmpty, figuresSection);
        add(status, fuzzSection, resultsSection);
    }

    /** Shows the current state; called once, right after creation. */
    public LongTestsPanel forView() {
        refresh();
        LiveBinding.bind(this, bus, e -> e instanceof ChangeEvent.LongTestsChanged, this::refresh);
        return this;
    }

    /** On a narrow screen, the start, the commit and the verdict only. */
    LongTestsPanel narrow(boolean narrow) {
        wideOnly.forEach(column -> column.setVisible(!narrow));
        fuzz.recalculateColumnWidths();
        soaks.recalculateColumnWidths();
        benches.recalculateColumnWidths();
        return this;
    }

    private void configureFuzz() {
        style(fuzz);
        fuzz.addColumn(r -> LongTestsModel.fuzzCells(r, messages).get(0)).setHeader(messages.text("tests.col.start"))
                .setAutoWidth(true).setFlexGrow(0);
        wideOnly.add(fuzz.addColumn(r -> LongTestsModel.fuzzCells(r, messages).get(1))
                .setHeader(messages.text("tests.col.duration")).setAutoWidth(true).setFlexGrow(0));
        fuzz.addComponentColumn(r -> commit(r.commit())).setHeader(messages.text("tests.col.commit"))
                .setAutoWidth(true).setFlexGrow(0);
        fuzz.addComponentColumn(this::statusCell)
                .setHeader(messages.text("tests.col.status")).setAutoWidth(true).setFlexGrow(1);
    }

    private void configure(Grid<LongRun> grid) {
        style(grid);
        grid.addColumn(r -> LongTestsModel.cells(r, messages).get(0)).setHeader(messages.text("tests.col.start"))
                .setAutoWidth(true).setFlexGrow(0);
        grid.addComponentColumn(LongTestsPanel::name).setHeader(messages.text("tests.col.name")).setAutoWidth(true)
                .setFlexGrow(0);
        wideOnly.add(grid.addColumn(r -> LongTestsModel.cells(r, messages).get(2))
                .setHeader(messages.text("tests.col.duration")).setAutoWidth(true).setFlexGrow(0));
        grid.addComponentColumn(r -> commit(r.commit())).setHeader(messages.text("tests.col.commit"))
                .setAutoWidth(true).setFlexGrow(0);
        grid.addComponentColumn(r -> pill(LongTestsModel.verdict(r.verdict(), messages), verdictClass(r.verdict()),
                null)).setHeader(messages.text("tests.col.verdict")).setAutoWidth(true).setFlexGrow(0);
        wideOnly.add(grid.addColumn(LongRun::headline).setHeader(messages.text("tests.col.summary")).setFlexGrow(1));
        wideOnly.add(grid.addComponentColumn(this::reportCell).setHeader("").setAutoWidth(true).setFlexGrow(0));
    }

    private void configureFigures() {
        style(figures);
        figures.addColumn(BenchFigures.Row::bench).setHeader(messages.text("tests.col.name")).setAutoWidth(true)
                .setFlexGrow(0);
        figures.addColumn(BenchFigures.Row::figure).setHeader(messages.text("tests.col.figure")).setAutoWidth(true)
                .setFlexGrow(1);
        figures.addColumn(BenchFigures.Row::latest).setHeader(messages.text("tests.col.latest")).setAutoWidth(true)
                .setFlexGrow(0);
        figures.addColumn(BenchFigures.Row::change).setHeader(messages.text("tests.col.change")).setAutoWidth(true)
                .setFlexGrow(0);
        figures.addComponentColumn(LongTestsPanel::course).setHeader(messages.text("tests.col.course"))
                .setAutoWidth(true).setFlexGrow(0);
    }

    /** The course of a figure over the runs of its bench, a small line; nothing with a single run. */
    static Component course(BenchFigures.Row row) {
        if (row.course().isEmpty()) {
            return new Span();
        }
        Span line = new Span(new Html(Sparkline.svg(row.course(), 90, 20)));
        line.getElement().setAttribute("title", row.courseTitle());
        line.getStyle().set("color", "var(--lumo-primary-color)");
        return line;
    }

    private static void style(Grid<?> grid) {
        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_NO_BORDER);
        grid.setAllRowsVisible(true);
        grid.setSelectionMode(Grid.SelectionMode.NONE);
    }

    /** The name, with the host it ran on as its tooltip. */
    private static Component name(LongRun run) {
        Span name = new Span(run.name());
        if (run.host() != null) {
            name.getElement().setAttribute("title", run.host());
        }
        return name;
    }

    /** The fuzz run's status, a link to its page on the forge when it has one. */
    Component statusCell(FuzzRun run) {
        return pill(LongTestsModel.fuzzCells(run, messages).get(3), fuzzClass(run.status()), run.url());
    }

    /** A link to the report, nothing when the file has none. */
    Component reportCell(LongRun run) {
        return run.report() == null ? new Span() : Parts.link(messages.text("tests.report"), run.report());
    }

    /** The commit, with the Vidocq version it holds when known, a link to its page in the monorepo once the snapshot names it. */
    Component commit(String sha) {
        if (sha == null) {
            return new Span("—");
        }
        int slash = monorepo == null ? -1 : monorepo.indexOf('/');
        String url = slash < 0 ? null
                : links.repo(monorepo.substring(0, slash), monorepo.substring(slash + 1)) + "/commit/" + sha;
        String version = versions.get(sha);
        String text = (version == null ? "" : version + " · ") + LongTestsModel.shortCommit(sha);
        return url == null ? new Span(text) : Parts.link(text, url);
    }

    /** A pill, a link to the run's page when it has one. */
    private static Component pill(String text, String style, String url) {
        if (url == null) {
            Span pill = new Span(text);
            pill.addClassNames(Theme.PILL, style);
            return pill;
        }
        Anchor link = Parts.link(text, url);
        link.addClassNames(Theme.PILL, style);
        return link;
    }

    private static String verdictClass(LongRun.Verdict verdict) {
        return switch (verdict) {
            case PASSED -> Theme.PILL_OK;
            case FAILED -> Theme.PILL_ERR;
            case INFO -> Theme.PILL_PENDING;
        };
    }

    private static String fuzzClass(String status) {
        return switch (status) {
            case "success" -> Theme.PILL_OK;
            case "failure" -> Theme.PILL_ERR;
            case "running" -> Theme.PILL_WIP;
            default -> Theme.PILL_PENDING;
        };
    }

    void refresh() {
        LongTestsSnapshot snapshot = state.snapshot();
        monorepo = snapshot.monorepo();
        versions = snapshot.versions();
        switch (snapshot.status()) {
            case WAITING -> {
                status.setText(messages.text("tests.waiting"));
                fuzzSection.setVisible(false);
                resultsSection.setVisible(false);
            }
            case NO_ACCESS -> {
                status.setText(messages.text("tests.noAccess", snapshot.repo()));
                fuzzSection.setVisible(true);
                resultsSection.setVisible(false);
                show(fuzz, fuzzEmpty, snapshot.fuzz());
            }
            case READY -> {
                status.setText("");
                fuzzSection.setVisible(true);
                resultsSection.setVisible(true);
                source.setText(messages.text("tests.source", snapshot.repo(), READ_AT.format(snapshot.readAt())));
                show(fuzz, fuzzEmpty, snapshot.fuzz());
                show(soaks, soaksEmpty, snapshot.soaks());
                show(benches, benchesEmpty, snapshot.benches().stream().limit(SHOWN).toList());
                List<BenchFigures.Row> rows = BenchFigures.rows(snapshot.benches());
                figures.setItems(rows);
                figuresSection.setVisible(!rows.isEmpty());
            }
        }
    }

    private <T> void show(Grid<T> grid, Span empty, List<T> items) {
        grid.setItems(items);
        grid.setVisible(!items.isEmpty());
        empty.setText(items.isEmpty() ? messages.text("tests.empty") : "");
        empty.setVisible(items.isEmpty());
    }
}
