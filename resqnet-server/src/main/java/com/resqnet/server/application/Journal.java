package com.resqnet.server.application;

import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.model.EventLevel;
import com.resqnet.server.persistence.Database;
import com.resqnet.server.persistence.EventRepository;
import java.sql.Connection;
import java.sql.SQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Operational journal: persisted in system_event and broadcast to every console. */
public final class Journal {

    private static final Logger log = LoggerFactory.getLogger(Journal.class);

    private final Database database;
    private final EventRepository events;
    private final EventPublisher publisher;

    public Journal(Database database, EventRepository events, EventPublisher publisher) {
        this.database = database;
        this.events = events;
        this.publisher = publisher;
    }

    /** Records inside the caller's transaction; publish through the caller's outbox after commit. */
    public SystemEventDto record(Connection c, EventLevel level, String source, String type, String message,
                                 String centerCode, String refCode) throws SQLException {
        log.info("[{}] {} {}: {}", source, level, type, message);
        return events.insert(c, level, source, type, message, centerCode, refCode);
    }

    /** Records in its own transaction and publishes immediately. Never throws: journaling is best effort. */
    public void log(EventLevel level, String source, String type, String message, String centerCode, String refCode) {
        try {
            SystemEventDto entry = database.inTransaction(c -> record(c, level, source, type, message, centerCode, refCode));
            Outbox outbox = new Outbox();
            outbox.add(entry);
            outbox.flush(publisher);
        } catch (Exception e) {
            log.warn("Could not journal '{}': {}", message, e.getMessage());
        }
    }
}
