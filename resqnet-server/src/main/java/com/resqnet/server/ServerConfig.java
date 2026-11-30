package com.resqnet.server;

import com.resqnet.common.config.Settings;
import java.time.Duration;

/**
 * Configuration of the coordination server. Every value can be overridden with an environment variable,
 * e.g. {@code resqnet.db.url} with {@code RESQNET_DB_URL} (used by docker-compose).
 */
public record ServerConfig(
        String dbUrl, String dbUser, String dbPassword, int dbPoolSize, boolean demoData,
        String jmsUrl, String jmsUser, String jmsPassword,
        String rmiHostname, int rmiRegistryPort, int rmiObjectPort,
        int udpPort, String telemetrySecret, Duration heartbeatTimeout,
        String engineHost, int enginePort, Duration engineTimeout,
        Duration sessionTtl, Duration healthInterval, Duration triageInterval) {

    public static ServerConfig load(Settings s) {
        return new ServerConfig(
                s.get("resqnet.db.url", "jdbc:postgresql://localhost:5432/resqnet"),
                s.get("resqnet.db.user", "resqnet"),
                s.require("resqnet.db.password"),
                s.getInt("resqnet.db.pool-size", 10),
                s.getBoolean("resqnet.db.demo-data", true),
                s.require("resqnet.jms.url"),
                s.get("resqnet.jms.user", "resqnet"),
                s.require("resqnet.jms.password"),
                s.get("resqnet.rmi.hostname", "localhost"),
                s.getInt("resqnet.rmi.registry-port", 1099),
                s.getInt("resqnet.rmi.object-port", 1100),
                s.getInt("resqnet.udp.port", 9876),
                s.require("resqnet.telemetry.secret"),
                s.getDuration("resqnet.telemetry.timeout", Duration.ofSeconds(8)),
                s.get("resqnet.engine.host", "localhost"),
                s.getInt("resqnet.engine.port", 1050),
                s.getDuration("resqnet.engine.timeout", Duration.ofSeconds(5)),
                s.getDuration("resqnet.session.ttl", Duration.ofHours(12)),
                s.getDuration("resqnet.health.interval", Duration.ofSeconds(5)),
                s.getDuration("resqnet.triage.interval", Duration.ofSeconds(60)));
    }

    /** Secrets are never printed. */
    @Override
    public String toString() {
        return "ServerConfig[db=" + dbUrl + ", jms=" + jmsUrl.replaceAll("\\?.*", "") + ", rmi=" + rmiHostname + ":"
                + rmiRegistryPort + "/" + rmiObjectPort + ", udp=" + udpPort + ", heartbeatTimeout=" + heartbeatTimeout
                + ", engine=" + engineHost + ":" + enginePort + ", demoData=" + demoData + "]";
    }
}
