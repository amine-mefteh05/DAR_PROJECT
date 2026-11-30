package com.resqnet.server.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.resqnet.common.error.ConflictException;
import com.resqnet.server.application.SessionRegistry.Session;
import com.resqnet.server.support.TestHarness;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Protection against conflicting assignments under real concurrency (RMI serves calls on many threads). */
class ConcurrentDispatchIT {

    private static final int OPERATORS = 12;
    private TestHarness h;

    @BeforeEach
    void setUp() throws Exception {
        h = new TestHarness();
    }

    @AfterEach
    void tearDown() {
        h.close();
    }

    @Test
    void concurrentDispatchesOfTheSameTeamProduceExactlyOneAssignment() throws Exception {
        Session tunis = h.login("tunis.dispatch");
        h.setOnline("FIR-01");
        List<String> incidents = new ArrayList<>();
        for (int i = 0; i < OPERATORS; i++) {
            incidents.add(h.incidents.report(tunis, TestHarness.fireInBardo()).code());
        }

        ExecutorService pool = Executors.newFixedThreadPool(OPERATORS);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (String incident : incidents) {
            futures.add(pool.submit(() -> {
                go.await();
                try {
                    h.allocation.dispatch(tunis, incident, "FIR-01");
                    successes.incrementAndGet();
                } catch (ConflictException e) {
                    conflicts.incrementAndGet();
                }
                return null;
            }));
        }
        go.countDown(); // all operators click "Dispatch" at the same time
        for (Future<?> f : futures) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(successes.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(OPERATORS - 1);
        assertThat(activeAssignmentsOf("FIR-01")).isEqualTo(1);
        assertThat(h.publisher.ordersFor("FIR-01")).as("a single dispatch order is sent").hasSize(1);
    }

    @Test
    void databaseConstraintRejectsASecondActiveAssignmentEvenWithoutApplicationChecks() throws Exception {
        try (Connection c = h.db.dataSource().getConnection(); Statement st = c.createStatement()) {
            String insert = """
                    INSERT INTO assignment (incident_id, team_id, assigned_by, assigning_center_id)
                    SELECT (SELECT id FROM incident WHERE status = 'REPORTED' ORDER BY id LIMIT 1),
                           (SELECT id FROM rescue_team WHERE code = 'HAZ-01'), 'test', 1""";
            st.executeUpdate(insert);
            assertThatThrownBy(() -> st.executeUpdate(insert))
                    .isInstanceOf(SQLException.class)
                    .satisfies(e -> assertThat(((SQLException) e).getSQLState()).isEqualTo("23505"))
                    .hasMessageContaining("ux_assignment_active_team");
        }
    }

    private int activeAssignmentsOf(String teamCode) throws SQLException {
        try (Connection c = h.db.dataSource().getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     SELECT count(*) FROM assignment a JOIN rescue_team t ON t.id = a.team_id
                     WHERE t.code = ? AND a.status IN ('DISPATCHED', 'ON_SCENE')""")) {
            ps.setString(1, teamCode);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}
