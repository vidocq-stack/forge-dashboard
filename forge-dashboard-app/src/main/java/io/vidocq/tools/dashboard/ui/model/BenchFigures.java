package io.vidocq.tools.dashboard.ui.model;

import io.vidocq.tools.dashboard.domain.LongRun;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * The figures of the benches as table rows: for each bench (by name), the figures of its newest run, each with the
 * course it took over the runs of that bench. The runs come newest first.
 */
public final class BenchFigures {

    private static final String DASH = "—";

    private BenchFigures() {
    }

    /**
     * @param bench       the bench's name
     * @param figure      the figure's label
     * @param latest      the text of the figure in the newest run
     * @param change      the change the run states, « −20.0 % », a dash when it states none
     * @param course      the values from the oldest run to the newest, scaled 0..1; empty with less than two values
     * @param courseTitle the same values as text, for a tooltip
     */
    public record Row(String bench, String figure, String latest, String change, List<Double> course,
                      String courseTitle) {
    }

    public static List<Row> rows(List<LongRun> newestFirst) {
        Map<String, List<LongRun>> byBench = new LinkedHashMap<>();
        for (LongRun run : newestFirst) {
            byBench.computeIfAbsent(run.name(), n -> new ArrayList<>()).add(run);
        }
        List<Row> rows = new ArrayList<>();
        byBench.forEach((name, runs) -> {
            for (LongRun.Figure figure : runs.getFirst().figures()) {
                rows.add(row(name, figure, runs));
            }
        });
        return rows;
    }

    private static Row row(String bench, LongRun.Figure figure, List<LongRun> newestFirst) {
        List<Double> values = new ArrayList<>();
        for (int i = newestFirst.size() - 1; i >= 0; i--) {
            newestFirst.get(i).figures().stream()
                    .filter(f -> f.label().equals(figure.label()) && f.value() != null).findFirst()
                    .ifPresent(f -> values.add(f.value()));
        }
        boolean course = values.size() >= 2 && figure.value() != null;
        return new Row(bench, figure.label(), figure.text(), change(figure.deltaPct()),
                course ? scaled(values) : List.of(), course ? title(values, figure.unit()) : "");
    }

    private static String change(Double pct) {
        if (pct == null) {
            return DASH;
        }
        return (pct < 0 ? "−" : "+") + String.format(Locale.ROOT, "%.1f", Math.abs(pct)) + " %";
    }

    private static List<Double> scaled(List<Double> values) {
        double min = values.stream().mapToDouble(Double::doubleValue).min().orElse(0);
        double max = values.stream().mapToDouble(Double::doubleValue).max().orElse(0);
        return values.stream().map(v -> max == min ? 0.5 : (v - min) / (max - min)).toList();
    }

    private static String title(List<Double> values, String unit) {
        StringJoiner joined = new StringJoiner(" → ");
        values.forEach(v -> joined.add(Double.toString(v)));
        return joined + (unit == null || unit.isBlank() ? "" : " " + unit);
    }
}
