package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Span;
import io.vidocq.tools.dashboard.domain.FuzzRun;
import io.vidocq.tools.dashboard.domain.LongRun;
import io.vidocq.tools.dashboard.forge.ForgeLinks;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.LongTestsSnapshot;
import io.vidocq.tools.dashboard.live.LongTestsState;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The long tests panel on the state the loop leaves; the main view gets it from Vauban (MainViewIntegrationTest). */
class LongTestsPanelTest {

    private static final Instant START = Instant.parse("2026-12-27T18:22:28Z");
    private static final Instant READ = Instant.parse("2026-12-30T10:00:00Z");
    private static final String REPO = "Vidocq/vidocq-benchmarks";
    private static final String MONO = "Vidocq/vidocq";

    private static LongTestsPanel panel(LongTestsSnapshot snapshot) {
        ChangeBus bus = new ChangeBus();
        LongTestsState state = new LongTestsState(bus);
        state.set(snapshot);
        return TestUi.get(Locale.FRENCH,
                () -> new LongTestsPanel(state, bus, new ForgeLinks("https://codefloe.com")).forView());
    }

    private static LongRun soak() {
        return new LongRun("soak", "release-12h", "d0b3d04331a7ee", START, START.plusSeconds(43_200),
                LongRun.Verdict.PASSED, "macuntu", "38.1 M requêtes, 0 erreur", List.of(),
                "https://codefloe.com/Vidocq/vidocq-benchmarks/src/branch/main/BENCH.md#soak");
    }

    private static FuzzRun fuzz() {
        return new FuzzRun("aaaaaaaaaaaa", START, START.plusSeconds(3600), "success",
                "https://codefloe.com/Vidocq/vidocq/actions/runs/9");
    }

    private static LongTestsSnapshot ready() {
        return new LongTestsSnapshot(LongTestsSnapshot.Status.READY, REPO, MONO, List.of(soak()), List.of(),
                List.of(fuzz()), READ);
    }

    /** The version next to the short commit, the link unchanged; a commit without version shows itself alone. */
    @Test
    void aCommitShowsItsVersion() {
        LongTestsPanel panel = panel(new LongTestsSnapshot(LongTestsSnapshot.Status.READY, REPO, MONO,
                List.of(soak()), List.of(), List.of(fuzz()), java.util.Map.of("d0b3d04331a7ee", "1.0.0-SNAPSHOT"),
                READ));
        assertEquals("1.0.0-SNAPSHOT · d0b3d04331", ((Anchor) panel.commit("d0b3d04331a7ee")).getText());
        assertTrue(((Anchor) panel.commit("d0b3d04331a7ee")).getHref().endsWith("/commit/d0b3d04331a7ee"));
        assertEquals("aaaaaaaaaa", ((Anchor) panel.commit("aaaaaaaaaaaa")).getText());
    }

    /** Each kind says what it is, and the benches' figures come with their course over the runs. */
    @Test
    void theKindsAreExplainedAndTheBenchFiguresListed() {
        LongRun older = new LongRun("bench", "jsp", "aaaaaaaaaa", START, START.plusSeconds(60), LongRun.Verdict.INFO,
                null, "", List.of(new LongRun.Figure("p99", "4 ms", null, 4.0, "ms")), null);
        LongRun newer = new LongRun("bench", "jsp", "bbbbbbbbbb", START.plusSeconds(86_400), null,
                LongRun.Verdict.INFO, null, "", List.of(new LongRun.Figure("p99", "2 ms", -50.0, 2.0, "ms")), null);
        LongTestsPanel panel = panel(new LongTestsSnapshot(LongTestsSnapshot.Status.READY, REPO, MONO,
                List.of(soak()), List.of(newer, older), List.of(fuzz()), READ));

        String all = String.join("\n", texts(panel));
        assertTrue(all.contains("Le fuzzing envoie"), all);
        assertTrue(all.contains("Un soak garde"), all);
        assertTrue(all.contains("Un bench mesure"), all);
        assertTrue(all.contains("Les chiffres du run le plus récent"), all);
        assertEquals("4.0 → 2.0 ms",
                ((Span) LongTestsPanel.course(io.vidocq.tools.dashboard.ui.model.BenchFigures.rows(List.of(newer, older))
                        .getFirst())).getElement().getAttribute("title"));
    }

