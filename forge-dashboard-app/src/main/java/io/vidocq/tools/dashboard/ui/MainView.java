package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.UIDetachedException;
import com.vaadin.flow.component.avatar.Avatar;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.contextmenu.SubMenu;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.menubar.MenuBarVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.progressbar.ProgressBar;
import com.vaadin.flow.component.page.ExtendedClientDetails;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.shared.Registration;
import io.vidocq.tools.dashboard.auth.DashboardUser;
import io.vidocq.tools.dashboard.collect.CollectorScheduler;
import io.vidocq.tools.dashboard.collect.OrgAdmin;
import io.vidocq.tools.dashboard.collect.OrgRegistry;
import io.vidocq.tools.dashboard.collect.Rescan;
import io.vidocq.tools.dashboard.auth.LoginAddresses;
import io.vidocq.tools.dashboard.domain.BuildInfo;
import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.live.ChangeBus;
import io.vidocq.tools.dashboard.live.ChangeEvent;
import io.vidocq.tools.dashboard.ui.model.Screen;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The dashboard: one tab per tracked org, the toggle {@code Projects | PR | CI | Committers | Stats | Roadmap | Security | Tests} in the middle of the header,
 * the freshness badge and the user menu on the right, and the panel of the current view for the current org below.
 * The view, the period, the org tab and the language come back from the user's preferences; each change is saved. The
 * language is the browser's (Vaadin picks it among the dashboard's) unless the user chose one in the avatar menu. On a
 * phone ({@link Screen#narrow}) the toggle takes its own row and the tables keep their essential columns. For the
 * projects and PR views, a « Rescan » button by the freshness badge reads the org's PRs and main branches at once; for
 * the security view, the security scans and their issues.
 */
@Route("")
@PageTitle("forge-dashboard")
@Dependent
public class MainView extends VerticalLayout {

    /** How long the « Rescan » button stays disabled after a click. */
    static final Duration RESCAN_PAUSE = Duration.ofSeconds(30);
    /** The bar goes away after that long even if the loop never answers (an error leaves no result). */
    static final Duration RESCAN_PROGRESS_MAX = Duration.ofSeconds(120);

    private final UserPrefs prefs;
    private final OrgRegistry orgs;
    private final OrgAdmin admin;
    private final LoginAddresses addresses;
    private final Instance<ProjectsPanel> projects;
    private final Instance<PullsPanel> pulls;
    private final Instance<CiPanel> ci;
    private final Instance<CommittersPanel> committers;
    private final Instance<StatsPanel> statistics;
    private final Instance<SecurityPanel> security;
    private final Instance<LongTestsPanel> longTests;
    private final Instance<RoadmapPanel> roadmap;
    private final Optional<DashboardUser> user;
    private final Messages messages;
    private final Tabs orgTabs = new Tabs();
    private final Map<Tab, String> tabOrgs = new LinkedHashMap<>();
    private final Tab addOrg = new Tab("+");
    private final Map<ViewMode, Button> toggle = new EnumMap<>(ViewMode.class);
    private final Div content = new Div();
    private final HorizontalLayout header;
    private final HorizontalLayout toggleRow;
    private final HorizontalLayout right;
    private final CollectorScheduler collector;
    private final Button rescan = new Button();
    private final Span rescanNote = Parts.muted("");
    /** A thin bar under the header while a rescan runs: the loops take tens of seconds, and nothing else moves. */
    private final ProgressBar rescanProgress = new ProgressBar();
    /** The change that ends the rescan under way: the view that asked reads its loop's next result. */
    private Class<? extends ChangeEvent> rescanAwaits;
    private UserPreferences current;
    private String org;
    private Component shown;
    private boolean narrow;
    private Registration resize;

    @Inject
    public MainView(ChangeBus bus, UserPrefs prefs, OrgRegistry orgs, CollectorScheduler collector, Clock clock,
            Instance<ProjectsPanel> projects, Instance<PullsPanel> pulls, Instance<CiPanel> ci,
            Instance<CommittersPanel> committers, Instance<StatsPanel> statistics, Instance<SecurityPanel> security,
            Instance<RoadmapPanel> roadmap, Instance<LongTestsPanel> longTests,
            OrgAdmin admin, LoginAddresses addresses) {
        this.prefs = prefs;
        this.addresses = addresses;
        this.orgs = orgs;
        this.admin = admin;
        this.projects = projects;
        this.pulls = pulls;
        this.ci = ci;
        this.committers = committers;
        this.statistics = statistics;
        this.security = security;
        this.longTests = longTests;
        this.roadmap = roadmap;
        this.collector = collector;
        this.user = CurrentUser.get();
        this.current = user.map(u -> prefs.load(u.login())).orElseGet(() -> UserPreferences.defaults("?"));
        UI ui = UI.getCurrent();
        // before any text: the panels take the language of the UI when they are built
        if (ui != null && current.language() != null) {
            ui.setLocale(Locale.forLanguageTag(current.language()));
        } else if (ui != null && VaadinRequest.getCurrent() != null) {
            // Vaadin prefers an exact match anywhere in the browser's list (fr-CA, en-US, en → en); the dashboard
            // takes the first language it has, by weight, as the sign-in pages do
            ui.setLocale(Messages.forAcceptLanguage(VaadinRequest.getCurrent().getHeader("Accept-Language")).locale());
        }
        this.messages = Texts.current();

        setSizeFull();
        setPadding(false);
        setSpacing(false);

        addOrg.getElement().setAttribute("title", messages.text("header.followOrg"));
        orgTabs.addSelectedChangeListener(e -> {
            if (!e.isFromClient()) {
                return;
            }
            if (e.getSelectedTab() == addOrg) {
                orgTabs.setSelectedTab(e.getPreviousTab());
                user.ifPresent(u -> new OrgAdminDialog(admin, u, this::orgAdded).open());
            } else if (tabOrgs.containsKey(e.getSelectedTab())) {
                org = tabOrgs.get(e.getSelectedTab());
                save(current.withLastOrg(org));
                showContent();
            }
        });
        // shrink to the left section and scroll, rather than slide under the badge (a flex item keeps its content
        // width by default)
        orgTabs.getStyle().set("min-width", "0");
        HorizontalLayout left = section(orgTabs);
        right = section(rescanButton(), rescanNote, new FreshnessBadge(collector::health, clock, bus), userMenu());
        right.setJustifyContentMode(FlexComponent.JustifyContentMode.END);
        toggleRow = viewToggle();
        header = new HorizontalLayout(left, toggleRow, right);
        header.setWidthFull();
        header.setAlignItems(FlexComponent.Alignment.CENTER);
        header.addClassName(Theme.HEADER);

        content.setSizeFull();
        content.getStyle().set("box-sizing", "border-box");
        rescanProgress.setIndeterminate(true);
        rescanProgress.setVisible(false);
        rescanProgress.setHeight("3px");
        rescanProgress.getStyle().set("margin", "0");
        rescanProgress.getElement().setAttribute("aria-label", messages.text("header.rescan.progress"));
        add(header, rescanProgress, content, buildFooter(), addressNotice());
        setFlexGrow(1, content);

        narrow = ui != null && Screen.narrow(windowWidth(ui));
        layout();
        refreshTabs();
        LiveBinding.bind(this, bus, e -> e instanceof ChangeEvent.OrgsChanged, this::refreshTabs);
        for (Class<? extends ChangeEvent> done : List.of(ChangeEvent.SecurityChanged.class,
                ChangeEvent.RoadmapChanged.class, ChangeEvent.LongTestsChanged.class,
                ChangeEvent.PullsChanged.class)) {
            LiveBinding.bind(this, bus, done::isInstance, () -> rescanDone(done));
        }
        addAttachListener(e -> {
            // the page came with the browser's language (DashboardI18NProvider); the user's choice may differ
            e.getUI().getPage().executeJs("document.documentElement.lang = $0", messages.locale().toLanguageTag());
            narrow(Screen.narrow(windowWidth(e.getUI())));
            resize = e.getUI().getPage().addBrowserWindowResizeListener(r -> narrow(Screen.narrow(r.getWidth())));
        });
        addDetachListener(e -> {
            if (resize != null) {
                resize.remove();
                resize = null;
            }
        });
    }

    /** The build the site runs, small at the foot of the page; the whole commit in the tooltip. */
    private static Span buildFooter() {
        BuildInfo build = BuildInfo.current();
        Span footer = Parts.muted(build.label());
        footer.getElement().setAttribute("title", build.revision());
        footer.getStyle().set("font-size", "var(--lumo-font-size-xs)").set("padding", "0 var(--lumo-space-m)")
                .set("align-self", "flex-end");
        return footer;
    }

    /** Said to everybody: the address is kept, for how long, and who reads it. */
    private Span addressNotice() {
        Span notice = Parts.muted(messages.text("footer.addressNotice"));
        notice.getStyle().set("font-size", "var(--lumo-font-size-xs)").set("padding", "0 var(--lumo-space-m)")
                .set("align-self", "flex-end");
        return notice;
    }

    /** The browser's {@code window.innerWidth}, sent when the page starts; -1 if unknown. */
    private static int windowWidth(UI ui) {
        ExtendedClientDetails details = ui.getPage().getExtendedClientDetails();
        return details == null ? -1 : details.getWindowInnerWidth();
    }

    /**
     * The layout for a phone ({@code true}: the view toggle on its own row under the org tabs, the columns that
     * matter at a glance) or a wider screen; the panel shown is kept, with what the user unfolded in it.
     */
    void narrow(boolean narrow) {
        if (narrow == this.narrow) {
            return;
        }
        this.narrow = narrow;
        layout();
        if (shown instanceof ProjectsPanel panel) {
            panel.narrow(narrow);
        } else if (shown instanceof PullsPanel panel) {
            panel.narrow(narrow);
        } else if (shown instanceof CommittersPanel panel) {
            panel.narrow(narrow);
        } else if (shown instanceof SecurityPanel panel) {
            panel.narrow(narrow);
        } else if (shown instanceof RoadmapPanel panel) {
            panel.narrow(narrow);
        } else if (shown instanceof LongTestsPanel panel) {
            panel.narrow(narrow);
        }
    }

    private void layout() {
        String gutter = narrow ? "var(--lumo-space-s)" : "var(--lumo-space-m)";
        header.getStyle().set("padding", "0 " + gutter);
        content.getStyle().set("padding", gutter);
        onNarrow(header, "flex-wrap", "wrap");
        // order 1: after the org tabs and the user menu, which share the first row
        onNarrow(toggleRow, "order", "1");
        onNarrow(toggleRow, "flex-basis", "100%");
        onNarrow(toggleRow, "justify-content", "center");
        // a margin: a padding would sit inside the toggle's frame
        onNarrow(toggleRow, "margin-bottom", "var(--lumo-space-s)");
        right.getStyle().set("flex", narrow ? "0 0 auto" : "1 1 0");
        // on a phone the header is short of room: the symbol alone, the name for a screen reader and the tooltip
        rescan.setText(narrow ? "⟳" : messages.text("header.rescan"));
        onNarrow(rescanNote, "display", "none");
    }

    /**
     * The « Rescan » button: any signed-in user may ask for a pass of the PR loop for the current org now, or of the
     * security loop on the security view.
     */
    private Button rescanButton() {
        rescan.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        rescan.getElement().setAttribute("title", rescanHint())
                .setAttribute("aria-label", messages.text("header.rescan"));
        rescan.addClickListener(e -> rescan());
        rescanNote.setVisible(false);
        rescanNote.getStyle().set("white-space", "nowrap");
        return rescan;
    }

    /**
     * Asks the collector for a pass for the org shown, and says what became of it; the button stays disabled for
     * {@link #RESCAN_PAUSE}, whatever the answer. The collector guards too: one pass at a time, one per 30 s.
     */
    private void rescan() {
        if (org == null) {
            return;
        }
        rescan.setEnabled(false);
        Rescan outcome = switch (current.view()) {
            case SECURITY -> collector.rescanSecurity();
            case ROADMAP -> collector.rescanRoadmap();
            case TESTS -> collector.rescanLongTests();
            default -> collector.rescanPulls(org);
        };
        startProgress(outcome);
        String said = messages.text("header.rescan." + outcome.name());
        rescanNote.setText(said);
        rescanNote.setVisible(true);
        rescan.getElement().setAttribute("title", said);
        UI ui = UI.getCurrent();
        if (ui == null) {
            return;
        }
        Thread.ofVirtual().name("rescan-pause").start(() -> {
            try {
                Thread.sleep(RESCAN_PAUSE);
                ui.access(() -> {
                    rescan.setEnabled(true);
                    rescanNote.setVisible(false);
                    rescan.getElement().setAttribute("title", rescanHint());
                });
                Thread.sleep(RESCAN_PROGRESS_MAX.minus(RESCAN_PAUSE));
                ui.access(() -> rescanDone(null));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (UIDetachedException closed) {
                // the page is gone: nothing to enable
            }
        });
    }

    /**
     * Shows the bar when a pass is on its way or already running (the result is still to come); not when the request
     * was refused (too soon, collection off): nothing will change.
     */
    void startProgress(Rescan outcome) {
        if (outcome != Rescan.STARTED && outcome != Rescan.RUNNING) {
            return;
        }
        rescanAwaits = switch (current.view()) {
            case SECURITY -> ChangeEvent.SecurityChanged.class;
            case ROADMAP -> ChangeEvent.RoadmapChanged.class;
            case TESTS -> ChangeEvent.LongTestsChanged.class;
            default -> ChangeEvent.PullsChanged.class;
        };
        rescanProgress.setVisible(true);
    }

    /** The loop the bar waits for answered ({@code null}: it took too long): the bar goes away. */
    void rescanDone(Class<? extends ChangeEvent> change) {
        if (rescanAwaits != null && (change == null || change == rescanAwaits)) {
            rescanAwaits = null;
            rescanProgress.setVisible(false);
        }
    }

    /** What the « Rescan » button reads for the view shown. */
    private String rescanHint() {
        return messages.text(switch (current.view()) {
            case SECURITY -> "header.rescan.security.hint";
            case ROADMAP -> "header.rescan.roadmap.hint";
            case TESTS -> "header.rescan.tests.hint";
            default -> "header.rescan.hint";
        });
    }

    private void onNarrow(Component component, String property, String value) {
        if (narrow) {
            component.getElement().getStyle().set(property, value);
        } else {
            component.getElement().getStyle().remove(property);
        }
    }

    /** Left and right parts of the header, of equal width so that the toggle stays in the middle. */
    private static HorizontalLayout section(Component... components) {
        HorizontalLayout section = new HorizontalLayout(components);
        section.setAlignItems(FlexComponent.Alignment.CENTER);
        section.getStyle().set("flex", "1 1 0").set("min-width", "0");
        return section;
    }

    private HorizontalLayout viewToggle() {
        HorizontalLayout group = Parts.toggle();
        for (ViewMode mode : ViewMode.values()) {
            Button button = new Button(messages.text(mode.key()), e -> {
                save(current.withView(mode));
                rescanDone(null);
                markToggle();
                showContent();
            });
            toggle.put(mode, button);
            group.add(button);
        }
        markToggle();
        return group;
    }

    private void markToggle() {
        toggle.forEach((mode, button) -> {
            button.removeThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_CONTRAST);
            button.addThemeVariants(mode == current.view() ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_CONTRAST);
        });
    }

    private Component userMenu() {
        MenuBar menu = new MenuBar();
        menu.addThemeVariants(MenuBarVariant.LUMO_TERTIARY_INLINE);
        Avatar avatar = new Avatar(user.map(DashboardUser::name).orElse("?"));
        user.map(DashboardUser::pictureUrl).ifPresent(avatar::setImage);
        avatar.getElement().setAttribute("title", user.map(DashboardUser::login).orElse(""));
        SubMenu items = menu.addItem(avatar).getSubMenu();
        SubMenu languages = items.addItem(messages.text("header.language")).getSubMenu();
        languageItem(languages, messages.text("header.language.browser"), null);
        Messages.LANGUAGES.forEach(l -> languageItem(languages, l.name(), l.tag()));
        if (user.filter(DashboardUser::admin).isPresent()) {
            items.addItem(messages.text("header.addresses"),
                    e -> new AddressesDialog(addresses.list(user.orElse(null))).open());
        }
        items.addItem(messages.text("header.signOut"), e -> UI.getCurrent().getPage().setLocation("/oauth2/logout"));
        return menu;
    }

    /** A language of the menu, checked when it is the user's choice ({@code null}: the browser's); reloads in it. */
    private void languageItem(SubMenu languages, String text, String tag) {
        MenuItem item = languages.addItem(text, e -> {
            save(current.withLanguage(tag));
            UI.getCurrent().getPage().reload();
        });
        item.setCheckable(true);
        item.setChecked(Objects.equals(tag, current.language()));
    }

    /** The org tabs from the registry; the selected org stays when it is still tracked, else the saved one or the first. */
    private void refreshTabs() {
        List<String> active = orgs.activeOrgs();
        String wanted = org != null ? org : current.lastOrg();
        String selected = active.contains(wanted) ? wanted : active.isEmpty() ? null : active.getFirst();
        orgTabs.removeAll();
        tabOrgs.clear();
        boolean isAdmin = user.map(DashboardUser::admin).orElse(false);
        for (String name : active) {
            Tab tab = new Tab(name);
            tabOrgs.put(tab, name);
            orgTabs.add(tab);
            if (name.equals(selected)) {
                orgTabs.setSelectedTab(tab);
            }
            if (isAdmin) {
                tab.getElement().setAttribute("title", messages.text("header.unfollowHint", name));
                new ContextMenu(tab).addItem(messages.text("header.unfollow", name), e -> orgRemoved(name));
            }
        }
        if (isAdmin) {
            orgTabs.add(addOrg);
        }
        org = selected;
        showContent();
    }

    /** A new panel of the current view for the current org; the one replaced is detached, so unsubscribed. */
    private void showContent() {
        content.removeAll();
        shown = null;
        // the roadmap, the security scans and the long tests are the same for every org: nothing to choose there
        orgTabs.setVisible(current.view() != ViewMode.SECURITY && current.view() != ViewMode.ROADMAP
                && current.view() != ViewMode.TESTS);
        rescan.setVisible(org != null && (current.view() == ViewMode.PROJECTS || current.view() == ViewMode.PULLS
                || current.view() == ViewMode.ROADMAP || current.view() == ViewMode.SECURITY
                || current.view() == ViewMode.TESTS));
        if (rescan.isEnabled()) {
            rescan.getElement().setAttribute("title", rescanHint());
        }
        if (!rescan.isVisible()) {
            rescanNote.setVisible(false);
        }
        if (org == null) {
            content.add(new Span(messages.text("header.noOrg")));
            return;
        }
        shown = switch (current.view()) {
            case PROJECTS -> projects.get().narrow(narrow).forOrg(org);
            case PULLS -> pulls.get().narrow(narrow).forOrg(org);
            case CI -> ci.get().forOrg(org);
            case COMMITTERS -> committers.get().narrow(narrow).forOrg(org, current.periodDays(),
                    days -> save(current.withPeriodDays(days)));
            case STATS -> statistics.get().forOrg(org, current.periodDays(), days -> save(current.withPeriodDays(days)));
            case ROADMAP -> roadmap.get().narrow(narrow).forView();
            case SECURITY -> security.get().narrow(narrow).forView();
            case TESTS -> longTests.get().narrow(narrow).forView();
        };
        content.add(shown);
    }

    /** Shows the org just added; the other UIs get it through {@code OrgsChanged}. */
    private void orgAdded(String name) {
        org = name;
        save(current.withLastOrg(name));
        refreshTabs();
    }

    /** Off the tabs (its data is kept); the first org is shown if it was the current one. */
    private void orgRemoved(String name) {
        user.ifPresent(u -> admin.deactivate(name, u));
        if (name.equals(org)) {
            org = null;
            save(current.withLastOrg(null));
        }
        refreshTabs();
    }

    private void save(UserPreferences next) {
        current = next;
        user.ifPresent(u -> prefs.save(next));
    }
}
