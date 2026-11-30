package com.resqnet.server.application;

import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.TeamRecommendation;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers the last engine advice per incident so that a dispatch can be audited with the engine's
 * score and rationale. The client never sends scores itself: the server trusts only its own records.
 */
public final class AdviceCache {

    private static final Duration VALIDITY = Duration.ofMinutes(10);

    private record Entry(AllocationAdvice advice, Instant storedAt) {
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final Clock clock;

    public AdviceCache(Clock clock) {
        this.clock = clock;
    }

    public void put(AllocationAdvice advice) {
        entries.put(advice.incidentCode(), new Entry(advice, clock.instant()));
    }

    public Optional<TeamRecommendation> recommendationFor(String incidentCode, String teamCode) {
        Entry entry = entries.get(incidentCode);
        if (entry == null || entry.storedAt().plus(VALIDITY).isBefore(clock.instant())) {
            return Optional.empty();
        }
        return entry.advice().recommendations().stream().filter(r -> r.teamCode().equals(teamCode)).findFirst();
    }
}
