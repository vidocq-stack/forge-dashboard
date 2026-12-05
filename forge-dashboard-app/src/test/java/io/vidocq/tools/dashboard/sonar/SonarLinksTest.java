package io.vidocq.tools.dashboard.sonar;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The Sonar pages the projects grid links to. */
class SonarLinksTest {

    @Test
    void measurePageOfAProject() {
        var links = new SonarLinks("https://sonar.vidocq.dev/");

        assertEquals("https://sonar.vidocq.dev/component_measures?id=vidocq-vauban&metric=coverage",
                links.measure("vidocq-vauban", "coverage"));
        assertEquals("https://sonar.vidocq.dev/component_measures?id=vidocq-vauban&metric=ncloc",
                links.measure("vidocq-vauban", "ncloc"));
    }

    /** A key set by hand may hold characters a query string must escape. */
    @Test
    void theKeyIsEscaped() {
        assertEquals("https://s/component_measures?id=org%3Arepo+x&metric=ncloc",
                new SonarLinks("https://s").measure("org:repo x", "ncloc"));
    }
}
