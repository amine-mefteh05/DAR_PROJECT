package com.resqnet.server.distributed.udp;

import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.TelemetryStats;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.telemetry.Heartbeat;
import com.resqnet.server.application.LinkMonitor;
import com.resqnet.server.application.TelemetryListener;
import com.resqnet.server.monitoring.Metrics;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Liveness state of every field unit, fed by UDP heartbeats.
 *
 * <p>UDP gives no delivery guarantee, so the protocol carries what is needed to reason about it:
 * a per-boot sequence number (gaps = lost datagrams, non-increasing = replay/duplicate, rejected),
 * a sender timestamp (stale packets rejected) and an HMAC (checked by the codec). A unit whose
 * heartbeats stop for longer than the timeout is declared LOST by {@link #supervise()}.
 * Thread-safe: the receiver thread and the supervisor thread update links concurrently.
 */
public final class AgentLinkRegistry implements LinkMonitor {

    private static final Duration MAX_CLOCK_SKEW = Duration.ofSeconds(60);

    public enum Verdict { ACCEPTED, UNKNOWN_UNIT, STALE, REPLAYED }

    private static final class Link {
        private final String teamCode;
        private LinkStatus status = LinkStatus.UNKNOWN;
        private Instant lastSeen;
        private long bootId = -1;
        private long lastSequence = -1;
        private long received;
        private long missed;
        private Heartbeat last;

        private Link(String teamCode) {
            this.teamCode = teamCode;
        }
    }

    private final Map<String, Link> links = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> rejections = new ConcurrentHashMap<>();
    private final TelemetryListener listener;
    private final Metrics metrics;
    private final Clock clock;
    private final Duration timeout;
    private volatile int port;

    public AgentLinkRegistry(TelemetryListener listener, Metrics metrics, Clock clock, Duration timeout) {
        this.listener = listener;
        this.metrics = metrics;
        this.clock = clock;
        this.timeout = timeout;
    }

    void setPort(int port) {
        this.port = port;
    }

    /** Only registered units are accepted (unknown codes are counted as rejected). */
    public void registerUnits(Collection<String> teamCodes) {
        teamCodes.forEach(code -> links.putIfAbsent(code, new Link(code)));
    }

    public Verdict accept(Heartbeat hb) {
        Link link = links.get(hb.teamCode());
        if (link == null) {
            return reject(Verdict.UNKNOWN_UNIT.name());
        }
        Instant now = clock.instant();
        if (Duration.between(hb.sentAt(), now).abs().compareTo(MAX_CLOCK_SKEW) > 0) {
            return reject(Verdict.STALE.name());
        }
        LinkStatus previous;
        synchronized (link) {
            if (hb.bootId() < link.bootId
                    || (hb.bootId() == link.bootId && hb.sequence() <= link.lastSequence)) {
                return reject(Verdict.REPLAYED.name());
            }
            if (hb.bootId() == link.bootId && link.lastSequence >= 0) {
                link.missed += hb.sequence() - link.lastSequence - 1;
            }
            link.bootId = hb.bootId();
            link.lastSequence = hb.sequence();
            link.received++;
            link.lastSeen = now;
            link.last = hb;
            previous = link.status;
            link.status = LinkStatus.ONLINE;
        }
        metrics.udpAccepted.increment();
        if (previous != LinkStatus.ONLINE) {
            listener.onLinkUp(hb.teamCode(), previous, now);
        }
        listener.onHeartbeat(hb, now);
        return Verdict.ACCEPTED;
    }

    /** Datagram refused before reaching the registry (bad signature, malformed...). */
    public void rejected(String reason) {
        reject(reason);
    }

    private Verdict reject(String reason) {
        metrics.udpRejected.increment();
        rejections.computeIfAbsent(reason, r -> new LongAdder()).increment();
        try {
            return Verdict.valueOf(reason);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Declares LOST every online unit silent for longer than the timeout. */
    public void supervise() {
        Instant now = clock.instant();
        for (Link link : links.values()) {
            Instant lastSeen = null;
            synchronized (link) {
                if (link.status == LinkStatus.ONLINE && Duration.between(link.lastSeen, now).compareTo(timeout) > 0) {
                    link.status = LinkStatus.LOST;
                    lastSeen = link.lastSeen;
                }
            }
            if (lastSeen != null) {
                listener.onLinkLost(link.teamCode, lastSeen, Duration.between(lastSeen, now));
            }
        }
    }

    public LinkStatus statusOf(String teamCode) {
        Link link = links.get(teamCode);
        if (link == null) {
            return LinkStatus.UNKNOWN;
        }
        synchronized (link) {
            return link.status;
        }
    }

    public Map<String, Long> rejectionsByReason() {
        Map<String, Long> result = new ConcurrentHashMap<>();
        rejections.forEach((reason, count) -> result.put(reason, count.sum()));
        return result;
    }

    @Override
    public List<AgentLinkDto> links() {
        List<AgentLinkDto> result = new ArrayList<>();
        for (Link link : links.values()) {
            synchronized (link) {
                Heartbeat hb = link.last;
                long expected = link.received + link.missed;
                result.add(new AgentLinkDto(link.teamCode, link.status, link.lastSeen, link.lastSequence,
                        link.received, link.missed, expected == 0 ? 0.0 : (double) link.missed / expected,
                        hb == null ? null : hb.status(),
                        hb == null ? null : new GeoPoint(hb.latitude(), hb.longitude()),
                        hb == null ? null : hb.batteryPercent(),
                        hb == null ? null : hb.speedKmh()));
            }
        }
        result.sort(Comparator.comparing(AgentLinkDto::teamCode));
        return result;
    }

    @Override
    public TelemetryStats stats() {
        int online = 0;
        int lost = 0;
        int unknown = 0;
        long missed = 0;
        for (Link link : links.values()) {
            synchronized (link) {
                switch (link.status) {
                    case ONLINE -> online++;
                    case LOST -> lost++;
                    case UNKNOWN -> unknown++;
                }
                missed += link.missed;
            }
        }
        return new TelemetryStats(port, timeout.toMillis(), metrics.udpAccepted.sum(), metrics.udpRejected.sum(),
                missed, online, lost, unknown);
    }
}
