package io.vidocq.tools.dashboard.sonar;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** The pages of Sonar the dashboard links to, on the server the Sonar client reads ({@code SONAR_URL}). */
@ApplicationScoped
public class SonarLinks {

    @Inject
    @ConfigProperty(name = "sonar/mp-rest/url", defaultValue = "https://sonar.vidocq.dev")
    String sonarUrl;

    public SonarLinks() {
    }

    /** For the tests. */
    public SonarLinks(String sonarUrl) {
        this.sonarUrl = sonarUrl;
    }

    /** The page of one measure ({@code coverage}, {@code ncloc}) of the project {@code key}. */
    public String measure(String key, String metric) {
        return sonarUrl.replaceAll("/+$", "") + "/component_measures?id=" + URLEncoder.encode(key, StandardCharsets.UTF_8)
                + "&metric=" + URLEncoder.encode(metric, StandardCharsets.UTF_8);
    }
}
