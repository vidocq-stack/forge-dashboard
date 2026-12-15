package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Span;
import io.vidocq.tools.dashboard.forge.ForgeIssue;
import io.vidocq.tools.dashboard.forge.ForgeLinks;
import io.vidocq.tools.dashboard.forge.ForgeMilestone;
import io.vidocq.tools.dashboard.forge.ForgeTag;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.RoadmapSnapshot;
import io.vidocq.tools.dashboard.live.RoadmapState;
import io.vidocq.tools.dashboard.roadmap.PlanRow;
import io.vidocq.tools.dashboard.roadmap.RoadmapReport;
import io.vidocq.tools.dashboard.roadmap.RoadmapVersion;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The roadmap panel on the state the loop leaves; the main view gets it from Vauban (MainViewIntegrationTest). */
class RoadmapPanelTest {

    private static final Instant READ = Instant.parse("2026-12-15T10:02:00Z");
    private static final String REPO = "Vidocq/vidocq";

    private static RoadmapPanel panel(RoadmapSnapshot snapshot) {
        ChangeBus bus = new ChangeBus();
        RoadmapState state = new RoadmapState(bus);
        state.set(snapshot);
        return TestUi.get(Locale.FRENCH,
                () -> new RoadmapPanel(state, bus, new ForgeLinks("https://codefloe.com")).forView());
    }

    private static List<ForgeIssue> issues(int id, int closed, int open) {
        List<ForgeIssue> list = new ArrayList<>();
        for (int i = 0; i < closed + open; i++) {
            list.add(new ForgeIssue(id * 100 + i, "ticket " + i, i < closed ? "closed" : "open", List.of(), "",
                    "https://codefloe.com/Vidocq/vidocq/issues/" + (id * 100 + i)));
        }
        return list;
    }

    private static RoadmapSnapshot ready() {
        List<ForgeMilestone> milestones = List.of(
                new ForgeMilestone(10, "0.5.0", "open", 0, 6, null, ""),
                new ForgeMilestone(11, "0.6.0", "open", 2, 6, Instant.parse("2027-01-15T00:00:00Z"), ""));
        RoadmapReport report = RoadmapReport.of(milestones,
                List.of(new ForgeTag("v0.5.0", Instant.parse("2026-12-01T00:00:00Z"))),
                List.of(new PlanRow("0.5.0", "Things", "released on 2026-12-01"), new PlanRow("0.6.0", "More", "Q1")),
                Map.of(10, issues(10, 6, 0), 11, issues(11, 6, 2)), Instant.parse("2026-12-15T10:00:00Z"));
        return RoadmapSnapshot.ready(REPO, report, READ);
    }

    @Test
    void waitingUntilTheFirstPass() {
        assertTrue(texts(panel(RoadmapSnapshot.WAITING)).contains("Lecture de la roadmap…"));
    }

    @Test
    void noAccess() {
        RoadmapPanel panel = panel(RoadmapSnapshot.noAccess(REPO, READ));
        assertTrue(texts(panel).contains("Le dashboard ne peut pas lire Vidocq/vidocq : son jeton CodeFloe n'a pas "
                + "accès à ce dépôt, ou le dépôt n'existe pas."), texts(panel).toString());
        assertTrue(grids(panel).stream().noneMatch(Component::isVisible) || grids(panel).stream()
                .noneMatch(g -> g.isVisible() && isInVisibleBody(g)), "no grid");
    }

    private static boolean isInVisibleBody(Component c) {
        return c.getParent().map(p -> p.isVisible() && isInVisibleBody(p)).orElse(true);
    }

    /** The upcoming versions first, the released after, each with its percentage. */
    @Test
    @SuppressWarnings("unchecked")
    void theVersionsAreListedByStatus() {
        RoadmapPanel panel = panel(ready());
        List<Grid<RoadmapVersion>> grids = grids(panel).stream().map(g -> (Grid<RoadmapVersion>) g).toList();
        assertEquals(List.of("Version", "État", "Avancement", "Faits", "Date", "Contenu"),
                grids.getFirst().getColumns().stream().map(Grid.Column::getHeaderText).toList());
        assertEquals(List.of("0.6.0"), titles(grids.get(0)));
        assertEquals(List.of("0.5.0"), titles(grids.get(1)));
        assertEquals(75, grids.get(0).getGenericDataView().getItems().findFirst().orElseThrow().percent());
    }

    /** What the sources disagree on is said, with a link to the milestone to fix. */
    @Test
    void theInconsistenciesAreShownWithALinkToTheMilestone() {
        RoadmapPanel panel = panel(ready());

        List<String> texts = texts(panel);
        assertTrue(texts.stream().anyMatch(t -> t.startsWith("⚠ Incohérences à corriger (1)")), texts.toString());
        assertTrue(texts.stream().anyMatch(t -> t.startsWith("0.5.0 est livrée (son tag existe) mais son jalon est "
                + "encore ouvert")), texts.toString());
        assertTrue(descendants(panel).anyMatch(c -> c instanceof Anchor a
                && a.getHref().equals("https://codefloe.com/Vidocq/vidocq/milestone/10")
                && a.getText().equals("Jalon 0.5.0")), "link to the milestone");
    }

    /** No disagreement: no box. */
    @Test
    void noInconsistencyNoBox() {
        RoadmapReport report = RoadmapReport.of(
                List.of(new ForgeMilestone(11, "0.6.0", "open", 2, 6, null, "")), List.of(), null,
                Map.of(11, issues(11, 6, 2)), Instant.parse("2026-12-15T10:00:00Z"));
        RoadmapPanel panel = panel(RoadmapSnapshot.ready(REPO, report, READ));
        assertTrue(texts(panel).stream().noneMatch(t -> t.contains("Incohérences")), texts(panel).toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void narrowKeepsTheVersionAndItsProgress() {
        RoadmapPanel panel = panel(ready());
        panel.narrow(true);
        Grid<RoadmapVersion> grid = (Grid<RoadmapVersion>) grids(panel).getFirst();
        assertEquals(List.of("Version", "Avancement", "Faits"), grid.getColumns().stream()
                .filter(Grid.Column::isVisible).map(Grid.Column::getHeaderText).toList());
        assertFalse(grid.getColumns().isEmpty());
    }

    private static List<String> titles(Grid<RoadmapVersion> grid) {
        return grid.getGenericDataView().getItems().map(RoadmapVersion::title).toList();
    }

    private static List<Grid<?>> grids(Component root) {
        return descendants(root).filter(Grid.class::isInstance).<Grid<?>>map(c -> (Grid<?>) c).toList();
    }

    private static List<String> texts(Component root) {
        return descendants(root).filter(c -> c instanceof Span s && s.isVisible()).map(c -> ((Span) c).getText())
                .toList();
    }

    private static Stream<Component> descendants(Component root) {
        return Stream.concat(Stream.of(root), root.getChildren().flatMap(RoadmapPanelTest::descendants));
    }
}
