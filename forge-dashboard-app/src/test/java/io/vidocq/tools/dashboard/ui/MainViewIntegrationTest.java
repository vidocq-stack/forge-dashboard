package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import io.vidocq.tools.dashboard.live.ChangeEvent;
import io.vidocq.tools.dashboard.collect.Rescan;
import com.vaadin.flow.component.progressbar.ProgressBar;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import io.vidocq.tools.dashboard.auth.DashboardUser;
import io.vidocq.tools.dashboard.collect.OrgRegistry;
import io.vidocq.tools.dashboard.testing.DashboardTest;
import io.vidocq.tools.dashboard.testing.InProcessApp;
import io.vidocq.tools.dashboard.ui.cdi.VaubanInstantiator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

import static io.vidocq.tools.dashboard.ui.ProjectsPanelIntegrationTest.visibleHeaders;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The main view as Vaadin gets it, from Vauban through the instantiator, in a UI of a given language. */
@DashboardTest
class MainViewIntegrationTest {

    private static final List<String> NARROW = List.of("Repo", "main", "Gate", "PR");
    private static final List<String> WIDE = List.of("Repo", "main", "Build", "LOC", "Tests", "Couv.", "Gate", "PR",
            "Dernier commit");
    private static final DashboardUser ALICE = new DashboardUser("alice", "Alice", null, Set.of(), false);

    @BeforeEach
    void reset() {
        InProcessApp.truncate("user_pref");
    }

    @Test
    void mainViewIsABeanWithOneTabPerTrackedOrg() {
        MainView view = mainView();

        Tabs tabs = descendants(view).filter(Tabs.class::isInstance).map(Tabs.class::cast).findFirst().orElseThrow();
        assertEquals(List.of("Vidocq", "VidocqTools"),
                tabs.getChildren().map(tab -> ((Tab) tab).getLabel()).toList());
        assertTrue(descendants(view).anyMatch(ProjectsPanel.class::isInstance),
                "the projects view of the first org is shown");
    }

    /** On a phone the view toggle takes its own row under the org tabs, and each panel shown is the narrow one. */
    @Test
    void narrowScreenPutsTheToggleOnItsOwnRowAndNarrowsEachPanel() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();
            // Not CI: OccupancyService caches the occupancy of Vidocq, which OccupancyServiceIntegrationTest reads
            Button committers = button(view, "Commiters");
            Button projects = button(view, "Projets");

            view.narrow(true);
            assertEquals("100%", toggleRow(projects).getElement().getStyle().get("flex-basis"));
            assertEquals(NARROW, visibleHeaders(view));

            committers.click();
            projects.click();
            assertEquals(NARROW, visibleHeaders(view), "a panel created on a phone is narrow too");

