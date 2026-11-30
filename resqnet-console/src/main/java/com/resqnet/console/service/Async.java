package com.resqnet.console.service;

import com.resqnet.common.error.ResqnetException;
import java.rmi.ConnectException;
import java.rmi.ConnectIOException;
import java.rmi.RemoteException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import javafx.application.Platform;

/**
 * Remote calls never run on the JavaFX application thread: they execute on a small pool and their
 * results are delivered back on the FX thread, so the interface stays responsive during network calls.
 */
public final class Async {

    private static final AtomicInteger COUNTER = new AtomicInteger();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "remote-call-" + COUNTER.incrementAndGet());
        t.setDaemon(true);
        return t;
    });

    private Async() {
    }

    @FunctionalInterface
    public interface RemoteCall<T> {
        T call() throws Exception;
    }

    public static <T> CompletableFuture<T> call(RemoteCall<T> call) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return call.call();
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, POOL);
    }

    /** Runs the call and hands the result (or a user-friendly error) to the FX thread. */
    public static <T> void run(RemoteCall<T> call, Consumer<T> onSuccess, Consumer<String> onError) {
        call(call).whenComplete((result, error) -> Platform.runLater(() -> {
            if (error == null) {
                onSuccess.accept(result);
            } else {
                onError.accept(describe(error));
            }
        }));
    }

    /** Translates distributed failures into messages an operator can act upon. */
    public static String describe(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        if (cause instanceof ResqnetException e) {
            return e.getMessage();
        }
        if (cause instanceof ConnectException || cause instanceof ConnectIOException) {
            return "Coordination server unreachable (RMI connection refused)";
        }
        if (cause instanceof RemoteException) {
            return "Remote call failed: " + (cause.getCause() != null ? cause.getCause().getMessage() : cause.getMessage());
        }
        if (cause instanceof javax.naming.NamingException) {
            return "Service lookup failed (JNDI): " + cause.getMessage();
        }
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    public static boolean isConnectivityProblem(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        return cause instanceof RemoteException || cause instanceof javax.naming.NamingException;
    }
}
