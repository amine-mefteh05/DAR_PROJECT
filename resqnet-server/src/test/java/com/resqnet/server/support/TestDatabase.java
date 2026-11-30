package com.resqnet.server.support;

import com.resqnet.server.persistence.Database;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import org.junit.jupiter.api.Assumptions;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * One real PostgreSQL 17 instance (Testcontainers) shared by the integration tests of the JVM.
 * {@link #reset()} rebuilds the schema with the Flyway migrations, so every test starts from the
 * same reproducible demo dataset.
 */
public final class TestDatabase {

    private static PostgreSQLContainer container;
    private static Database database;

    private TestDatabase() {
    }

    public static synchronized Database get() {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker is required for database integration tests");
        if (database == null) {
            container = new PostgreSQLContainer("postgres:17.12-alpine");
            container.start();
            database = Database.connect(container.getJdbcUrl(), container.getUsername(), container.getPassword(),
                    20, Duration.ofSeconds(30));
            database.migrate(true);
        }
        return database;
    }

    /** Drops and re-creates the schema, then replays every migration (schema + reference + demo data). */
    public static Database reset() throws Exception {
        Database db = get();
        try (Connection c = db.dataSource().getConnection(); Statement st = c.createStatement()) {
            st.execute("DROP SCHEMA public CASCADE");
            st.execute("CREATE SCHEMA public");
        }
        db.migrate(true);
        return db;
    }
}
