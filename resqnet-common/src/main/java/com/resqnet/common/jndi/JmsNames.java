package com.resqnet.common.jndi;

/**
 * Logical JNDI names of the JMS administered objects. The physical broker addresses they map to
 * are declared in {@code jndi.properties}; application code never uses physical names.
 */
public final class JmsNames {

    public static final String CONNECTION_FACTORY = "ConnectionFactory";

    /** Topic: incident created / updated (all coordination centers subscribe). */
    public static final String TOPIC_INCIDENTS = "topic/incidents";
    /** Topic: team status changes and live telemetry (positions). */
    public static final String TOPIC_TEAMS = "topic/teams";
    /** Topic: assignments created / updated. */
    public static final String TOPIC_ASSIGNMENTS = "topic/assignments";
    /** Topic: operational and technical alerts. */
    public static final String TOPIC_ALERTS = "topic/alerts";
    /** Topic: inter-center coordination (mutual aid), filtered by the "targetCenter" property. */
    public static final String TOPIC_COORDINATION = "topic/coordination";
    /** Topic: server heartbeat, service health and triage updates. */
    public static final String TOPIC_SYSTEM = "topic/system";
    /** Topic: simulation commands for the field-unit simulator (clearly identified as simulation). */
    public static final String TOPIC_SIMULATION = "topic/simulation";

    /** Queue: dispatch orders to field units (point-to-point, filtered by the "teamCode" property). */
    public static final String QUEUE_DISPATCH = "queue/dispatch";
    /** Queue: reliable reports sent by field units (acknowledged, arrived on scene, back at base). */
    public static final String QUEUE_FIELD_REPORTS = "queue/field-reports";

    private JmsNames() {
    }
}
