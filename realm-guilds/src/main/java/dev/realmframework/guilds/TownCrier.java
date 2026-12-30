package dev.realmframework.guilds;

import dev.realmframework.core.calamity.DisplayNames;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.RealmDispute;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The Town Crier: the realm's event bus. Guilds hear proclamations through
 * {@link OnProclamation} methods registered by {@link TownCrierRegistrar}; any Guild or framework
 * component may announce an event.
 *
 * <p>{@link #proclaim(Object)} delivers synchronously on the caller's thread and stops at the first
 * failing listener. {@link #proclaimAsync(Object)} delivers on a virtual thread, attempts every
 * matching listener in order, reports each failure as a {@code REALM-EVT-002} warning and completes
 * the returned future exceptionally with the first failure (if any).
 *
 * <p>Listeners are registered at boot and the roll is sealed with {@link #freeze()}, so proclamations
 * are safe to announce from multiple threads. The Town Crier is a framework-provided bean created
 * and closed by the realm; after {@link #close()} proclamations throw {@link IllegalStateException}.
 */
public final class TownCrier {

    private final Diagnostics diagnostics;
    private final ExecutorService asyncExecutor;
    private final Object listenerLock = new Object();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile List<Listener> listeners = List.of();
    private boolean frozen;

    /**
     * Creates a Town Crier with a virtual-thread executor for asynchronous proclamations.
     */
    public TownCrier(Diagnostics diagnostics) {
        this(diagnostics, Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("realm-crier-", 0).factory()));
    }

    /**
     * Creates a Town Crier with a supplied executor for asynchronous proclamations.
     */
    TownCrier(Diagnostics diagnostics, ExecutorService asyncExecutor) {
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.asyncExecutor = Objects.requireNonNull(asyncExecutor, "asyncExecutor");
    }

    /**
     * Registers a listener for events assignable to {@code eventType}. Called during boot before
     * {@link #freeze()}; the listener roll cannot be extended once sealed.
     */
    void addListener(Object target, Method method, Class<?> eventType, Class<?> beanType) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(beanType, "beanType");
        try {
            method.setAccessible(true);
        } catch (RuntimeException e) {
            throw new dev.realmframework.core.RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.EVT_INVALID_LISTENER,
                    Severity.ERROR,
                    "Cannot make @OnProclamation method " + method.getDeclaringClass().getName()
                            + "#" + method.getName() + "() accessible: " + e,
                    "The Town Crier cannot reach the Guild's proclamation rite.",
                    "Ensure the method is accessible or move it to a public class."));
        }
        Listener listener = new Listener(beanType.getName(), target, method, eventType,
                DisplayNames.of(beanType));
        synchronized (listenerLock) {
            if (frozen) {
                throw new IllegalStateException("The Town Crier's roll of listeners has been sealed");
            }
            List<Listener> updated = new ArrayList<>(listeners);
            updated.add(listener);
            listeners = List.copyOf(updated);
        }
    }

    /**
     * Seals the listener roll, sorting listeners deterministically by bean class name, then method
     * name, then event parameter type name. Idempotent.
     */
    void freeze() {
        synchronized (listenerLock) {
            if (frozen) {
                return;
            }
            List<Listener> sorted = new ArrayList<>(listeners);
            sorted.sort(Comparator.comparing(Listener::beanClassName)
                    .thenComparing(listener -> listener.method().getName())
                    .thenComparing(listener -> listener.eventType().getName()));
            listeners = List.copyOf(sorted);
            frozen = true;
        }
    }

    /**
     * Announces {@code event} synchronously on the calling thread, delivering to every listener
     * whose event type accepts it in deterministic order. Stops at the first failing listener and
     * propagates its failure: {@link RuntimeException} and {@link Error} are rethrown directly,
     * any other ({@code checked}) throwable is wrapped in a {@link RuntimeException}.
     *
     * @throws NullPointerException  if {@code event} is {@code null}
     * @throws IllegalStateException if the Town Crier has been closed
     */
    public void proclaim(Object event) {
        Objects.requireNonNull(event, "event");
        ensureOpen();
        for (Listener listener : listeners) {
            if (!listener.matches(event)) {
                continue;
            }
            try {
                listener.invoke(event);
            } catch (Throwable failure) {
                throwOrWrap(listener, event, failure);
            }
        }
    }

    /**
     * Announces {@code event} asynchronously on the Town Crier's executor. The task attempts every
     * matching listener in order; each failure is reported as a {@code REALM-EVT-002} warning and
     * delivery continues. The returned future completes exceptionally with the first failure (if
     * any), wrapping checked throwables in a {@link RuntimeException}.
     *
     * @throws NullPointerException  if {@code event} is {@code null}
     * @throws IllegalStateException if the Town Crier has been closed
     */
    public CompletableFuture<Void> proclaimAsync(Object event) {
        Objects.requireNonNull(event, "event");
        ensureOpen();
        List<Listener> snapshot = listeners;
        try {
            return CompletableFuture.runAsync(() -> deliverAsync(event, snapshot), asyncExecutor);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // Executor was shut down in a concurrent close() — translate to documented contract.
            throw new IllegalStateException("The Town Crier has been closed", e);
        }
    }

    /**
     * Closes the Town Crier: no further proclamations are accepted and the async executor is shut
     * down (waiting up to five seconds for in-flight proclamations before interrupting them).
     * Idempotent; never throws.
     */
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            asyncExecutor.shutdown();
            try {
                if (!asyncExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                    asyncExecutor.shutdownNow();
                }
            } catch (InterruptedException e) {
                asyncExecutor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        } catch (RuntimeException ignored) {
            // Closing must never throw.
        }
    }

    private void deliverAsync(Object event, List<Listener> snapshot) {
        Listener failedListener = null;
        Throwable firstFailure = null;
        for (Listener listener : snapshot) {
            if (!listener.matches(event)) {
                continue;
            }
            try {
                listener.invoke(event);
            } catch (Throwable failure) {
                emitListenerFailed(listener, event, failure);
                if (firstFailure == null) {
                    failedListener = listener;
                    firstFailure = failure;
                }
            }
        }
        if (firstFailure != null) {
            throwOrWrap(failedListener, event, firstFailure);
        }
    }

    private void ensureOpen() {
        if (closed.get()) {
            throw new IllegalStateException("The Town Crier has been closed");
        }
    }

    private void emitListenerFailed(Listener listener, Object event, Throwable cause) {
        try {
            diagnostics.emit(new RealmDiagnostic(
                    DiagnosticCodes.EVT_LISTENER_FAILED,
                    Severity.WARN,
                    "Proclamation listener " + listener.describe() + " on Guild "
                            + listener.beanClassName() + " threw " + cause + " while hearing "
                            + event.getClass().getName() + ".",
                    "The Guild of " + listener.displayName()
                            + " stumbled while hearing the Town Crier's proclamation of "
                            + event.getClass().getSimpleName()
                            + "; the proclamation was still carried to the remaining Guilds.",
                    "Inspect " + listener.describe() + " on " + listener.beanClassName()
                            + " and the underlying cause; the remaining listeners were still notified."));
        } catch (Throwable ignored) {
            // A failing diagnostic stream must not stop delivery to the remaining listeners.
        }
    }

    private static void throwOrWrap(Listener listener, Object event, Throwable failure) {
        if (failure instanceof Error error) {
            throw error;
        }
        if (failure instanceof RuntimeException runtime) {
            throw runtime;
        }
        throw new RuntimeException("Proclamation listener " + listener.describe()
                + " failed while hearing " + event.getClass().getName() + ": " + failure, failure);
    }

    /**
     * A registered proclamation listener. Package-private so the registrar and tests in this
     * package can inspect it.
     */
    record Listener(String beanClassName, Object target, Method method, Class<?> eventType,
                    String displayName) {

        boolean matches(Object event) {
            return eventType.isInstance(event);
        }

        void invoke(Object event) throws Throwable {
            try {
                method.invoke(target, event);
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause();
                throw cause == null ? e : cause;
            }
        }

        String describe() {
            return method.getDeclaringClass().getName() + "#" + method.getName()
                    + "(" + eventType.getName() + ")";
        }
    }
}
