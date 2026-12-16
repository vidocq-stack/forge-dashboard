package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Span;
import io.vidocq.tools.dashboard.forge.ForgeLinks;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.SecuritySnapshot;
import io.vidocq.tools.dashboard.live.SecurityState;
import io.vidocq.tools.dashboard.security.Counts;
import io.vidocq.tools.dashboard.security.IssueState;
import io.vidocq.tools.dashboard.security.Profile;
import io.vidocq.tools.dashboard.security.Remaining;
import io.vidocq.tools.dashboard.security.SecurityFixtures;
import io.vidocq.tools.dashboard.security.SecurityReport;
import io.vidocq.tools.dashboard.security.Tally;
import io.vidocq.tools.dashboard.ui.model.SecurityModel;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        SecurityReport counting = SecurityReport.of(SecurityFixtures.scans(), SecurityFixtures.issues(),
                SecurityFixtures.components(), SecurityFixtures.runtimeModules(), true);
        return SecuritySnapshot.ready(SecurityFixtures.SCANS, SecurityFixtures.MONOREPO, report, counting,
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
        assertEquals(List.of("Profil", "Dernier scan", "Scannés", "Détectés", "Ouverts", "Corrigés", "Sans issue",
                "% corrigés"), headers(summary));
        assertEquals(6, rows(summary).size());

        panel.toggle(Profile.CORE);
        assertEquals(List.of("Core", "vauban", "champollion", "cassini"),
                rows(summary).subList(0, 4).stream().map(SecurityModel.Row::name).toList());

        panel.narrow(true);
        assertEquals(List.of("Profil", "Dernier scan", "Scannés", "% corrigés"), visibleHeaders(summary));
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
        assertTrue(runtime.getElement().getClassList().isEmpty(), "partly scanned: not clean");
        assertFalse(((Button) runtime).getText().endsWith("✓"), ((Button) runtime).getText());
        Component peano = panel.name(row(rows, "peano"));
        assertTrue(peano.getElement().getClassList().isEmpty(), "never scanned: neutral");
        assertEquals(null, peano.getElement().getAttribute("title"));
    }

    /** The columns of four figures name their severities: C, H, M, L in English, C, H, M, B in French. */
    @Test
    void theFigureColumnsNameTheirSeverities() {
        SecurityPanel panel = panel(ready());
        @SuppressWarnings("unchecked")
        Grid<SecurityModel.Row> summary = (Grid<SecurityModel.Row>) grids(panel).getFirst();
        Grid.Column<?> open = summary.getColumns().get(4);
        Grid.Column<?> fixed = summary.getColumns().get(5);
        for (Grid.Column<?> column : List.of(open, fixed)) {
            Component letters = column.getHeaderComponent().getChildren().toList().get(1);
            assertEquals(List.of("C", "H", "M", "B"), texts(letters));
            assertEquals(List.of("Critiques", "Hautes", "Moyennes", "Basses"), letters.getChildren()
                    .map(c -> c.getElement().getAttribute("title")).toList());
        }
        assertEquals("Ouverts", title(open));
        assertEquals("Corrigés", title(fixed));
    }

    /** Detected: every finding, its split in the tooltip; « — » for a component no scan covered. */
    @Test
    void detectedIsEveryFinding() {
        SecurityPanel panel = panel(ready());
        panel.toggle(Profile.WEB);
        @SuppressWarnings("unchecked")
        Grid<SecurityModel.Row> summary = (Grid<SecurityModel.Row>) grids(panel).getFirst();
        SecurityModel.Row foy = row(rows(summary), "foy");
        Counts counts = foy.counts();

        Component detected = TestUi.get(Locale.FRENCH, () -> panel.detected(foy));
        assertEquals(List.of(Integer.toString(counts.findings())), texts(detected));
        assertEquals(counts.findings(), counts.open() + counts.fixed() + counts.noIssue() + counts.dismissed());
        assertEquals(counts.findings() + " findings : " + counts.open() + " ouverts, " + counts.fixed()
                + " corrigés, " + counts.noIssue() + " sans issue, " + counts.dismissed() + " écartés",
                detected.getElement().getAttribute("title"));
        assertEquals(List.of("—"), texts(TestUi.get(Locale.FRENCH,
                () -> panel.detected(row(rows(summary), "peano")))), "never scanned");
    }

    /**
     * Open and fixed: one number per severity, critical to low, the zero as « — »; each number in the tint of its
     * severity, the open ones bold.
     */
    @Test
    @SuppressWarnings("unchecked")
    void figuresGiveOneNumberPerSeverity() {
        SecurityPanel panel = panel(ready());
        SecurityModel.Row total = rows((Grid<SecurityModel.Row>) grids(panel).getFirst()).getLast();
        List<String> severities = List.of("CRITICAL", "HIGH", "MEDIUM", "LOW");
        List<String> tints = List.of(Theme.FIGURE_CRITICAL, Theme.FIGURE_HIGH, Theme.FIGURE_MEDIUM,
                Theme.FIGURE_LOW);

        List<Component> openCells = TestUi.get(Locale.FRENCH, () -> panel.figures(total, Tally::open, true))
                .getChildren().toList();
        List<Component> fixedCells = TestUi.get(Locale.FRENCH, () -> panel.figures(total, Tally::fixed, false))
                .getChildren().toList();
        assertEquals(4, openCells.size());
        for (int i = 0; i < 4; i++) {
            Tally tally = total.counts().severity(severities.get(i));
            assertEquals(tally.open() == 0 ? "—" : Integer.toString(tally.open()), ((Span) openCells.get(i)).getText());
            assertEquals(tally.fixed() == 0 ? "—" : Integer.toString(tally.fixed()),
                    ((Span) fixedCells.get(i)).getText());
            assertEquals(tally.open() > 0, openCells.get(i).getElement().getClassList().contains(tints.get(i)),
                    severities.get(i));
            assertEquals(tally.fixed() > 0, fixedCells.get(i).getElement().getClassList().contains(tints.get(i)),
                    severities.get(i));
            assertTrue(openCells.get(i).getElement().getClassList().contains(Theme.FIGURE), "one box per severity");
        }
        assertTrue(total.counts().severity("MEDIUM").open() > 0 && total.counts().severity("LOW").open() > 0,
                "the fixture has open mediums and lows");
        assertEquals("Moyennes : " + total.counts().severity("MEDIUM").open(),
                openCells.get(2).getElement().getAttribute("title"));
    }

    /** Without an issue: a number to act on, in the colour of the worst of them; « — » for none. */
    @Test
    void withoutAnIssueTakesTheColourOfTheWorst() {
        SecurityPanel panel = panel(ready());
        panel.toggle(Profile.WEB);
        @SuppressWarnings("unchecked")
        Grid<SecurityModel.Row> summary = (Grid<SecurityModel.Row>) grids(panel).getFirst();
        SecurityModel.Row foy = row(rows(summary), "foy");

        Component none = TestUi.get(Locale.FRENCH, () -> panel.noIssue(foy));
        assertEquals(List.of("13"), texts(none));
        assertTrue(none.getElement().getClassList().contains(Theme.FIGURE_LOW), "only lows: grey");
        assertEquals(List.of("—"), texts(TestUi.get(Locale.FRENCH, () -> panel.noIssue(row(rows(summary), "peano")))));
    }

    /** The day opens the report of the latest scan, the sha the folder as it was scanned. */
    @Test
    void theLastScanLinksTheReportAndTheCode() {
        SecurityPanel panel = panel(ready());
        panel.toggle(Profile.WEB);
        @SuppressWarnings("unchecked")
        Grid<SecurityModel.Row> summary = (Grid<SecurityModel.Row>) grids(panel).getFirst();
        SecurityModel.Row foy = row(rows(summary), "foy");

        List<String> hrefs = descendants(TestUi.get(Locale.FRENCH, () -> panel.lastScan(foy)))
                .filter(Anchor.class::isInstance).map(a -> ((Anchor) a).getHref()).toList();
        assertEquals(2, hrefs.size(), hrefs.toString());
        assertTrue(hrefs.getFirst().startsWith("https://codefloe.com/" + SecurityFixtures.SCANS
                + "/src/branch/main/CLAUDE-SECURITY-"), hrefs.getFirst());
        assertTrue(hrefs.get(1).startsWith("https://codefloe.com/" + SecurityFixtures.MONOREPO + "/src/commit/"),
                hrefs.get(1));
        assertTrue(hrefs.get(1).endsWith("/foy"), hrefs.get(1));
    }

    /** A component scanned without a finding says so under its share. */
    @Test
    void aScanWithoutAFindingSaysSo() {
        SecurityPanel panel = panel(ready());
        SecurityModel.Row clean = new SecurityModel.Row(SecurityModel.Kind.UNIT, Profile.MICRO, "knock", false, false,
                true, "2026-12-13", null, null, null, "", 100, Counts.NONE, Remaining.CLEAN, null);
        assertEquals(List.of("100 %", "aucune faille"),
                texts(TestUi.get(Locale.FRENCH, () -> panel.fixedShare(clean))));
    }

    /** The box counts the issues found outside the scans in the rows; unticked, they are only listed. */
    @Test
    void theOutsideIssuesCanBeCounted() {
        SecurityPanel panel = panel(ready());
        @SuppressWarnings("unchecked")
        Grid<SecurityModel.Row> summary = (Grid<SecurityModel.Row>) grids(panel).getFirst();
        int before = rows(summary).getLast().counts().findings();
        Checkbox box = descendants(panel).filter(Checkbox.class::isInstance).map(c -> (Checkbox) c).findFirst()
                .orElseThrow();
        assertFalse(box.getValue());
        assertTrue(box.getLabel().contains("101"), box.getLabel());

        box.setValue(true);
        assertEquals(before + 101, rows(summary).getLast().counts().findings());
        box.setValue(false);
        assertEquals(before, rows(summary).getLast().counts().findings());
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
        long outsideOpen = ready().report().outside().stream().filter(o -> o.state() == IssueState.OPEN).count();
        assertEquals(20 + outsideOpen, shown.size(), "20 from the scans, the others found outside them");
        assertTrue(shown.stream().allMatch(i -> i.state() == IssueState.OPEN));
        assertEquals(20, shown.stream().filter(i -> !i.outside()).count());
    }

    private static List<Grid<?>> grids(Component root) {
        return descendants(root).filter(Grid.class::isInstance).<Grid<?>>map(c -> (Grid<?>) c).toList();
    }

    private static <T> List<T> rows(Grid<T> grid) {
        return grid.getGenericDataView().getItems().toList();
    }

    private static List<String> headers(Grid<?> grid) {
        return grid.getColumns().stream().map(SecurityPanelTest::title).toList();
    }

    private static List<String> visibleHeaders(Grid<?> grid) {
        return grid.getColumns().stream().filter(Grid.Column::isVisible).map(SecurityPanelTest::title).toList();
    }

    /** The title of a column: its text, or the first line of a header made of a name and initials. */
    private static String title(Grid.Column<?> column) {
        return column.getHeaderText() != null ? column.getHeaderText()
                : ((Span) column.getHeaderComponent().getChildren().findFirst().orElseThrow()).getText();
    }

    private static List<String> texts(Component root) {
        return descendants(root).filter(c -> c instanceof Span s && s.isVisible()).map(c -> ((Span) c).getText())
                .toList();
    }

    private static Stream<Component> descendants(Component root) {
        return Stream.concat(Stream.of(root), root.getChildren().flatMap(SecurityPanelTest::descendants));
    }
}
