package com.resqnet.server.application;

import com.resqnet.common.dto.CenterDto;
import com.resqnet.common.dto.OperatorSession;
import com.resqnet.common.error.AccessDeniedException;
import com.resqnet.common.error.AuthenticationException;
import com.resqnet.common.model.OperatorRole;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** In-memory operator sessions (opaque random bearer tokens). Thread-safe. */
public final class SessionRegistry {

    /** A console is considered connected if it made a call within this window (consoles poll regularly). */
    private static final Duration ONLINE_WINDOW = Duration.ofSeconds(90);

    public record Session(String token, int operatorId, String username, String displayName, OperatorRole role,
                          int centerId, CenterDto center, Instant issuedAt, Instant expiresAt) {

        public String centerCode() {
            return center.code();
        }

        public boolean isOperator() {
            return role == OperatorRole.DISPATCHER || role == OperatorRole.SUPERVISOR;
        }

        public OperatorSession toDto() {
            return new OperatorSession(token, username, displayName, role, center, issuedAt, expiresAt);
        }

        @Override
        public String toString() {
            return username + "@" + center.code();
        }
    }

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Instant> lastSeen = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Duration ttl;
    private final Clock clock;

    public SessionRegistry(Duration ttl, Clock clock) {
        this.ttl = ttl;
        this.clock = clock;
    }

    public Session open(int operatorId, String username, String displayName, OperatorRole role, int centerId,
                        CenterDto center) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = clock.instant();
        Session session = new Session(token, operatorId, username, displayName, role, centerId, center, now,
                now.plus(ttl));
        sessions.put(token, session);
        lastSeen.put(token, now);
        return session;
    }

    public Session require(String token) throws AuthenticationException {
        if (token == null || token.isBlank()) {
            throw new AuthenticationException("Missing session token, please sign in");
        }
        Session session = sessions.get(token);
        Instant now = clock.instant();
        if (session == null || session.expiresAt().isBefore(now)) {
            if (session != null) {
                close(token);
            }
            throw new AuthenticationException("Session expired or invalid, please sign in again");
        }
        lastSeen.put(token, now);
        return session;
    }

    public Session requireRole(String token, OperatorRole... allowed) throws AuthenticationException,
            AccessDeniedException {
        Session session = require(token);
        Set<OperatorRole> roles = EnumSet.noneOf(OperatorRole.class);
        roles.addAll(Set.of(allowed));
        if (!roles.contains(session.role())) {
            throw new AccessDeniedException("Operation not allowed for role " + session.role());
        }
        return session;
    }

    /** Dispatchers and supervisors: every operational (non-technical) account. */
    public Session requireOperator(String token) throws AuthenticationException, AccessDeniedException {
        return requireRole(token, OperatorRole.DISPATCHER, OperatorRole.SUPERVISOR);
    }

    public void close(String token) {
        if (token != null) {
            sessions.remove(token);
            lastSeen.remove(token);
        }
    }

    public int operatorsOnline() {
        return onlineOperators().size();
    }

    public Map<String, Integer> operatorsOnlineByCenter() {
        return onlineOperators().stream()
                .collect(Collectors.groupingBy(Session::centerCode, Collectors.summingInt(s -> 1)));
    }

    private java.util.List<Session> onlineOperators() {
        Instant threshold = clock.instant().minus(ONLINE_WINDOW);
        return sessions.values().stream()
                .filter(Session::isOperator)
                .filter(s -> lastSeen.getOrDefault(s.token(), Instant.EPOCH).isAfter(threshold))
                .toList();
    }

    public void purgeExpired() {
        Instant now = clock.instant();
        sessions.values().removeIf(s -> {
            boolean expired = s.expiresAt().isBefore(now);
            if (expired) {
                lastSeen.remove(s.token());
            }
            return expired;
        });
    }
}
