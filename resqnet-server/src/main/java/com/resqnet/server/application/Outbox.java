package com.resqnet.server.application;

import com.resqnet.common.dto.SystemEventDto;
import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.LiveEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * Messages produced while a transaction runs. They are handed to the publisher only after the commit,
 * so consoles and field units never hear about changes that were rolled back.
 */
public final class Outbox {

    static final String ORIGIN = "coordination-server";

    private final List<LiveEvent> events = new ArrayList<>();
    private final List<DispatchOrder> orders = new ArrayList<>();

    public void add(LiveEvent event) {
        events.add(event);
    }

    public void add(DispatchOrder order) {
        orders.add(order);
    }

    /** Journal entries are broadcast as ALERT events (consoles notify on WARNING and CRITICAL). */
    public void add(SystemEventDto journalEntry) {
        events.add(LiveEvent.of(EventType.ALERT, ORIGIN, journalEntry.centerCode(), journalEntry.level(),
                journalEntry.message(), journalEntry));
    }

    public void flush(EventPublisher publisher) {
        events.forEach(publisher::publish);
        orders.forEach(publisher::sendDispatchOrder);
        events.clear();
        orders.clear();
    }
}
