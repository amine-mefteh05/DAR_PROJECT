package com.resqnet.server.support;

import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.dto.TeamRecommendation;
import com.resqnet.common.error.ServiceUnavailableException;
import com.resqnet.server.application.DecisionAdvisor;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stand-in for the CORBA engine in application-level tests (the real engine is covered by
 * CorbaInteropIT). Ranks dispatchable teams by distance and can simulate an outage.
 */
public final class FakeDecisionAdvisor implements DecisionAdvisor {

    public volatile boolean available = true;
    public final AtomicInteger calls = new AtomicInteger();

    @Override
    public AllocationAdvice recommend(IncidentDto incident, List<TeamDto> candidates, int maxResults)
            throws ServiceUnavailableException {
        check();
        List<TeamRecommendation> ranked = candidates.stream()
                .filter(t -> t.status().isDispatchable())
                .sorted(Comparator.comparingDouble(t -> t.position().distanceKmTo(incident.location())))
                .limit(maxResults)
                .map(t -> new TeamRecommendation(t.code(), t.name(), t.type(), t.centerCode(),
                        100 - t.position().distanceKmTo(incident.location()), t.position().distanceKmTo(incident.location()),
                        5.0, !t.centerCode().equals(incident.centerCode()), List.of(), "closest team (fake engine)"))
                .toList();
        return new AllocationAdvice(incident.code(), ranked, 1, ranked.size(), candidates.size() - ranked.size(),
                List.of(), "fake advice", 0.1, 0.2, "fake", Instant.now());
    }

    @Override
    public List<IncidentPriorityDto> prioritize(List<IncidentDto> activeIncidents) throws ServiceUnavailableException {
        check();
        Instant now = Instant.now();
        AtomicInteger rank = new AtomicInteger();
        return activeIncidents.stream()
                .sorted(Comparator.comparingInt((IncidentDto i) -> i.severity().level()).reversed())
                .map(i -> new IncidentPriorityDto(i.code(), i.severity().level() * 20.0, rank.incrementAndGet(),
                        "fake triage", now))
                .toList();
    }

    @Override
    public EngineInfo status() throws ServiceUnavailableException {
        check();
        return new EngineInfo("fake", "0", "JVM", "distance only", Instant.now(), calls.get());
    }

    @Override
    public String endpoint() {
        return "fake://engine";
    }

    private void check() throws ServiceUnavailableException {
        calls.incrementAndGet();
        if (!available) {
            throw new ServiceUnavailableException("Decision engine unreachable (simulated outage)");
        }
    }
}
