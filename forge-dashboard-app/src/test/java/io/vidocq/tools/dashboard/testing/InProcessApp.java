package io.vidocq.tools.dashboard.testing;

import jakarta.enterprise.inject.spi.CDI;

import javax.sql.DataSource;
import java.sql.SQLException;

/**
 * The beans of the application that {@link DashboardTest} starts, once for the whole run, with the PostgreSQL of the
 * dev services. The test classes are part of the application module in that layer, so a bean read here casts to the
 * classes of the tests.
 * <p>
 * A bean declared in {@code src/test/java} is never part of the application: the fakes are passed to the
 * constructors of the beans under test instead.
 */
public final class InProcessApp {

    private InProcessApp() {
    }

    /** The application is already up when a test of a {@link DashboardTest} class runs. */
    public static void start() {
    }

    public static <T> T bean(Class<T> type) {
        return CDI.current().select(type).get();
    }

    /** Empties the tables, identities included, so that each test starts from a known state. */
    public static void truncate(String... tables) {
        try (var c = bean(DataSource.class).getConnection(); var s = c.createStatement()) {
            s.execute("TRUNCATE TABLE " + String.join(", ", tables) + " RESTART IDENTITY");
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
