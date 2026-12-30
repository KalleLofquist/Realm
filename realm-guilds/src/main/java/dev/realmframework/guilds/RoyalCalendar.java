package dev.realmframework.guilds;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.calamity.DisplayNames;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The Royal Calendar: the realm's scheduler for {@link CalendarJob} methods. Jobs are registered
 * at boot by {@link RoyalCalendarRegistrar}, started when the realm starts the calendar with
 * {@link #start()}, and stopped when the realm closes the calendar with {@link #close()}.
 *
 * <p>Each job run is isolated: a job that throws is reported as a {@code REALM-JOB-002} warning and
 * never cancels its schedule. The Royal Calendar is a framework-provided bean created and closed by
 * the realm.
 */
public final class RoyalCalendar {

    /**
     * Scheduling seam: the default implementation wraps a single-threaded scheduled executor;
     * tests may supply a deterministic implementation.
     */
    interface JobScheduler {

        void scheduleAtFixedRate(Runnable task, long initialDelayMillis, long periodMillis);

        void scheduleWithFixedDelay(Runnable task, long initialDelayMillis, long delayMillis);

        void close();
    }

    private record Job(Class<?> beanType, Object target, Method method, long fixedRateMillis,
                       long fixedDelayMillis, long initialDelayMillis) {
    }

    private final Diagnostics diagnostics;
    private final JobScheduler scheduler;
    private final Object lock = new Object();
    private final List<Job> pending = new ArrayList<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private boolean started;

    /**
     * Creates a Royal Calendar backed by a single daemon scheduler thread named
     * {@code realm-calendar}.
     */
    public RoyalCalendar(Diagnostics diagnostics) {
        this(diagnostics, new DefaultJobScheduler());
    }

    /**
     * Creates a Royal Calendar with a supplied scheduler, for deterministic tests.
     */
    RoyalCalendar(Diagnostics diagnostics, JobScheduler scheduler) {
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
    }

    /**
     * Adds a job to the pending roll. Jobs are scheduled when {@link #start()} is called.
     */
    void addJob(Class<?> beanType, Object target, Method method, long fixedRateMillis,
                long fixedDelayMillis, long initialDelayMillis) {
        Objects.requireNonNull(beanType, "beanType");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(method, "method");
        try {
            method.setAccessible(true);
        } catch (RuntimeException e) {
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.JOB_INVALID,
                    Severity.ERROR,
                    "Cannot make @CalendarJob method " + method.getDeclaringClass().getName()
                            + "#" + method.getName() + "() accessible: " + e,
                    "The Royal Calendar cannot ring the bell for this Guild's job.",
                    "Ensure the method is accessible or move it to a public class."));
        }
        synchronized (lock) {
            if (closed.get()) {
                throw new IllegalStateException("The Royal Calendar has been closed");
            }
            if (started) {
                throw new IllegalStateException(
                        "The Royal Calendar has already started; jobs must be registered before start()");
            }
            pending.add(new Job(beanType, target, method, fixedRateMillis, fixedDelayMillis,
                    initialDelayMillis));
        }
    }

    /**
     * Schedules every pending job exactly once. Idempotent: once started, further calls are
     * no-ops, and a closed calendar ignores {@code start()}. Sets {@code started} only after all
     * jobs are submitted so a failure leaves the calendar in a consistently un-started state.
     */
    public void start() {
        synchronized (lock) {
            if (started || closed.get()) {
                return;
            }
            for (Job job : pending) {
                schedule(job);
            }
            started = true;
            pending.clear();
        }
    }

    /**
     * Closes the Royal Calendar: pending jobs are never scheduled, the scheduler is shut down
     * immediately and no further runs occur. Idempotent; never throws.
     */
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        synchronized (lock) {
            pending.clear();
        }
        try {
            scheduler.close();
        } catch (RuntimeException ignored) {
            // Closing must never throw.
        }
    }

    private void schedule(Job job) {
        Runnable task = () -> invokeJob(job);
        if (job.fixedRateMillis() > 0) {
            scheduler.scheduleAtFixedRate(task, job.initialDelayMillis(), job.fixedRateMillis());
        } else {
            scheduler.scheduleWithFixedDelay(task, job.initialDelayMillis(), job.fixedDelayMillis());
        }
    }

    private void invokeJob(Job job) {
        try {
            job.method().invoke(job.target());
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            reportJobFailed(job, cause);
        } catch (Throwable failure) {
            reportJobFailed(job, failure);
        }
    }

    private void reportJobFailed(Job job, Throwable cause) {
        String target = GuildMethodScan.describe(job.method());
        try {
            diagnostics.emit(new RealmDiagnostic(
                    DiagnosticCodes.JOB_FAILED,
                    Severity.WARN,
                    "Calendar job " + target + " on Guild " + job.beanType().getName()
                            + " threw " + cause + "; the schedule continues.",
                    "The Royal Calendar rang the bell for " + DisplayNames.of(job.beanType())
                            + ", but the task failed; the calendar keeps its schedule.",
                    "Inspect " + target + " on " + job.beanType().getSimpleName()
                            + " and the underlying cause; the job remains scheduled."));
        } catch (Throwable ignored) {
            // A failing diagnostic stream must not cancel the job's schedule.
        }
    }

    private static final class DefaultJobScheduler implements JobScheduler {

        private final ScheduledExecutorService executor;
        private final AtomicBoolean closed = new AtomicBoolean();

        DefaultJobScheduler() {
            this.executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "realm-calendar");
                thread.setDaemon(true);
                return thread;
            });
        }

        @Override
        public void scheduleAtFixedRate(Runnable task, long initialDelayMillis, long periodMillis) {
            executor.scheduleAtFixedRate(task, initialDelayMillis, periodMillis, TimeUnit.MILLISECONDS);
        }

        @Override
        public void scheduleWithFixedDelay(Runnable task, long initialDelayMillis, long delayMillis) {
            executor.scheduleWithFixedDelay(task, initialDelayMillis, delayMillis, TimeUnit.MILLISECONDS);
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            executor.shutdownNow();
            try {
                executor.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
