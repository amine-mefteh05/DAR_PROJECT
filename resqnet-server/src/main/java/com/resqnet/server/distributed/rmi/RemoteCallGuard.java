package com.resqnet.server.distributed.rmi;

import com.resqnet.common.error.ResqnetException;
import com.resqnet.server.monitoring.Metrics;
import java.rmi.server.RemoteServer;
import java.rmi.server.ServerNotActiveException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Wraps every remote call: metrics, audit logging with the client host, and translation of unexpected
 * failures into an opaque INTERNAL error (stack traces and SQL details never leave the server).
 */
final class RemoteCallGuard {

    private static final Logger log = LoggerFactory.getLogger("com.resqnet.server.rmi");

    @FunctionalInterface
    interface Call<T> {
        T run() throws ResqnetException;
    }

    @FunctionalInterface
    interface VoidCall {
        void run() throws ResqnetException;
    }

    private final Metrics metrics;

    RemoteCallGuard(Metrics metrics) {
        this.metrics = metrics;
    }

    <T> T call(String operation, Call<T> body) throws ResqnetException {
        metrics.rmiCalls.increment();
        long start = System.nanoTime();
        try {
            T result = body.run();
            if (log.isDebugEnabled()) {
                log.debug("{} from {} served in {} ms", operation, clientHost(), (System.nanoTime() - start) / 1_000_000);
            }
            return result;
        } catch (ResqnetException e) {
            metrics.rmiRejected.increment();
            log.info("{} from {} rejected ({}): {}", operation, clientHost(), e.code(), e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            metrics.rmiErrors.increment();
            String reference = UUID.randomUUID().toString().substring(0, 8);
            log.error("{} from {} failed [ref {}]", operation, clientHost(), reference, e);
            throw new ResqnetException(ResqnetException.ErrorCode.INTERNAL,
                    "Internal server error (reference " + reference + ")");
        }
    }

    void run(String operation, VoidCall body) throws ResqnetException {
        call(operation, () -> {
            body.run();
            return null;
        });
    }

    private static String clientHost() {
        try {
            return RemoteServer.getClientHost();
        } catch (ServerNotActiveException e) {
            return "local";
        }
    }
}
