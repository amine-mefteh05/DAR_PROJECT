package com.resqnet.server.application;

import com.resqnet.common.dto.CenterDto;
import com.resqnet.common.dto.OperatorSession;
import com.resqnet.common.error.AuthenticationException;
import com.resqnet.common.error.ResqnetException;
import com.resqnet.common.model.EventLevel;
import com.resqnet.server.persistence.Database;
import com.resqnet.server.persistence.Records.OperatorRecord;
import com.resqnet.server.persistence.Repositories;
import com.resqnet.server.security.PasswordHasher;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Authentication with PBKDF2 password verification and brute-force throttling. */
public final class AuthManager {

    private static final int MAX_FAILURES = 5;
    private static final Duration LOCKOUT = Duration.ofSeconds(60);
    /** Verified when the user does not exist, so that response time does not reveal valid usernames. */
    private static final String DUMMY_HASH = PasswordHasher.hash("dummy-password-for-timing".toCharArray());

    private record Failures(int count, Instant lastFailure) {
    }

    private final Database db;
    private final Repositories repos;
    private final SessionRegistry sessions;
    private final Journal journal;
    private final Clock clock;
    private final Map<String, Failures> failures = new ConcurrentHashMap<>();

    public AuthManager(Database db, Repositories repos, SessionRegistry sessions, Journal journal, Clock clock) {
        this.db = db;
        this.repos = repos;
        this.sessions = sessions;
        this.journal = journal;
        this.clock = clock;
    }

    public OperatorSession login(String username, char[] password) throws ResqnetException {
        try {
            if (username == null || username.isBlank() || password == null || password.length == 0) {
                throw new AuthenticationException("Username and password are required");
            }
            String user = username.strip().toLowerCase(Locale.ROOT);
            if (isLocked(user)) {
                throw new AuthenticationException("Too many failed attempts: account locked for 60 seconds");
            }
            OperatorRecord operator = db.read(c -> repos.operators().findByUsername(c, user)).orElse(null);
            boolean valid = PasswordHasher.verify(password, operator == null ? DUMMY_HASH : operator.passwordHash())
                    && operator != null && operator.active();
            if (!valid) {
                failures.merge(user, new Failures(1, clock.instant()),
                        (old, n) -> new Failures(old.count() + 1, clock.instant()));
                journal.log(EventLevel.WARNING, "SECURITY", "LOGIN_FAILED",
                        "Failed sign-in attempt for '" + user + "'", null, null);
                throw new AuthenticationException("Invalid username or password");
            }
            failures.remove(user);
            CenterDto center = db.read(c -> repos.centers().findDtoById(c, operator.centerId())).orElseThrow();
            SessionRegistry.Session session = sessions.open(operator.id(), operator.username(),
                    operator.displayName(), operator.role(), operator.centerId(), center);
            journal.log(EventLevel.INFO, "RMI", "SIGNED_IN",
                    operator.displayName() + " (" + operator.role() + ") signed in at " + center.code(),
                    center.code(), null);
            return session.toDto();
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
        }
    }

    public void logout(String token) {
        sessions.close(token);
    }

    private boolean isLocked(String user) {
        Failures f = failures.get(user);
        if (f == null || f.count() < MAX_FAILURES) {
            return false;
        }
        if (f.lastFailure().plus(LOCKOUT).isBefore(clock.instant())) {
            failures.remove(user);
            return false;
        }
        return true;
    }
}
