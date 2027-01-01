package io.vidocq.tools.dashboard.ui.model;

import io.vidocq.tools.dashboard.domain.LongRun;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The figures table of the benches: the newest run of each bench, with the course of each figure over its runs. */
class BenchFiguresTest {

    private static final Instant T = Instant.parse("2026-12-27T14:07:00Z");

    private static LongRun run(String name, int day, LongRun.Figure... figures) {
        return new LongRun("bench", name, "6f3753aff7", T.plusSeconds(day * 86_400L), null, LongRun.Verdict.INFO, null,
                "", List.of(figures), null);
    }

    private static LongRun.Figure fig(String label, double value, String unit, Double delta) {
        return new LongRun.Figure(label, value + " " + unit, delta, value, unit);
    }

    @Test
    void oneRowPerFigureOfTheNewestRunOfEachBench() {
        List<LongRun> newestFirst = List.of(
                run("jsp", 3, fig("p99", 2.0, "ms", -20.0), fig("Max", 9.0, "ms", null)),
                run("rest", 2, fig("p99", 1.0, "ms", 5.0)),
                run("jsp", 1, fig("p99", 2.5, "ms", null)));

        List<BenchFigures.Row> rows = BenchFigures.rows(newestFirst);

        assertEquals(List.of("jsp", "jsp", "rest"), rows.stream().map(BenchFigures.Row::bench).toList());
        assertEquals(List.of("p99", "Max", "p99"), rows.stream().map(BenchFigures.Row::figure).toList());
        assertEquals("2.0 ms", rows.getFirst().latest());
        assertEquals("−20.0 %", rows.getFirst().change());
        assertEquals("+5.0 %", rows.get(2).change());
        assertEquals("—", rows.get(1).change());
    }

    /** The course runs from the oldest run to the newest, scaled between the lowest and the highest value. */
    @Test
    void theCourseOfAFigureOverTheRunsOfTheSameBench() {
        List<LongRun> newestFirst = List.of(
                run("jsp", 3, fig("p99", 2.0, "ms", null)),
                run("jsp", 2, fig("other", 7.0, "ms", null)),
                run("jsp", 1, fig("p99", 4.0, "ms", null)));

        BenchFigures.Row row = BenchFigures.rows(newestFirst).getFirst();

        assertEquals(List.of(1.0, 0.0), row.course());
        assertEquals("4.0 → 2.0 ms", row.courseTitle());
    }

    /** One value is no course; equal values are a flat line in the middle. */
    @Test
    void noCourseFromASingleRunAndAFlatLineWhenNothingMoves() {
        BenchFigures.Row single = BenchFigures.rows(List.of(run("jsp", 1, fig("p99", 2.0, "ms", null)))).getFirst();
        assertTrue(single.course().isEmpty());

        BenchFigures.Row flat = BenchFigures.rows(List.of(run("jsp", 2, fig("p99", 2.0, "ms", null)),
                run("jsp", 1, fig("p99", 2.0, "ms", null)))).getFirst();
        assertEquals(List.of(0.5, 0.5), flat.course());
    }

    /** A figure given as text only has no value: shown, without a course. */
    @Test
    void aFigureWithoutAValueHasNoCourse() {
        LongRun.Figure text = new LongRun.Figure("Requests", "38,148,112", null);
        BenchFigures.Row row = BenchFigures.rows(List.of(run("jsp", 2, text), run("jsp", 1, text))).getFirst();
        assertEquals("38,148,112", row.latest());
        assertTrue(row.course().isEmpty());
    }

    @Test
    void noBenchNoRows() {
        assertTrue(BenchFigures.rows(List.of()).isEmpty());
    }
}
