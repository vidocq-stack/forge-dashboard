package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.html.Span;
import io.vidocq.tools.dashboard.store.JobExecution;
import io.vidocq.tools.dashboard.store.JobExecutionRepository;
import io.vidocq.tools.dashboard.store.PrStat;
import io.vidocq.tools.dashboard.store.PrStatRepository;
import io.vidocq.tools.dashboard.store.RunnerRow;
import io.vidocq.tools.dashboard.store.RunnerRowRepository;
import io.vidocq.tools.dashboard.testing.DashboardTest;
import io.vidocq.tools.dashboard.testing.InProcessApp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The stats panel as the main view gets it from Vauban. */
@DashboardTest
class StatsPanelIntegrationTest {

    @BeforeEach
    void emptyTables() {
        InProcessApp.truncate("job_execution", "runner", "pr_stat");
    }

    @Test
    void orgWithoutJobsSaysSo() {
        StatsPanel panel = TestUi.get(Locale.FRENCH,
                () -> InProcessApp.bean(StatsPanel.class).forOrg("Nobody", 30, days -> { }));
        assertTrue(descendants(panel).anyMatch(c -> c instanceof Span s
                && s.getText().equals("Aucune PR fermée ni job terminé sur 30 jours dans Nobody.")),
                "the empty state is shown");
    }

    /** The pull requests come first: all the repositories, then each one, opening to merge, CI runs and wait. */
    @Test
    void pullRequestsFirst() {
        Instant now = InProcessApp.bean(Clock.class).instant();
        PrStat pull = new PrStat();
        pull.setId("PullsOrg/vauban#1");
        pull.setOrg("PullsOrg");
        pull.setRepo("vauban");
        pull.setNumber(1);
        pull.setAuthorLogin("yblazart");
        pull.setCreatedAt(now.minus(Duration.ofHours(30)));
        pull.setMergedAt(now.minus(Duration.ofHours(1)));
        pull.setClosedAt(pull.getMergedAt());
        InProcessApp.bean(PrStatRepository.class).save(pull);

        StatsPanel panel = TestUi.get(Locale.FRENCH,
                () -> InProcessApp.bean(StatsPanel.class).forOrg("PullsOrg", 7, days -> { }));

        assertEquals(List.of("Pull requests"), descendants(panel).filter(H4.class::isInstance)
                .map(c -> ((H4) c).getText()).toList());
        Grid<?> grid = descendants(panel).filter(Grid.class::isInstance).<Grid<?>>map(c -> (Grid<?>) c)
                .findFirst().orElseThrow();
        assertEquals(List.of("Repo", "Mergées", "Abandonnées", "Min", "Médiane", "Moyenne", "P90", "Max", "Runs CI",
                "Attente après CI"), headers(grid));
    }

    /** A grid per runner, then one per job and runner, each with the spread of the durations. */
    @Test
    void runnersThenJobs() {
        Instant stopped = InProcessApp.bean(Clock.class).instant().minus(Duration.ofHours(1));
        RunnerRow runner = new RunnerRow();
        runner.setId(7L);
        runner.setOrg("StatsOrg");
        runner.setUuid("stats-7");
        runner.setName("Montreuil01");
        runner.setLastStatus("idle");
        InProcessApp.bean(RunnerRowRepository.class).save(runner);
        JobExecution job = new JobExecution();
        job.setTaskId(9_001L);
        job.setJobId(9_002L);
        job.setRunId(9_003L);
        job.setOrg("StatsOrg");
        job.setRepo("vauban");
        job.setRunnerId(7L);
        job.setJobName("build");
        job.setStatus("success");
        job.setStartedAt(stopped.minus(Duration.ofSeconds(185)));
        job.setStoppedAt(stopped);
        InProcessApp.bean(JobExecutionRepository.class).save(job);

        StatsPanel panel = TestUi.get(Locale.FRENCH,
                () -> InProcessApp.bean(StatsPanel.class).forOrg("StatsOrg", 7, days -> { }));

        assertEquals(List.of("Runners", "Jobs"), descendants(panel).filter(H4.class::isInstance)
                .map(c -> ((H4) c).getText()).toList());
        List<Grid<?>> grids = descendants(panel).filter(Grid.class::isInstance).<Grid<?>>map(c -> (Grid<?>) c).toList();
        assertEquals(List.of("Runner", "Jobs", "Échecs", "Annulés", "Min", "Médiane", "Moyenne", "P90", "Max"),
                headers(grids.get(0)));
        assertEquals(List.of("Job", "Runner", "Jobs", "Échecs", "Annulés", "Min", "Médiane", "Moyenne", "P90", "Max"),
                headers(grids.get(1)));
    }

    private static List<String> headers(Grid<?> grid) {
        return grid.getColumns().stream().map(Grid.Column::getHeaderText).toList();
    }

    private static Stream<Component> descendants(Component root) {
        return Stream.concat(Stream.of(root), root.getChildren().flatMap(StatsPanelIntegrationTest::descendants));
    }
}
