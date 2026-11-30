package com.resqnet.server.distributed.corba;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.error.ServiceUnavailableException;
import com.resqnet.common.error.ValidationException;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.model.TeamType;
import com.resqnet.common.testing.Fixtures;
import com.resqnet.server.application.DecisionAdvisor.EngineInfo;
import com.resqnet.server.monitoring.Metrics;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Java (JacORB) to Python (omniORBpy) interoperability over IIOP. The engine image is built from the
 * project's own Dockerfile and IDL, so this test exercises exactly what runs in production.
 */
@Testcontainers(disabledWithoutDocker = true)
class CorbaInteropIT {

    private static final Path ROOT = Path.of(System.getProperty("user.dir")).getParent();

    @Container
    static final GenericContainer<?> ENGINE = new GenericContainer<>(
            new ImageFromDockerfile("resqnet/decision-engine-it", false)
                    .withFileFromPath("idl/resqnet.idl", ROOT.resolve("idl/resqnet.idl"))
                    .withFileFromPath("decision-engine/resqnet_engine", ROOT.resolve("decision-engine/resqnet_engine"))
                    .withFileFromPath("decision-engine/Dockerfile", ROOT.resolve("decision-engine/Dockerfile"))
                    .withDockerfilePath("decision-engine/Dockerfile")
                    .withTarget("runtime"))
            .withExposedPorts(1050)
            .waitingFor(Wait.forLogMessage(".*Decision engine ready.*", 1));

    private static final Metrics METRICS = new Metrics();
    private static DecisionEngineClient client;

    @BeforeAll
    static void connect() {
        client = new DecisionEngineClient(ENGINE.getHost(), ENGINE.getMappedPort(1050), Duration.ofSeconds(5), METRICS);
    }

    @AfterAll
    static void disconnect() {
        if (client != null) {
            client.close();
        }
    }

    private static TeamDto team(String code, TeamType type, TeamStatus status, double lat, double lon, String center) {
        GeoPoint p = new GeoPoint(lat, lon);
        return new TeamDto(1, code, code + " name", type, center, status, 4, p, p, LinkStatus.ONLINE, Instant.now(),
                null, null, null, 0, Instant.now(), 1);
    }

    @Test
    void statusIsServedByThePythonRuntime() throws Exception {
        EngineInfo info = client.status();
        assertThat(info.name()).isEqualTo("RESQNET Decision Engine");
        assertThat(info.runtime()).contains("CPython").contains("omniORBpy");
    }

    @Test
    void structuredRecommendationTravelsBothWays() throws Exception {
        IncidentDto fire = Fixtures.incident(); // CRITICAL fire at Charguia, center ARI, 1 team engaged
        AllocationAdvice advice = client.recommend(fire, List.of(
                team("FIR-03", TeamType.FIRE_BRIGADE, TeamStatus.AVAILABLE, 36.8601, 10.1934, "ARI"),
                team("AMB-04", TeamType.AMBULANCE, TeamStatus.AVAILABLE, 36.8478, 10.2101, "ARI"),
                team("FIR-01", TeamType.FIRE_BRIGADE, TeamStatus.AVAILABLE, 36.8016, 10.1741, "TUN"),
                team("POL-02", TeamType.POLICE, TeamStatus.ON_SCENE, 36.8552, 10.1650, "ARI")), 5);

        assertThat(advice.incidentCode()).isEqualTo(fire.code());
        assertThat(advice.recommendations()).extracting(r -> r.teamCode()).first().isEqualTo("FIR-03");
        assertThat(advice.recommendations().get(0).teamName()).as("enriched on the Java side").isEqualTo("FIR-03 name");
        assertThat(advice.recommendations().get(0).factors()).hasSize(5);
        assertThat(advice.recommendations()).filteredOn(r -> r.teamCode().equals("FIR-01"))
                .singleElement().satisfies(r -> assertThat(r.crossCenter()).isTrue());
        assertThat(advice.candidatesExcluded()).as("POL-02 is on scene").isEqualTo(1);
        assertThat(advice.roundTripMillis()).isPositive();
        assertThat(advice.engineVersion()).isEqualTo("1.0.0");
    }

    @Test
    void userExceptionRaisedInPythonIsCaughtAsTypedJavaException() {
        TeamDto duplicate = team("FIR-03", TeamType.FIRE_BRIGADE, TeamStatus.AVAILABLE, 36.86, 10.19, "ARI");
        assertThatThrownBy(() -> client.recommend(Fixtures.incident(), List.of(duplicate, duplicate), 3))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("duplicate candidate team FIR-03");
    }

    @Test
    void triageRanksIncidentsByUrgency() throws Exception {
        IncidentDto critical = Fixtures.incident();
        IncidentDto minor = new IncidentDto(8, "INC-2026-0008", "Minor flood", IncidentCategory.FLOOD, Severity.LOW,
                IncidentStatus.REPORTED, null, null, new GeoPoint(36.83, 10.10), 0, "ARI", "x", Instant.now(),
                Instant.now(), null, List.of(), null, null, null, 1);
        List<IncidentPriorityDto> ranking = client.prioritize(List.of(minor, critical));
        assertThat(ranking).extracting(IncidentPriorityDto::incidentCode).containsExactly(critical.code(), minor.code());
        assertThat(ranking.get(0).rank()).isEqualTo(1);
        assertThat(ranking.get(0).rationale()).contains("CRITICAL");
    }

    @Test
    void unreachableEngineFailsFastWithServiceUnavailable() throws Exception {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            unusedPort = socket.getLocalPort();
        }
        try (DecisionEngineClient down = new DecisionEngineClient("localhost", unusedPort, Duration.ofSeconds(2), METRICS)) {
            long start = System.nanoTime();
            assertThatThrownBy(down::status).isInstanceOf(ServiceUnavailableException.class)
                    .hasMessageContaining("TRANSIENT");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
        }
    }
}
