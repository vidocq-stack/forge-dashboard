package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.domain.FuzzRun;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The nightly fuzz runs that a runner outside the forge leaves as small result files in a folder. */
class FuzzFilesTest {

    @TempDir
    Path dir;

    private static String file(String commit, String started, String verdict) {
        return "{\"kind\": \"fuzz\", \"name\": \"nightly\", \"commit\": \"" + commit + "\", \"startedAt\": \"" + started
                + "\", \"finishedAt\": \"2026-12-31T04:20:00Z\", \"verdict\": \"" + verdict
                + "\", \"host\": \"clever-cloud\", \"headline\": \"1 h run\"}";
    }

    private void write(String name, String content) throws IOException {
        Files.writeString(dir.resolve(name), content);
    }

    @Test
    void aResultFileIsARunWithTheStatusOfItsVerdict() throws IOException {
        write("20261231-0320-6f3753aff7-fuzz.json", file("6f3753aff7a1", "2026-12-31T03:20:00Z", "passed"));
        write("20261230-0320-1111111111-fuzz.json", file("1111111111b2", "2026-12-30T03:20:00Z", "failed"));

        List<FuzzRun> runs = FuzzFiles.read(dir.toString(), 10);

        assertEquals(2, runs.size());
        FuzzRun newest = runs.getFirst();
        assertEquals("6f3753aff7a1", newest.commit());
        assertEquals(Instant.parse("2026-12-31T03:20:00Z"), newest.startedAt());
        assertEquals(Instant.parse("2026-12-31T04:20:00Z"), newest.stoppedAt());
        assertEquals("success", newest.status());
        assertEquals("failure", runs.get(1).status());
    }

    /** The mount may arrive before or after the dashboard: no folder is no run, not an error. */
    @Test
    void anAbsentBlankOrEmptyFolderIsNoRun() {
        assertTrue(FuzzFiles.read(dir.resolve("absent").toString(), 10).isEmpty());
        assertTrue(FuzzFiles.read("", 10).isEmpty());
        assertTrue(FuzzFiles.read(null, 10).isEmpty());
        assertTrue(FuzzFiles.read(dir.toString(), 10).isEmpty());
    }

    @Test
    void onlyValidFuzzResultFilesCount() throws IOException {
        write("20261231-0320-6f3753aff7-fuzz.json.tmp", file("6f3753aff7a1", "2026-12-31T03:20:00Z", "passed"));
        write("20261231-0321-6f3753aff7-fuzz", file("6f3753aff7a1", "2026-12-31T03:21:00Z", "passed"));
        write("20261231-0322-6f3753aff7-soak.json",
                file("6f3753aff7a1", "2026-12-31T03:22:00Z", "passed").replace("fuzz", "soak"));
        write("20261231-0323-6f3753aff7-fuzz.json", "{ not json");
        write("20261231-0324-6f3753aff7-fuzz.json", file("zzz", "2026-12-31T03:24:00Z", "passed"));
        write("20261231-0325-6f3753aff7-fuzz.json", "x".repeat(200_000));
        Files.createDirectory(dir.resolve("20261231-0326-6f3753aff7-fuzz.json"));
        write("20261231-0327-aaaaaaaaaa-fuzz.json", file("aaaaaaaaaa11", "2026-12-31T03:27:00Z", "passed"));

        List<FuzzRun> runs = FuzzFiles.read(dir.toString(), 10);

        assertEquals(1, runs.size());
        assertEquals("aaaaaaaaaa11", runs.getFirst().commit());
    }

    @Test
    void theNewestRunsAreKept() throws IOException {
        for (int day = 10; day <= 20; day++) {
            write("202612" + day + "-0320-aaaaaaaaaa-fuzz.json",
                    file("aaaaaaaaaa11", "2026-12-" + day + "T03:20:00Z", "passed"));
        }

        List<FuzzRun> runs = FuzzFiles.read(dir.toString(), 3);

        assertEquals(List.of(Instant.parse("2026-12-20T03:20:00Z"), Instant.parse("2026-12-19T03:20:00Z"),
                Instant.parse("2026-12-18T03:20:00Z")), runs.stream().map(FuzzRun::startedAt).toList());
    }

    /** The same night can be on the forge and in a file: one line, the forge's (it has a page). */
    @Test
    void mergingDropsAFileRunTheForgeAlreadyHas() {
        FuzzRun forge = new FuzzRun("6f3753aff7a1", Instant.parse("2026-12-31T03:20:30Z"),
                Instant.parse("2026-12-31T04:20:00Z"), "success", "https://codefloe.com/run/1");
        FuzzRun sameNight = new FuzzRun("6f3753aff7a1", Instant.parse("2026-12-31T03:20:00Z"),
                Instant.parse("2026-12-31T04:20:00Z"), "success", null);
        FuzzRun other = new FuzzRun("aaaaaaaaaa11", Instant.parse("2026-12-30T03:20:00Z"), null, "failure", null);

        List<FuzzRun> merged = FuzzFiles.merge(List.of(forge), List.of(sameNight, other), 10);

        assertEquals(List.of(forge, other), merged);
    }

    @Test
    void mergingSortsTheNewestFirstAndKeepsTheLimit() {
        FuzzRun a = new FuzzRun("a1a1a1a", Instant.parse("2026-12-29T03:00:00Z"), null, "success", null);
        FuzzRun b = new FuzzRun("b2b2b2b", Instant.parse("2026-12-31T03:00:00Z"), null, "success", null);
        FuzzRun c = new FuzzRun("c3c3c3c", Instant.parse("2026-12-30T03:00:00Z"), null, "success", null);

        assertEquals(List.of(b, c), FuzzFiles.merge(List.of(a, b), List.of(c), 2));
    }
}