    /** The list shows the newest ten runs; the figures and their course use the whole history. */
    @Test
    @SuppressWarnings("unchecked")
    void theBenchListShowsTenRunsWhileTheCourseUsesThemAll() {
        List<LongRun> benches = new java.util.ArrayList<>();
        for (int i = 12; i >= 1; i--) {
            benches.add(new LongRun("bench", "jsp", "a" + String.format("%09d", i), START.plusSeconds(86_400L * i),
                    null, LongRun.Verdict.INFO, null, "",
                    List.of(new LongRun.Figure("p99", i + " ms", null, (double) i, "ms")), null));
        }
        LongTestsPanel panel = panel(new LongTestsSnapshot(LongTestsSnapshot.Status.READY, REPO, MONO,
                List.of(soak()), benches, List.of(fuzz()), READ));

        List<Grid<?>> grids = grids(panel);
        assertEquals(10L, ((Grid<LongRun>) grids.get(2)).getGenericDataView().getItems().count());
        var row = ((Grid<io.vidocq.tools.dashboard.ui.model.BenchFigures.Row>) grids.get(3)).getGenericDataView()
                .getItems().findFirst().orElseThrow();
        assertEquals(12, row.course().size());
    }

    @Test
    void waitingUntilTheFirstPass() {
        assertTrue(texts(panel(LongTestsSnapshot.WAITING)).contains("Lecture des tests longs…"));
    }

    /** Four tables, fuzzing first: what runs every night, then the soaks, the benches and the bench figures. */
    @Test
    @SuppressWarnings("unchecked")
    void fuzzSoakAndBenchAreListed() {
        LongTestsPanel panel = panel(ready());

        List<Grid<?>> grids = grids(panel);
        assertEquals(4, grids.size());
        assertEquals(List.of("Début", "Durée", "Commit", "Statut"),
                grids.get(0).getColumns().stream().map(Grid.Column::getHeaderText).toList());
        assertEquals(List.of("Début", "Nom", "Durée", "Commit", "Verdict", "Résumé", ""),
                grids.get(1).getColumns().stream().map(Grid.Column::getHeaderText).toList());
        assertEquals(1L, ((Grid<FuzzRun>) grids.get(0)).getGenericDataView().getItems().count());
        assertEquals(1L, ((Grid<LongRun>) grids.get(1)).getGenericDataView().getItems().count());
        assertEquals(0L, ((Grid<LongRun>) grids.get(2)).getGenericDataView().getItems().count());
    }

    /** The commit is a link to the monorepo's commit page; a run has a link to its report when it has one. */
    @Test
    void theCommitIsALinkAndTheReportToo() {
        LongTestsPanel panel = panel(ready());

        assertEquals("https://codefloe.com/Vidocq/vidocq/commit/d0b3d04331a7ee",
                ((Anchor) panel.commit("d0b3d04331a7ee")).getHref());
        assertEquals("d0b3d04331", ((Anchor) panel.commit("d0b3d04331a7ee")).getText());
        assertEquals("https://codefloe.com/Vidocq/vidocq-benchmarks/src/branch/main/BENCH.md#soak",
                ((Anchor) panel.reportCell(soak())).getHref());
        assertEquals("https://codefloe.com/Vidocq/vidocq/actions/runs/9", ((Anchor) panel.statusCell(fuzz())).getHref());
        assertTrue(panel.reportCell(new LongRun("bench", "n", "abcdef0", START, null, LongRun.Verdict.INFO, null, "",
                List.of(), null)) instanceof Span, "no report, no link");
    }

    /** Nothing written yet: the table says so rather than showing an empty frame. */
    @Test
    void anEmptyListSaysSo() {
        assertTrue(texts(panel(ready())).stream().filter("Aucun résultat pour l'instant."::equals).count() >= 1);
    }

    /** The results repository is unreadable: the message, and the fuzz runs, which come from elsewhere, stay. */
    @Test
    void noAccessStillShowsTheFuzzRuns() {
        LongTestsPanel panel = panel(new LongTestsSnapshot(LongTestsSnapshot.Status.NO_ACCESS, REPO, MONO, List.of(),
                List.of(), List.of(fuzz()), READ));

        assertTrue(texts(panel).stream().anyMatch(t -> t.startsWith("Le dashboard ne peut pas lire "
                + REPO)), texts(panel).toString());
        List<Grid<?>> visible = grids(panel).stream().filter(g -> visible(g)).toList();
        assertEquals(1, visible.size(), "the fuzz table only");
    }

    /** What the fuzzers find stays private: the tab says that it shows the status of the run, and nothing more. */
    @Test
    void theFuzzNoteSaysThatFindingsStayPrivate() {
        assertTrue(texts(panel(ready())).stream().anyMatch(t -> t.contains("reste privé")));
    }

    private static boolean visible(Component c) {
        return c.isVisible() && c.getParent().map(LongTestsPanelTest::visible).orElse(true);
    }

    private static List<Grid<?>> grids(Component root) {
        return descendants(root).filter(Grid.class::isInstance).<Grid<?>>map(c -> (Grid<?>) c).toList();
    }

    private static List<String> texts(Component root) {
        return descendants(root).filter(c -> c instanceof Span s && visible(s)).map(c -> ((Span) c).getText())
                .toList();
    }

    private static Stream<Component> descendants(Component root) {
        return Stream.concat(Stream.of(root), root.getChildren().flatMap(LongTestsPanelTest::descendants));
    }
}
