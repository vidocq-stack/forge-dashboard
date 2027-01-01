package io.vidocq.tools.dashboard.collect;

import io.vidocq.tools.dashboard.forge.FakeForgeApi;
import io.vidocq.tools.dashboard.forge.ForgeUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Vidocq version of a commit, read from the root pom of the monorepo. */
class VidocqVersionsTest {

    private static final String MONO = "Vidocq/vidocq";

    private FakeForgeApi forge;
    private VidocqVersions versions;

    @BeforeEach
    void setUp() {
        forge = new FakeForgeApi();
        versions = new VidocqVersions(forge);
    }

    private void pom(String commit, String text) {
        forge.files.put(MONO + "@" + commit + ":pom.xml", text);
    }

    private static String pom(String projectVersion) {
        return "<?xml version=\"1.0\"?>\n<project>\n  <modelVersion>4.0.0</modelVersion>\n"
                + "  <parent><groupId>g</groupId><artifactId>p</artifactId><version>9.9.9</version></parent>\n"
                + "  <!-- <version>8.8.8</version> -->\n"
                + "  <groupId>io.vidocq</groupId>\n  <artifactId>vidocq</artifactId>\n"
                + "  <version>" + projectVersion + "</version>\n"
                + "  <dependencyManagement><dependencies><dependency><version>7.7.7</version>"
                + "</dependency></dependencies></dependencyManagement>\n</project>\n";
    }

    /** The project's own version, not the parent's, nor one in a comment, nor a dependency's. */
    @Test
    void theVersionOfTheProjectItself() {
        assertEquals(Optional.of("1.0.0-SNAPSHOT"), VidocqVersions.parse(pom("1.0.0-SNAPSHOT")));
    }

    @Test
    void aVersionNotLiteralIsNoVersion() {
        assertTrue(VidocqVersions.parse(pom("${revision}")).isEmpty());
        assertTrue(VidocqVersions.parse("<project><artifactId>a</artifactId></project>").isEmpty());
        assertTrue(VidocqVersions.parse("not xml").isEmpty());
        assertTrue(VidocqVersions.parse(null).isEmpty());
    }

    @Test
    void readsEachCommitOnceAndOmitsTheOnesWithoutPom() {
        pom("aaaaaaaaaa", pom("0.6.0-SNAPSHOT"));
        pom("bbbbbbbbbb", pom("1.0.0-SNAPSHOT"));

        Map<String, String> found = versions.of("Vidocq", "vidocq", List.of("aaaaaaaaaa", "bbbbbbbbbb", "cccccccccc"));

        assertEquals(Map.of("aaaaaaaaaa", "0.6.0-SNAPSHOT", "bbbbbbbbbb", "1.0.0-SNAPSHOT"), found);
        int reads = forge.calls.get("readFile");
        versions.of("Vidocq", "vidocq", List.of("aaaaaaaaaa", "bbbbbbbbbb"));
        assertEquals(reads, forge.calls.get("readFile"), "a commit never changes: read once");
    }

    /** A forge that fails for a commit costs that commit's version only, and is tried again at the next pass. */
    @Test
    void aFailureSkipsTheCommitAndIsRetried() {
        pom("aaaaaaaaaa", pom("1.0.0-SNAPSHOT"));
        forge.failAlways("readFile", MONO, new ForgeUnavailableException("down", null));

        assertTrue(versions.of("Vidocq", "vidocq", List.of("aaaaaaaaaa")).isEmpty());

        forge.recover();
        assertEquals(Map.of("aaaaaaaaaa", "1.0.0-SNAPSHOT"), versions.of("Vidocq", "vidocq", List.of("aaaaaaaaaa")));
    }

    @Test
    void ignoresNullAndBlankCommits() {
        assertTrue(versions.of("Vidocq", "vidocq", java.util.Arrays.asList(null, " ")).isEmpty());
    }
}
