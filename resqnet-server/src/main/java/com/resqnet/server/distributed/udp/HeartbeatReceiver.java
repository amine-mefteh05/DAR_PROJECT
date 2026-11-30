package com.resqnet.server.distributed.udp;

import com.resqnet.common.telemetry.Heartbeat;
import com.resqnet.common.telemetry.HeartbeatCodec;
import com.resqnet.common.telemetry.TelemetryException;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * UDP endpoint receiving field-unit heartbeats. One thread receives and authenticates datagrams;
 * a scheduled supervisor detects units that went silent.
 */
public final class HeartbeatReceiver implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(HeartbeatReceiver.class);

    private final DatagramSocket socket;
    private final HeartbeatCodec codec;
    private final AgentLinkRegistry registry;
    private final Thread receiverThread;
    private final ScheduledExecutorService supervisor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "udp-link-supervisor");
        t.setDaemon(true);
        return t;
    });

    public HeartbeatReceiver(int port, HeartbeatCodec codec, AgentLinkRegistry registry) throws SocketException {
        this.socket = new DatagramSocket(null);
        this.socket.setReuseAddress(true);
        this.socket.setReceiveBufferSize(256 * 1024);
        this.socket.bind(new InetSocketAddress(port));
        this.codec = codec;
        this.registry = registry;
        this.registry.setPort(socket.getLocalPort());
        this.receiverThread = new Thread(this::receiveLoop, "udp-heartbeat-receiver");
        this.receiverThread.setDaemon(true);
    }

    public int port() {
        return socket.getLocalPort();
    }

    public boolean isRunning() {
        return receiverThread.isAlive() && !socket.isClosed();
    }

    public void start(Duration supervisionPeriod) {
        receiverThread.start();
        supervisor.scheduleAtFixedRate(registry::supervise, supervisionPeriod.toMillis(),
                supervisionPeriod.toMillis(), TimeUnit.MILLISECONDS);
        log.info("Listening for UDP heartbeats on port {}", port());
    }

    private void receiveLoop() {
        // One extra byte so that oversized datagrams are detected instead of silently truncated.
        byte[] buffer = new byte[HeartbeatCodec.MAX_DATAGRAM_BYTES + 1];
        while (!socket.isClosed()) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
            } catch (SocketException e) {
                if (socket.isClosed()) {
                    break;
                }
                log.warn("UDP receive failed: {}", e.getMessage());
                continue;
            } catch (IOException e) {
                log.warn("UDP receive failed: {}", e.getMessage());
                continue;
            }
            try {
                Heartbeat heartbeat = codec.decode(packet.getData(), packet.getOffset(), packet.getLength());
                AgentLinkRegistry.Verdict verdict = registry.accept(heartbeat);
                if (verdict != AgentLinkRegistry.Verdict.ACCEPTED) {
                    log.debug("Heartbeat from {} rejected: {}", heartbeat.teamCode(), verdict);
                }
            } catch (TelemetryException e) {
                registry.rejected(e.reason().name());
                log.debug("Datagram from {} rejected: {}", packet.getSocketAddress(), e.getMessage());
            } catch (RuntimeException e) {
                log.warn("Unexpected error while processing a heartbeat", e);
            }
        }
    }

    @Override
    public void close() {
        supervisor.shutdownNow();
        socket.close();
    }
}
