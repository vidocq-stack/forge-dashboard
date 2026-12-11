package io.vidocq.tools.dashboard.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The version, commit and build time Maven writes into the application. */
class BuildInfoTest {

    @Test
    void readsWhatMavenWrote() {
        Properties p = new Properties();
        p.setProperty("version", "0.2.0-SNAPSHOT");
        p.setProperty("revision", "9168b59c0ffee");
        p.setProperty("built", "2026-12-11T14:32:05Z");

        BuildInfo info = BuildInfo.of(p);

        assertEquals(new BuildInfo("0.2.0-SNAPSHOT", "9168b59c0ffee", Instant.parse("2026-12-11T14:32:05Z")), info);
        assertEquals("9168b59", info.shortRevision());
        assertEquals("0.2.0-SNAPSHOT · 9168b59 · 2026-12-11 14:32 UTC", info.label());
    }

    /** A build outside CI has no commit; a file Maven did not filter shows its placeholders, never a broken page. */
    @Test
    void localOrUnfilteredBuilds() {
        Properties p = new Properties();
        p.setProperty("version", "${project.version}");
        p.setProperty("revision", "dev");
        p.setProperty("built", "${build.time}");

        BuildInfo info = BuildInfo.of(p);

        assertEquals("?", info.version());
        assertEquals("dev", info.shortRevision());
        assertNull(info.builtAt());
        assertEquals("? · dev", info.label());
    }

    /** The file of this build: what the tests compiled. */
    @Test
    void theApplicationKnowsItsOwnBuild() {
        BuildInfo info = BuildInfo.current();
        assertFalse(info.version().equals("?"), info.label());
        assertFalse(info.builtAt() == null, info.label());
    }
}
