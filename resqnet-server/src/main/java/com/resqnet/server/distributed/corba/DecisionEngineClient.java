package com.resqnet.server.distributed.corba;

import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.error.ServiceUnavailableException;
import com.resqnet.common.error.ValidationException;
import com.resqnet.server.application.DecisionAdvisor;
import com.resqnet.server.monitoring.Metrics;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.omg.CORBA.ORB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import resqnet.decision.DecisionEngine;
import resqnet.decision.DecisionEngineHelper;
import resqnet.decision.InvalidRequest;

/**
 * CORBA client of the Python decision engine, built on JacORB.
 *
 * <p>The engine is addressed with a standard Interoperable Naming Service URL
 * ({@code corbaloc:iiop:1.2@host:port/DecisionEngine}); every call is a real GIOP request over TCP to
 * the omniORBpy server. ORB system exceptions (TRANSIENT, COMM_FAILURE, TIMEOUT...) are converted into
 * {@link ServiceUnavailableException}, so callers can degrade gracefully (manual dispatch).
 */
public final class DecisionEngineClient implements DecisionAdvisor, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(DecisionEngineClient.class);

    private final ORB orb;
    private final String url;
    private final String endpoint;
    private final Metrics metrics;
    private volatile DecisionEngine engine;

    public DecisionEngineClient(String host, int port, Duration callTimeout, Metrics metrics) {
        Properties props = new Properties();
        props.setProperty("org.omg.CORBA.ORBClass", "org.jacorb.orb.ORB");
        props.setProperty("org.omg.CORBA.ORBSingletonClass", "org.jacorb.orb.ORBSingleton");
        // Fail fast instead of retrying: the caller decides how to degrade.
        props.setProperty("jacorb.retries", "0");
        props.setProperty("jacorb.connection.client.connect_timeout", "3000");
        props.setProperty("jacorb.connection.client.pending_reply_timeout", String.valueOf(callTimeout.toMillis()));
        this.orb = ORB.init(new String[0], props);
        this.endpoint = host + ":" + port;
        this.url = "corbaloc:iiop:1.2@" + endpoint + "/DecisionEngine";
        this.metrics = metrics;
        log.info("Decision engine client ready ({}, ORB {})", url, orb.getClass().getName());
    }

    @Override
    public String endpoint() {
        return url;
    }

    @Override
    public AllocationAdvice recommend(IncidentDto incident, List<TeamDto> candidates, int maxResults)
            throws ServiceUnavailableException, ValidationException {
        // Lookup used to enrich the answer; the engine itself validates the candidate list (e.g. duplicates).
        Map<String, TeamDto> byCode = candidates.stream()
                .collect(Collectors.toMap(TeamDto::code, Function.identity(), (first, duplicate) -> first));
        resqnet.decision.TeamInfo[] teams = candidates.stream().map(IdlMapping::toIdl)
                .toArray(resqnet.decision.TeamInfo[]::new);
        long start = System.nanoTime();
        resqnet.decision.AllocationAdvice advice = invoke(e ->
                e.recommendTeams(IdlMapping.toIdl(incident), teams, (short) maxResults));
        double roundTrip = (System.nanoTime() - start) / 1_000_000.0;
        String version = invoke(DecisionEngine::version);
        log.info("CORBA recommendTeams({}) -> {} recommendation(s), engine {} ms, round trip {} ms",
                incident.code(), advice.recommendations.length, String.format("%.2f", advice.computeMillis),
                String.format("%.2f", roundTrip));
        return IdlMapping.fromIdl(advice, byCode, round(roundTrip), version, Instant.now());
    }

    @Override
    public List<IncidentPriorityDto> prioritize(List<IncidentDto> activeIncidents)
            throws ServiceUnavailableException, ValidationException {
        resqnet.decision.IncidentInfo[] incidents = activeIncidents.stream().map(IdlMapping::toIdl)
                .toArray(resqnet.decision.IncidentInfo[]::new);
        resqnet.decision.IncidentPriority[] priorities = invoke(e -> e.prioritizeIncidents(incidents));
        return IdlMapping.fromIdl(priorities, Instant.now());
    }

    @Override
    public EngineInfo status() throws ServiceUnavailableException {
        try {
            resqnet.decision.EngineStatus s = invoke(DecisionEngine::status);
            return new EngineInfo(s.engineName, s.engineVersion, s.runtime, s.strategy,
                    Instant.ofEpochMilli(s.startedAtEpochMs), s.requestsServed);
        } catch (ValidationException e) {
            throw new ServiceUnavailableException(e.getMessage());
        }
    }

    private <T> T invoke(EngineCall<T> call) throws ServiceUnavailableException, ValidationException {
        metrics.corbaCalls.increment();
        try {
            return call.apply(engine());
        } catch (InvalidRequest e) {
            throw new ValidationException("Decision engine rejected the request: " + e.reason);
        } catch (org.omg.CORBA.SystemException e) {
            metrics.corbaFailures.increment();
            engine = null; // resolve the reference again on the next call
            throw new ServiceUnavailableException("Decision engine unreachable at " + endpoint + " ("
                    + e.getClass().getSimpleName() + ", completed=" + completion(e) + ")");
        }
    }

    /** Resolves the corbaloc URL; narrow() checks the remote type with a _is_a request. */
    private DecisionEngine engine() {
        DecisionEngine current = engine;
        if (current == null) {
            current = DecisionEngineHelper.narrow(orb.string_to_object(url));
            engine = current;
        }
        return current;
    }

    private static String completion(org.omg.CORBA.SystemException e) {
        return switch (e.completed.value()) {
            case org.omg.CORBA.CompletionStatus._COMPLETED_YES -> "yes";
            case org.omg.CORBA.CompletionStatus._COMPLETED_NO -> "no";
            default -> "maybe";
        };
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    @Override
    public void close() {
        try {
            orb.shutdown(false);
            orb.destroy();
        } catch (RuntimeException e) {
            log.debug("ORB shutdown: {}", e.toString());
        }
    }

    @FunctionalInterface
    private interface EngineCall<T> {
        T apply(DecisionEngine engine) throws InvalidRequest;
    }
}
