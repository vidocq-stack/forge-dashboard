package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.domain.FuzzRun;
import io.vidocq.tools.dashboard.domain.LongRun;
import io.vidocq.tools.dashboard.domain.LongRuns;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The nightly fuzz runs of a runner that has no job on the forge: one small result file per run
 * ({@code <YYYYMMDD-HHMM>-<sha10>-fuzz.json}, the contract of the soak and bench files with {@code kind} {@code fuzz}) in a
 * folder that the runner writes and the dashboard reads. A file is written under another name and renamed, so a
 * {@code .json} file is whole. Like the forge's runs, a file gives the status and never what the fuzzers found.
 */
final class FuzzFiles {

    static final String KIND = "fuzz";
    /** A result file is a few hundred bytes: a bigger one is not one. */
    static final long MAX_BYTES = 64 * 1024;
    /** The same run on the forge and in a file start within this time of each other. */
    static final Duration SAME_RUN = Duration.ofMinutes(10);
    private static final System.Logger LOG = System.getLogger(FuzzFiles.class.getName());

    private FuzzFiles() {
    }

    /**
     * The newest {@code limit} runs of the result files in {@code folder}; none when it is not set, absent, empty or
     * unreadable: the folder may be mounted after the dashboard starts.
     */
    static List<FuzzRun> read(String folder, int limit) {
        if (folder == null || folder.isBlank()) {
            return List.of();
        }
        Path dir = Path.of(folder.strip());
        List<Path> names;
        try (Stream<Path> files = Files.isDirectory(dir) ? Files.list(dir) : Stream.<Path>empty()) {
            // the name starts with the date: the newest names are the newest runs, so only those are opened
            names = files.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .limit(limit * 4L).toList();
        } catch (IOException | RuntimeException unreadable) {
            LOG.log(System.Logger.Level.WARNING, "Fuzz result folder not readable: " + unreadable.getClass().getSimpleName());
            return List.of();
        }
        List<FuzzRun> runs = new ArrayList<>();
        for (Path file : names) {
            run(file).ifPresentOrElse(runs::add, () -> LOG.log(System.Logger.Level.WARNING,
                    "Fuzz result file refused: " + file.getFileName()));
        }
        runs.sort(Comparator.comparing(FuzzRun::startedAt).reversed());
        return runs.size() <= limit ? List.copyOf(runs) : List.copyOf(runs.subList(0, limit));
    }

    /** The forge's runs, then those of the files that the forge does not have; the newest {@code limit}. */
    static List<FuzzRun> merge(List<FuzzRun> forge, List<FuzzRun> files, int limit) {
        List<FuzzRun> all = new ArrayList<>(forge);
        for (FuzzRun file : files) {
            if (forge.stream().noneMatch(f -> sameRun(f, file))) {
                all.add(file);
            }
        }
        all.sort(Comparator.comparing(FuzzRun::startedAt).reversed());
        return all.size() <= limit ? List.copyOf(all) : List.copyOf(all.subList(0, limit));
    }

    private static boolean sameRun(FuzzRun a, FuzzRun b) {
        return a.commit() != null && a.commit().equals(b.commit()) && a.startedAt() != null && b.startedAt() != null
                && Duration.between(a.startedAt(), b.startedAt()).abs().compareTo(SAME_RUN) <= 0;
    }

    private static Optional<FuzzRun> run(Path file) {
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > MAX_BYTES) {
                return Optional.empty();
            }
            // a fuzz run passes or fails: a verdict « info » says nothing about it
            return LongRuns.parse(Files.readString(file), KIND).filter(r -> r.verdict() != LongRun.Verdict.INFO)
                    .map(r -> new FuzzRun(r.commit(), r.startedAt(), r.finishedAt(),
                            r.verdict() == LongRun.Verdict.PASSED ? "success" : "failure", null));
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }
}
