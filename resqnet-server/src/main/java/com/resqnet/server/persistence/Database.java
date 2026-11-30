package com.resqnet.server.persistence;

import com.resqnet.common.error.ConflictException;
import com.resqnet.common.error.ResqnetException;
import com.resqnet.common.error.ServiceUnavailableException;
import com.resqnet.common.error.ValidationException;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.time.Duration;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PostgreSQL access: connection pool (HikariCP), schema migrations (Flyway) and transaction demarcation.
 * SQL errors are translated into the business exceptions of the remote API.
 */
public final class Database implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(Database.class);

    /** Friendly messages for constraint violations that can legitimately happen under concurrency. */
    private static final Map<String, String> CONSTRAINT_MESSAGES = Map.of(
            "ux_assignment_active_team", "This team is already engaged on another mission",
            "ux_mutual_aid_pending", "A mutual-aid request for this team is already pending",
            "rescue_team_code_key", "A team with this code already exists");

    private final HikariDataSource dataSource;

    private Database(HikariDataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** Opens the pool, waiting up to {@code startupTimeout} for the database to accept connections. */
    public static Database connect(String url, String user, String password, int poolSize, Duration startupTimeout) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("resqnet-db");
        config.setJdbcUrl(url);
        config.setUsername(user);
        config.setPassword(password);
        config.setMaximumPoolSize(poolSize);
        config.setMinimumIdle(Math.min(2, poolSize));
        config.setConnectionTimeout(5_000);
        config.setValidationTimeout(2_000);
        config.setInitializationFailTimeout(startupTimeout.toMillis());
        config.addDataSourceProperty("ApplicationName", "resqnet-server");
        config.addDataSourceProperty("tcpKeepAlive", "true");
        return new Database(new HikariDataSource(config));
    }

    public MigrateResult migrate(boolean includeDemoScenario) {
        String[] locations = includeDemoScenario
                ? new String[] {"classpath:db/migration", "classpath:db/demo"}
                : new String[] {"classpath:db/migration"};
        MigrateResult result = Flyway.configure()
                .dataSource(dataSource)
                .locations(locations)
                .load()
                .migrate();
        log.info("Database schema at version {} ({} migration(s) applied now, demo scenario {})",
                result.targetSchemaVersion, result.migrationsExecuted, includeDemoScenario ? "enabled" : "disabled");
        return result;
    }

    public DataSource dataSource() {
        return dataSource;
    }

    public String poolStatus() {
        var pool = dataSource.getHikariPoolMXBean();
        return pool == null ? "pool starting"
                : "pool " + pool.getActiveConnections() + " active / " + pool.getTotalConnections() + " open";
    }

    /** Runs {@code work} in a transaction: commit on success, rollback on any exception. */
    public <T> T inTransaction(SqlWork<T> work) throws ResqnetException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException | ResqnetException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        } catch (SQLException e) {
            throw translate(e);
        }
    }

    /** Runs read-only work in auto-commit mode. */
    public <T> T read(SqlWork<T> work) throws ResqnetException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setReadOnly(true);
            try {
                return work.execute(connection);
            } finally {
                connection.setReadOnly(false);
            }
        } catch (SQLException e) {
            throw translate(e);
        }
    }

    static ResqnetException translate(SQLException e) {
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        String message = e.getMessage() == null ? "" : e.getMessage();
        if (e instanceof SQLTransientConnectionException || state.startsWith("08")) {
            log.error("Database unavailable: {}", message);
            return new ServiceUnavailableException("The database is unavailable, please retry in a moment");
        }
        switch (state) {
            case "23505" -> {
                String friendly = CONSTRAINT_MESSAGES.entrySet().stream()
                        .filter(entry -> message.contains(entry.getKey()))
                        .map(Map.Entry::getValue)
                        .findFirst().orElse("The operation conflicts with existing data");
                return new ConflictException(friendly);
            }
            case "40001", "40P01" -> {
                return new ConflictException("Concurrent update detected, please retry");
            }
            case "23514", "23502", "22001", "22003", "23503" -> {
                log.warn("Constraint violation: {}", message);
                return new ValidationException("The data violates a business constraint");
            }
            default -> throw new DataAccessException("Unexpected database error (SQLState " + state + ")", e);
        }
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException e) {
            log.warn("Rollback failed", e);
        }
    }

    @Override
    public void close() {
        dataSource.close();
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T execute(Connection connection) throws SQLException, ResqnetException;
    }
}
