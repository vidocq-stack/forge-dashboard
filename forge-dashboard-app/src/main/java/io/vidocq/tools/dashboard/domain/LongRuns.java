package io.vidocq.tools.dashboard.domain;

import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Reads the result file of a long test. The file comes from a public repository and is shown behind the login: what
 * lacks a required field or is malformed is refused (empty), text is cut, and a link is kept only if it is http(s).
 */
public final class LongRuns {

    static final int HEADLINE_MAX = 120;
    static final int FIGURES_MAX = 6;
    private static final int TEXT_MAX = 60;
    private static final Pattern COMMIT = Pattern.compile("[0-9a-f]{7,64}");

    private static final Jsonb JSONB = JsonbBuilder.create();

    /** The raw file. */
    public record Raw(String kind, String name, String commit, String startedAt, String finishedAt, String verdict,
                      String host, String headline, List<RawFigure> figures, String report, String version) {
    }

    public record RawFigure(String label, String text, Double value, String unit, Double deltaPct) {
    }

    private static final Pattern VERSION = Pattern.compile("[0-9A-Za-z][0-9A-Za-z.+_-]{0,39}");

    private LongRuns() {
    }

    /**
     * @param json         the content of the file
     * @param expectedKind the kind of the folder it was found in: a file that says another kind is refused
     */
    /** A version as a pom writes it, or {@code null}: anything else is not shown. */
    private static String version(String text) {
        return text != null && VERSION.matcher(text.strip()).matches() ? text.strip() : null;
    }

    public static Optional<LongRun> parse(String json, String expectedKind) {
        Raw raw;
        try {
            raw = JSONB.fromJson(json, Raw.class);
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
        if (raw == null || !expectedKind.equals(raw.kind()) || blank(raw.name()) || blank(raw.commit())
                || !COMMIT.matcher(raw.commit().toLowerCase(Locale.ROOT)).matches()) {
            return Optional.empty();
        }
        Instant started = instant(raw.startedAt());
        LongRun.Verdict verdict = verdict(raw.verdict());
        if (started == null || verdict == null) {
            return Optional.empty();
        }
        return Optional.of(new LongRun(raw.kind(), cut(raw.name(), TEXT_MAX), raw.commit().toLowerCase(Locale.ROOT),
                started, instant(raw.finishedAt()), verdict, blank(raw.host()) ? null : cut(raw.host(), TEXT_MAX),
                raw.headline() == null ? "" : cut(raw.headline(), HEADLINE_MAX), figures(raw.figures()),
                webLink(raw.report()), version(raw.version())));
    }

    private static List<LongRun.Figure> figures(List<RawFigure> raw) {
        List<LongRun.Figure> out = new ArrayList<>();
        for (RawFigure f : raw == null ? List.<RawFigure>of() : raw) {
            if (f == null || blank(f.label()) || out.size() == FIGURES_MAX) {
                continue;
            }
            String text = !blank(f.text()) ? f.text() : f.value() == null ? null
                    : number(f.value()) + (blank(f.unit()) ? "" : " " + f.unit());
            if (text != null) {
                out.add(new LongRun.Figure(cut(f.label(), TEXT_MAX), cut(text, TEXT_MAX), f.deltaPct(), finite(f.value()),
                        blank(f.unit()) ? null : cut(f.unit(), TEXT_MAX)));
            }
        }
        return out;
    }

    private static Double finite(Double value) {
        return value == null || value.isNaN() || value.isInfinite() ? null : value;
    }

    /** 41200.0 is « 41200 », 2.84 stays « 2.84 ». */
    private static String number(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1e15 ? Long.toString((long) value)
                : Double.toString(value);
    }

    private static LongRun.Verdict verdict(String text) {
        if (text == null) {
            return null;
        }
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "passed" -> LongRun.Verdict.PASSED;
            case "failed" -> LongRun.Verdict.FAILED;
            case "info" -> LongRun.Verdict.INFO;
            default -> null;
        };
    }

    private static Instant instant(String text) {
        try {
            return blank(text) ? null : Instant.parse(text);
        } catch (RuntimeException notADate) {
            return null;
        }
    }

    private static String webLink(String link) {
        if (link == null) {
            return null;
        }
        String l = link.strip();
        return l.regionMatches(true, 0, "https://", 0, 8) || l.regionMatches(true, 0, "http://", 0, 7) ? l : null;
    }

    private static String cut(String text, int max) {
        String t = text.strip();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
