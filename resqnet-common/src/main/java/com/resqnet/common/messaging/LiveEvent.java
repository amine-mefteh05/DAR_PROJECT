package com.resqnet.common.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.resqnet.common.model.EventLevel;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Envelope of every event published on the RESQNET topics (JSON text message).
 *
 * @param id         unique event id (idempotency / tracing)
 * @param type       event type, also copied to the JMS property {@code eventType} for selectors
 * @param at         publication time on the server
 * @param origin     producing component (e.g. "server/RMI", "server/UDP")
 * @param centerCode coordination center concerned, or null for global events
 * @param level      importance, used by consoles to decide whether to raise a notification
 * @param summary    human-readable one-liner for activity feeds
 * @param payload    typed payload serialized as JSON (see {@link EventType#payloadType()})
 */
public record LiveEvent(String id, EventType type, Instant at, String origin, String centerCode, EventLevel level,
                        String summary, JsonNode payload) {

    public LiveEvent {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(at, "at");
        level = level == null ? EventLevel.INFO : level;
    }

    public static LiveEvent of(EventType type, String origin, String centerCode, EventLevel level, String summary,
                               Object payload) {
        if (payload != null && !type.payloadType().isInstance(payload)) {
            throw new IllegalArgumentException(type + " expects " + type.payloadType().getSimpleName()
                    + " but got " + payload.getClass().getSimpleName());
        }
        return new LiveEvent(UUID.randomUUID().toString(), type, Instant.now(), origin, centerCode, level, summary,
                payload == null ? null : JsonCodec.toTree(payload));
    }

    /** Typed access to the payload, checked against the declared payload type of the event. */
    public <T> T payloadAs(Class<T> expected) {
        if (!expected.isAssignableFrom(type.payloadType())) {
            throw new IllegalArgumentException(type + " carries " + type.payloadType().getSimpleName());
        }
        return payload == null ? null : JsonCodec.treeToValue(payload, expected);
    }
}