            view.narrow(false);
            assertNull(toggleRow(projects).getElement().getStyle().get("flex-basis"));
            assertEquals(WIDE, visibleHeaders(view));
        });
    }

    /**
     * The org tabs shrink to their share of the header and scroll, rather than slide under the freshness badge: on a
     * phone, "aktualisiert vor 4 s" left them less room than "frais il y a 4 s".
     */
    @Test
    void orgTabsShrinkInsteadOfOverflowingTheBadge() {
        Tabs tabs = descendants(mainView()).filter(Tabs.class::isInstance).map(Tabs.class::cast).findFirst()
                .orElseThrow();
        assertEquals("0", tabs.getStyle().get("min-width"));
    }

    /** The PR tab comes right after the projects, and shows the PRs of the org. */
    @Test
    void thePullsTabFollowsTheProjects() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();
            Component toggle = toggleRow(button(view, "Projets"));
            assertEquals(List.of("Projets", "PR", "CI", "Commiters", "Stats", "Roadmap", "Sécurité", "Tests"),
                    toggle.getChildren().map(b -> ((Button) b).getText()).toList());

            button(view, "PR").click();

            assertTrue(descendants(view).anyMatch(PullsPanel.class::isInstance), "the PR tab is shown");
        });
    }

    /** The tests tab shows the long tests, the same for every org: no org tabs. */
    @Test
    void theTestsTabShowsTheLongTests() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();

            button(view, "Tests").click();

            assertTrue(descendants(view).anyMatch(LongTestsPanel.class::isInstance), "the tests tab is shown");
        });
    }

    /** The build the site runs, at the foot of every view. */
    @Test
    void theFooterShowsTheBuild() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();
            String label = io.vidocq.tools.dashboard.domain.BuildInfo.current().label();
            assertTrue(descendants(view).anyMatch(c -> c instanceof Span s && s.getText().equals(label)), label);
        });
    }

    /** The stats tab comes last, and shows the stats of the org. */
    @Test
    void theStatsTabComesLast() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();

            button(view, "Stats").click();

            assertTrue(descendants(view).anyMatch(StatsPanel.class::isInstance), "the stats tab is shown");
        });
    }

    /** The roadmap tab comes before the security tab, the same for every org: the org tabs are hidden there. */
    @Test
    void theRoadmapTabHidesTheOrgTabs() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();
            Tabs tabs = descendants(view).filter(Tabs.class::isInstance).map(Tabs.class::cast).findFirst()
                    .orElseThrow();

            button(view, "Roadmap").click();

            assertTrue(descendants(view).anyMatch(RoadmapPanel.class::isInstance), "the roadmap tab is shown");
            assertFalse(tabs.isVisible(), "no org to choose on the roadmap tab");
            assertTrue(button(view, "Rescanner").isVisible(), "the rescan button serves it");

            button(view, "Stats").click();
            assertTrue(tabs.isVisible(), "back with the other views");
        });
    }

    /** The security tab comes after the stats, and shows the security scans, the same for every org. */
    @Test
    void theSecurityTabComesAfterTheStats() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();

            button(view, "Sécurité").click();

            assertTrue(descendants(view).anyMatch(SecurityPanel.class::isInstance), "the security tab is shown");
        });
    }

    /** The security scans are the same for every org: the org tabs are hidden there, and only there. */
    @Test
    void theOrgTabsAreHiddenOnSecurity() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();
            Tabs tabs = descendants(view).filter(Tabs.class::isInstance).map(Tabs.class::cast).findFirst()
                    .orElseThrow();

            button(view, "Sécurité").click();
            assertFalse(tabs.isVisible(), "no org to choose on the security tab");

            button(view, "Stats").click();
            assertTrue(tabs.isVisible(), "back with the other views");
        });
    }

    /** The PR tab, shown, follows the screen: the essentials on a phone, every column wider. */
    @Test
    void thePullsTabFollowsTheScreenWidth() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();
            button(view, "PR").click();

            view.narrow(true);
            assertEquals(List.of("CI", "Repo", "PR"), visibleHeaders(view));

            view.narrow(false);
            assertEquals(List.of("CI", "Repo", "PR", "Auteur", "Gate", "Mise à jour", "Build", "Merge"),
                    visibleHeaders(view));
        });
    }

    /**
     * The « Rescan » button sits in the header for the projects, PR and security tabs, and only there; a click holds
     * it for 30 s and says what became of it (here the collection is off, as in every test).
     */
    @Test
    void theRescanButtonServesTheProjectsAndPullsTabs() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();
            Button rescan = button(view, "Rescanner");
            assertTrue(rescan.isVisible(), "projects");

            button(view, "PR").click();
            assertTrue(rescan.isVisible(), "PR");
            button(view, "Commiters").click();
            assertFalse(rescan.isVisible(), "not for the committers");
            button(view, "Sécurité").click();
            assertTrue(rescan.isVisible(), "security");
            assertEquals("Relire tout de suite les scans de sécurité et leurs issues, sans attendre le prochain passage "
                    + "(toutes les 10 min)", rescan.getElement().getAttribute("title"));
            button(view, "Projets").click();

            rescan.click();

            assertFalse(rescan.isEnabled(), "held after a click");
            assertTrue(descendants(view).anyMatch(c -> c instanceof Span s && s.isVisible()
                    && s.getText().equals("Collecte désactivée : rien à rescanner.")), "what became of it");
            // a second rescan comes back after 30 s
            assertEquals(Duration.ofSeconds(30), MainView.RESCAN_PAUSE);
        });
    }

    /**
     * A thin bar shows while a rescan runs, until the loop of the view that asked answers; a refused request, or
     * another view's answer, does not change it, and neither does leaving for another view keep it.
     */
    @Test
    void aProgressBarShowsWhileARescanRuns() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();
            ProgressBar bar = descendants(view).filter(ProgressBar.class::isInstance).map(ProgressBar.class::cast)
                    .findFirst().orElseThrow();
            assertFalse(bar.isVisible(), "nothing to wait for");
            button(view, "Sécurité").click();

            view.startProgress(Rescan.TOO_SOON);
            assertFalse(bar.isVisible(), "refused: nothing will change");
            view.startProgress(Rescan.STARTED);
            assertTrue(bar.isVisible());
            assertTrue(bar.isIndeterminate());
            assertEquals("Rescan en cours", bar.getElement().getAttribute("aria-label"));

            view.rescanDone(ChangeEvent.RoadmapChanged.class);
            assertTrue(bar.isVisible(), "the roadmap's answer is not the security's");
            view.rescanDone(ChangeEvent.SecurityChanged.class);
            assertFalse(bar.isVisible(), "the security loop answered");

            view.startProgress(Rescan.RUNNING);
            assertTrue(bar.isVisible(), "a pass already running will bring the news too");
            button(view, "Projets").click();
            assertFalse(bar.isVisible(), "another view: not waiting any more");
            assertEquals(Duration.ofSeconds(120), MainView.RESCAN_PROGRESS_MAX);
        });
    }

    /** On a phone the space under the views' toggle stays outside its frame: a margin, not a padding. */
    @Test
    void narrowToggleKeepsItsSpaceOutsideItsFrame() {
        TestUi.run(Locale.FRENCH, () -> {
            MainView view = mainView();
            Component toggle = toggleRow(button(view, "Projets"));

            view.narrow(true);
            assertEquals("var(--lumo-space-s)", toggle.getElement().getStyle().get("margin-bottom"));
            assertNull(toggle.getElement().getStyle().get("padding-bottom"), "a padding would sit inside the frame");

            view.narrow(false);
            assertNull(toggle.getElement().getStyle().get("margin-bottom"));
        });
    }

    /** The stylesheet rules the header (no inline border any more) and frames the view buttons. */
    @Test
    void headerAndViewToggleCarryTheThemeClasses() {
        TestUi.run(Locale.FRENCH, () -> {
            Component toggle = toggleRow(button(mainView(), "Projets"));
            assertTrue(toggle.getElement().getClassList().contains("dash-toggle"), "the view buttons are a toggle");
            Component header = toggle.getParent().orElseThrow();
            assertTrue(header.getElement().getClassList().contains("dash-header"), "the header is themed");
            assertNull(header.getElement().getStyle().get("border-bottom"), "the stylesheet draws its rule");
        });
    }

    /** Without a choice, the language Vaadin took from the browser; a regional variant gets its language. */
    @Test
    void browserLanguageWithoutAChoice() {
        TestUi.run(Locale.forLanguageTag("nl-BE"), ALICE, () -> {
            MainView view = mainView();
            button(view, "Projecten");
            assertEquals(List.of("Repo", "main", "Build", "LOC", "Tests", "Dekking", "Gate", "PR", "Laatste commit"),
                    visibleHeaders(view));
        });
    }

    /**
     * Vaadin takes an exact match anywhere in the browser's list before a language match: for this Firefox list it
     * would pick English. The dashboard takes the first language it has, by weight, as the sign-in pages do.
     */
    @Test
    void firstBrowserLanguageWinsOverAnExactMatchFurtherDown() {
        TestUi.get(Locale.ENGLISH, ALICE, "fr-CA,en-US;q=0.7,en;q=0.3", () -> {
            MainView view = mainView();
            assertEquals("fr", UI.getCurrent().getLocale().getLanguage());
            return button(view, "Projets");
        });
    }

    @Test
    void savedLanguageWinsOverTheBrowser() {
        InProcessApp.bean(UserPrefs.class).save(UserPreferences.defaults("alice").withLanguage("de"));

        TestUi.run(Locale.FRENCH, ALICE, () -> {
            MainView view = mainView();
            assertEquals("de", UI.getCurrent().getLocale().getLanguage());
            button(view, "Projekte");
            assertEquals(List.of("Repo", "main", "Build", "LOC", "Tests", "Abd.", "Gate", "PR", "Letzter Commit"),
                    visibleHeaders(view));
        });
    }

    @Test
    void languageMenuOffersTheBrowserAndTheSevenLanguages() {
        TestUi.run(Locale.FRENCH, ALICE, () -> {
            List<MenuItem> items = languageItems(mainView());
            assertEquals(List.of("Navigateur", "English", "Deutsch", "Español", "Français", "Italiano", "Nederlands",
                    "Polski"), items.stream().map(MenuItem::getText).toList());
            assertEquals(List.of(true, false, false, false, false, false, false, false),
                    items.stream().map(MenuItem::isChecked).toList(),
                    "no choice yet: the browser's");
        });
    }

    @Test
    void choosingALanguageSavesItAndBrowserClearsIt() {
        TestUi.run(Locale.FRENCH, ALICE, () -> {
            List<MenuItem> items = languageItems(mainView());
            click(items.get(2));
            assertEquals("de", InProcessApp.bean(UserPrefs.class).load("alice").language());

            click(items.getFirst());
            assertNull(InProcessApp.bean(UserPrefs.class).load("alice").language());
        });
    }

    private static final DashboardUser ADMIN = new DashboardUser("yann", "Yann", null, Set.of(), true);

    /** The address log is for the administrators: the entry is in their avatar menu and in nobody else's. */
    @Test
    void onlyAdministratorsHaveTheAddressesEntry() {
        TestUi.run(Locale.FRENCH, ADMIN, () ->
                assertTrue(menuEntries(mainView()).contains("Adresses de connexion"), "an administrator sees it"));
        TestUi.run(Locale.FRENCH, ALICE, () ->
                assertFalse(menuEntries(mainView()).contains("Adresses de connexion"), "alice does not"));
    }

    /** Everybody is told that the address is kept, for how long and who reads it. */
    @Test
    void theFooterTellsThatTheAddressIsKept() {
        for (DashboardUser who : new DashboardUser[]{ALICE, ADMIN}) {
            TestUi.run(Locale.FRENCH, who, () -> assertTrue(descendants(mainView())
                    .anyMatch(c -> c instanceof Span s && s.getText().contains("adresse IP")
                            && s.getText().contains("6 mois")), who.login()));
        }
    }

    private static List<String> menuEntries(MainView view) {
        MenuBar menu = descendants(view).filter(MenuBar.class::isInstance).map(MenuBar.class::cast).findFirst()
                .orElseThrow();
        return menu.getItems().getFirst().getSubMenu().getItems().stream().map(MenuItem::getText).toList();
    }

    private static MainView mainView() {
        InProcessApp.truncate("tracked_org");
        InProcessApp.bean(OrgRegistry.class).seedIfEmpty(List.of("Vidocq", "VidocqTools"));
        return new VaubanInstantiator(null).getOrCreate(MainView.class);
    }

    /** The items of the avatar menu's language submenu, the browser's first. */
    private static List<MenuItem> languageItems(MainView view) {
        MenuBar menu = descendants(view).filter(MenuBar.class::isInstance).map(MenuBar.class::cast).findFirst()
                .orElseThrow();
        MenuItem language = menu.getItems().getFirst().getSubMenu().getItems().stream()
                .filter(i -> "Langue".equals(i.getText())).findFirst().orElseThrow();
        return language.getSubMenu().getItems();
    }

    private static void click(MenuItem item) {
        ComponentUtil.fireEvent(item, new ClickEvent<>(item));
    }

    private static Button button(Component root, String text) {
        return descendants(root).filter(c -> c instanceof Button b && text.equals(b.getText())).map(Button.class::cast)
                .findFirst().orElseThrow(() -> new AssertionError("no button " + text));
    }

    private static Component toggleRow(Button button) {
        return button.getParent().orElseThrow();
    }

    private static Stream<Component> descendants(Component root) {
        return Stream.concat(Stream.of(root), root.getChildren().flatMap(MainViewIntegrationTest::descendants));
    }
}
