package io.vidocq.tools.dashboard.roadmap;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The release plan table of the roadmap file, read from its markdown: the rows whose first cell starts with a version
 * ({@code | **0.5.0 — name** | content | estimate |}). Tolerant: whatever is not such a row is ignored, so that a
 * change of shape of the file gives no row, not an error.
 */
public final class RoadmapPlan {

    private static final Pattern VERSION = Pattern.compile("^v?(\\d+\\.\\d+\\.(?:\\d+|x)(?:-RC\\d+)?)(?!\\w)");

    private RoadmapPlan() {
    }

    public static List<PlanRow> parse(String markdown) {
        List<PlanRow> rows = new ArrayList<>();
        if (markdown == null) {
            return rows;
        }
        for (String line : markdown.split("\\R")) {
            String text = line.strip();
            if (!text.startsWith("|")) {
                continue;
            }
            String[] cells = text.substring(1).split("\\|", -1);
            Matcher version = VERSION.matcher(cells[0].replace("*", "").strip());
            if (cells.length >= 2 && version.find()) {
                String estimate = cells.length >= 3 ? cells[2].strip() : "";
                rows.add(new PlanRow(version.group(1), cells[1].strip(), estimate));
            }
        }
        return rows;
    }
}
