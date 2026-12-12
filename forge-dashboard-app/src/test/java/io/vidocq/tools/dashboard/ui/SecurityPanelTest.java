package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import io.vidocq.tools.dashboard.forge.ForgeLinks;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.SecuritySnapshot;
import io.vidocq.tools.dashboard.live.SecurityState;
import io.vidocq.tools.dashboard.security.IssueState;
import io.vidocq.tools.dashboard.security.Profile;
import io.vidocq.tools.dashboard.security.SecurityFixtures;
import io.vidocq.tools.dashboard.security.SecurityReport;
import io.vidocq.tools.dashboard.ui.model.SecurityModel;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The security panel on the state the loop leaves; the main view gets it from Vauban (MainViewIntegrationTest). */
class SecurityPanelTest {

    private static final Instant READ = Instant.parse("2026-12-12T14:02:00Z");

    private static SecurityPanel panel(SecuritySnapshot snapshot) {
        ChangeBus bus = new ChangeBus();
        SecurityState state = new SecurityState(bus);
        state.set(snapshot);
        return TestUi.get(Locale.FRENCH,
                () -> new SecurityPanel(state, bus, new ForgeLinks("https://codefloe.com")).forView());
    }

    private static SecuritySnapshot ready() {
        SecurityReport report = SecurityReport.of(SecurityFixtures.scans(), SecurityFixtures.issues(),
                SecurityFixtures.components(), SecurityFixtures.runtimeModules());
        return SecuritySnapshot.ready(SecurityFixtures.SCANS, SecurityFixtures.MONOREPO, report,
                SecurityFixtures.SCANS_HEAD, READ);
    }

    @Test
    void waitingUntilTheFirstPass() {
        assertTrue(texts(panel(SecuritySnapshot.WAITING)).contains("Lecture des scans de sécurité…"));
    }

    /** The token cannot read the private repository: the tab says which one, and shows nothing else. */
    @Test
    void noAccess() {
        SecurityPanel panel = panel(SecuritySnapshot.noAccess("Vidocq/vidocq-security-scans", "Vidocq/vidocq", READ));
        assertTrue(texts(panel).contains("Le dashboard ne peut pas lire Vidocq/vidocq-security-scans : son jeton "
                + "CodeFloe n'a pas accès à ce dépôt privé, ou le dépôt n'existe pas."), texts(panel).toString());
        assertTrue(grids(panel).stream().noneMatch(Component::isVisible), "no grid");
    }

    /** The profiles, then the total; a click on a profile unfolds its components. */
    @Test
    void theProfilesUnfold() {
        SecurityPanel panel = panel(ready());
        @SuppressWarnings("unchecked")
        Grid<SecurityModel.Row> summary = (Grid<SecurityModel.Row>) grids(panel).getFirst();
        assertEquals(List.of("Profil", "Dernier scan", "Scannés", "Critiques", "Hautes", "Moyennes", "Basses",
                "Findings", "Sans issue", "Ouverts", "Corrigés", "Écartés", "% corrigés", "% avec issue", "Issues"),
                headers(summary));
        assertEquals(6, rows(summary).size());

        panel.toggle(Profile.CORE);
        assertEquals(List.of("Core", "vauban", "champollion", "cassini"),
                rows(summary).subList(0, 4).stream().map(SecurityModel.Row::name).toList());

        panel.narrow(true);
        assertEquals(List.of("Profil", "Dernier scan", "Findings", "% corrigés"), visibleHeaders(summary));
    }

    /**
     * A name takes the class of the worst severity remaining and gives the reason in its tooltip; a clean one has a
     * tick; one never scanned stays neutral.
     */
    @Test
    void namesAreColouredByWhatRemains() {
        SecurityPanel panel = panel(ready());
        panel.toggle(Profile.WEB);
        @SuppressWarnings("unchecked")
        Grid<SecurityModel.Row> summary = (Grid<SecurityModel.Row>) grids(panel).getFirst();
        List<SecurityModel.Row> rows = rows(summary);

        Component foy = TestUi.get(Locale.FRENCH, () -> panel.name(row(rows, "foy")));
        assertTrue(foy.getElement().getClassList().contains(Theme.REMAINING_LOW));
        assertEquals("Restent : 13 basses", foy.getElement().getAttribute("title"));
        Component web = panel.name(row(rows, "Web"));
        assertTrue(web.getElement().getClassList().contains(Theme.REMAINING_MEDIUM));
        assertTrue(web.getElement().getAttribute("title").endsWith("Restent : 1 moyenne, 16 basses"),
                web.getElement().getAttribute("title"));
        Component runtime = panel.name(row(rows, "Runtime"));
        assertTrue(runtime.getElement().getClassList().contains(Theme.CLEAN));
        assertTrue(((Button) runtime).getText().endsWith("✓"), ((Button) runtime).getText());
        Component peano = panel.name(row(rows, "peano"));
        assertTrue(peano.getElement().getClassList().isEmpty(), "never scanned: neutral");
        assertEquals(null, peano.getElement().getAttribute("title"));
    }

    private static SecurityModel.Row row(List<SecurityModel.Row> rows, String name) {
        return rows.stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow();
    }

    /** The issues, filtered by state. */
    @Test
    void theIssuesFilterByState() {
        SecurityPanel panel = panel(ready());
        @SuppressWarnings("unchecked")
        ComboBox<IssueState> state = (ComboBox<IssueState>) descendants(panel)
                .filter(c -> c instanceof ComboBox<?> box && "État".equals(box.getLabel())).findFirst().orElseThrow();
        state.setValue(IssueState.OPEN);
        @SuppressWarnings("unchecked")
        Grid<SecurityModel.IssueRow> issues = (Grid<SecurityModel.IssueRow>) grids(panel).get(1);
        List<SecurityModel.IssueRow> shown = rows(issues);
        assertEquals(20, shown.size());
        assertTrue(shown.stream().allMatch(i -> i.state() == IssueState.OPEN));
        assertTrue(texts(panel).contains("101 autres issues ont été relevées hors des scans : elles ne sont pas "
                + "comptées."), texts(panel).toString());
    }

    private static List<Grid<?>> grids(Component root) {
        return descendants(root).filter(Grid.class::isInstance).<Grid<?>>map(c -> (Grid<?>) c).toList();
    }

    private static <T> List<T> rows(Grid<T> grid) {
        return grid.getGenericDataView().getItems().toList();
    }

    private static List<String> headers(Grid<?> grid) {
        return grid.getColumns().stream().map(Grid.Column::getHeaderText).toList();
    }

    private static List<String> visibleHeaders(Grid<?> grid) {
        return grid.getColumns().stream().filter(Grid.Column::isVisible).map(Grid.Column::getHeaderText).toList();
    }

    private static List<String> texts(Component root) {
        return descendants(root).filter(c -> c instanceof Span s && s.isVisible()).map(c -> ((Span) c).getText())
                .toList();
    }

    private static Stream<Component> descendants(Component root) {
        return Stream.concat(Stream.of(root), root.getChildren().flatMap(SecurityPanelTest::descendants));
    }
}
