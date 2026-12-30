package dev.realmframework.guilds;

import dev.realmframework.core.Guild;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.Scope;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.Advisor;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RoyalCalendar} and {@link RoyalCalendarRegistrar}: deterministic scheduling through the
 * package-private {@code JobScheduler} seam, registration timing, job invocation, failure reporting
 * with {@code REALM-JOB-002}, validation with {@code REALM-JOB-001}, close semantics and the
 * default scheduler's real-time lifecycle.
 */
class RoyalCalendarTest {

    private record FixedRateJob(Runnable task, long initialDelayMillis, long periodMillis) {
    }

    private record FixedDelayJob(Runnable task, long initialDelayMillis, long delayMillis) {
    }

    private static final class FakeScheduler implements RoyalCalendar.JobScheduler {

        final List<FixedRateJob> fixedRate = new ArrayList<>();
        final List<FixedDelayJob> fixedDelay = new ArrayList<>();
        private int closeCount;

        @Override
        public void scheduleAtFixedRate(Runnable task, long initialDelayMillis, long periodMillis) {
            fixedRate.add(new FixedRateJob(task, initialDelayMillis, periodMillis));
        }

        @Override
        public void scheduleWithFixedDelay(Runnable task, long initialDelayMillis, long delayMillis) {
            fixedDelay.add(new FixedDelayJob(task, initialDelayMillis, delayMillis));
        }

        @Override
        public void close() {
            closeCount++;
        }

        int closeCount() {
            return closeCount;
        }
    }

    // --- Registration and scheduling ---

    @Guild
    public static class RateJobGuild {

        private int runs;

        @CalendarJob(fixedRateMillis = 100, initialDelayMillis = 25)
        private void chime() {
            runs++;
        }

        int runs() {
            return runs;
        }
    }

    @Guild
    public static class DefaultDelayJobGuild {

        private int runs;

        @CalendarJob(fixedDelayMillis = 50)
        void sweep() {
            runs++;
        }

        int runs() {
            return runs;
        }
    }

    @Guild
    public static class CustomDelayJobGuild {

        private int runs;

        @CalendarJob(fixedDelayMillis = 75, initialDelayMillis = 10)
        void mop() {
            runs++;
        }

        int runs() {
            return runs;
        }
    }

    @Test
    void registrarRecordsFixedRateJobAndSchedulesOnlyOnStart() {
        Diagnostics diagnostics = newDiagnostics();
        FakeScheduler scheduler = new FakeScheduler();
        RoyalCalendar calendar = new RoyalCalendar(diagnostics, scheduler);
        Container container = container(diagnostics, RateJobGuild.class);
        try {
            RoyalCalendarRegistrar.register(container, calendar);

            assertTrue(scheduler.fixedRate.isEmpty(), "jobs must stay pending until start()");
            assertTrue(scheduler.fixedDelay.isEmpty(), "fixed-rate jobs must not use fixed-delay scheduling");

            calendar.start();

            assertEquals(1, scheduler.fixedRate.size());
            assertTrue(scheduler.fixedDelay.isEmpty());
            FixedRateJob job = scheduler.fixedRate.get(0);
            assertEquals(25, job.initialDelayMillis());
            assertEquals(100, job.periodMillis());

            RateJobGuild guild = container.get(RateJobGuild.class);
            assertEquals(0, guild.runs());
            assertDoesNotThrow(job.task()::run);
            assertEquals(1, guild.runs(), "running the captured task must invoke the Guild method");

            calendar.start();
            assertEquals(1, scheduler.fixedRate.size(), "start() must schedule pending jobs only once");
        } finally {
            calendar.close();
            container.close();
        }
    }

    @Test
    void registrarRecordsFixedDelayJobsWithDefaultAndCustomInitialDelays() {
        Diagnostics diagnostics = newDiagnostics();
        FakeScheduler scheduler = new FakeScheduler();
        RoyalCalendar calendar = new RoyalCalendar(diagnostics, scheduler);
        Container container = container(diagnostics,
                DefaultDelayJobGuild.class, CustomDelayJobGuild.class);
        try {
            RoyalCalendarRegistrar.register(container, calendar);

            assertTrue(scheduler.fixedDelay.isEmpty(), "jobs must stay pending until start()");
            assertTrue(scheduler.fixedRate.isEmpty(), "fixed-delay jobs must not use fixed-rate scheduling");

            calendar.start();

            assertEquals(2, scheduler.fixedDelay.size());
            DefaultDelayJobGuild defaultGuild = container.get(DefaultDelayJobGuild.class);
            CustomDelayJobGuild customGuild = container.get(CustomDelayJobGuild.class);
            FixedDelayJob defaultJob = null;
            FixedDelayJob customJob = null;
            for (FixedDelayJob scheduled : scheduler.fixedDelay) {
                int beforeDefault = defaultGuild.runs();
                int beforeCustom = customGuild.runs();
                assertDoesNotThrow(scheduled.task()::run);
                if (defaultGuild.runs() > beforeDefault) {
                    defaultJob = scheduled;
                }
                if (customGuild.runs() > beforeCustom) {
                    customJob = scheduled;
                }
            }
            assertNotNull(defaultJob, "a captured task must invoke the default-delay Guild method");
            assertNotNull(customJob, "a captured task must invoke the custom-delay Guild method");
            assertEquals(0, defaultJob.initialDelayMillis(), "initialDelayMillis must default to 0");
            assertEquals(50, defaultJob.delayMillis());
            assertEquals(10, customJob.initialDelayMillis());
            assertEquals(75, customJob.delayMillis());
        } finally {
            calendar.close();
            container.close();
        }
    }

    // --- Failure isolation (REALM-JOB-002) ---

    @Guild
    public static class RuntimeFailingJobGuild {

        private int runs;

        @CalendarJob(fixedRateMillis = 10)
        void explode() {
            runs++;
            throw new IllegalStateException("job-boom");
        }

        int runs() {
            return runs;
        }
    }

    @Guild
    public static class ErrorFailingJobGuild {

        private int runs;

        @CalendarJob(fixedDelayMillis = 10)
        void explodeWithError() {
            runs++;
            throw new AssertionError("job-error");
        }

        int runs() {
            return runs;
        }
    }

    @Test
    void runtimeExceptionInJobIsReportedAndDoesNotStopLaterRuns() {
        Diagnostics diagnostics = newDiagnostics();
        FakeScheduler scheduler = new FakeScheduler();
        RoyalCalendar calendar = new RoyalCalendar(diagnostics, scheduler);
        Container container = container(diagnostics, RuntimeFailingJobGuild.class);
        try {
            RoyalCalendarRegistrar.register(container, calendar);
            calendar.start();
            assertEquals(1, scheduler.fixedRate.size());
            Runnable task = scheduler.fixedRate.get(0).task();
            RuntimeFailingJobGuild guild = container.get(RuntimeFailingJobGuild.class);

            assertDoesNotThrow(task::run, "a failing job must not throw out of the scheduled task");
            assertEquals(1, guild.runs());
            List<RealmDiagnostic> warnings = jobWarnings(diagnostics);
            assertEquals(1, warnings.size());
            assertEquals(Severity.WARN, warnings.get(0).severity());

            assertDoesNotThrow(task::run, "a later invocation must still run and stay isolated");
            assertEquals(2, guild.runs());
            assertEquals(2, jobWarnings(diagnostics).size());
        } finally {
            calendar.close();
            container.close();
        }
    }

    @Test
    void errorInJobIsReportedAndDoesNotStopLaterRuns() {
        Diagnostics diagnostics = newDiagnostics();
        FakeScheduler scheduler = new FakeScheduler();
        RoyalCalendar calendar = new RoyalCalendar(diagnostics, scheduler);
        Container container = container(diagnostics, ErrorFailingJobGuild.class);
        try {
            RoyalCalendarRegistrar.register(container, calendar);
            calendar.start();
            assertEquals(1, scheduler.fixedDelay.size());
            Runnable task = scheduler.fixedDelay.get(0).task();
            ErrorFailingJobGuild guild = container.get(ErrorFailingJobGuild.class);

            assertDoesNotThrow(task::run, "an Error thrown by a job must be caught by the wrapper");
            assertEquals(1, guild.runs());
            List<RealmDiagnostic> warnings = jobWarnings(diagnostics);
            assertEquals(1, warnings.size());
            assertEquals(Severity.WARN, warnings.get(0).severity());

            assertDoesNotThrow(task::run);
            assertEquals(2, guild.runs());
            assertEquals(2, jobWarnings(diagnostics).size());
        } finally {
            calendar.close();
            container.close();
        }
    }

    private static List<RealmDiagnostic> jobWarnings(Diagnostics diagnostics) {
        List<RealmDiagnostic> warnings = diagnostics.recorded().stream()
                .filter(diagnostic -> diagnostic.code().equals(DiagnosticCodes.JOB_FAILED))
                .toList();
        assertTrue(warnings.stream().allMatch(diagnostic -> diagnostic.severity() == Severity.WARN));
        return warnings;
    }

    // --- Validation (REALM-JOB-001) ---

    @Guild
    public static class BothIntervalsJobGuild {

        @CalendarJob(fixedRateMillis = 10, fixedDelayMillis = 10)
        void tick() {
        }
    }

    @Guild
    public static class NoIntervalJobGuild {

        @CalendarJob
        void tick() {
        }
    }

    @Guild
    public static class ZeroRateJobGuild {

        @CalendarJob(fixedRateMillis = 0)
        void tick() {
        }
    }

    @Guild
    public static class NegativeRateJobGuild {

        @CalendarJob(fixedRateMillis = -5)
        void tick() {
        }
    }

    @Guild
    public static class ZeroDelayJobGuild {

        @CalendarJob(fixedDelayMillis = 0)
        void tick() {
        }
    }

    @Guild
    public static class NegativeDelayJobGuild {

        @CalendarJob(fixedDelayMillis = -5)
        void tick() {
        }
    }

    @Guild
    public static class NegativeInitialDelayJobGuild {

        @CalendarJob(fixedRateMillis = 10, initialDelayMillis = -1)
        void tick() {
        }
    }

    @Guild
    public static class StaticJobGuild {

        @CalendarJob(fixedRateMillis = 10)
        static void tick() {
        }
    }

    @Guild
    public static class ParameterizedJobGuild {

        @CalendarJob(fixedRateMillis = 10)
        void tick(String argument) {
        }
    }

    @Guild
    public static class NonVoidJobGuild {

        @CalendarJob(fixedRateMillis = 10)
        String tick() {
            return "nope";
        }
    }

    @Guild(scope = Scope.PROTOTYPE)
    public static class PrototypeJobGuild {

        @CalendarJob(fixedRateMillis = 10)
        void tick() {
        }
    }

    @Test
    void bothFixedRateAndFixedDelayIsRejectedWithRealmJob001() {
        assertJobRejected(BothIntervalsJobGuild.class);
    }

    @Test
    void neitherFixedRateNorFixedDelayIsRejectedWithRealmJob001() {
        assertJobRejected(NoIntervalJobGuild.class);
    }

    @Test
    void zeroRateIsRejectedWithRealmJob001() {
        assertJobRejected(ZeroRateJobGuild.class);
    }

    @Test
    void negativeRateIsRejectedWithRealmJob001() {
        assertJobRejected(NegativeRateJobGuild.class);
    }

    @Test
    void zeroDelayIsRejectedWithRealmJob001() {
        assertJobRejected(ZeroDelayJobGuild.class);
    }

    @Test
    void negativeDelayIsRejectedWithRealmJob001() {
        assertJobRejected(NegativeDelayJobGuild.class);
    }

    @Test
    void negativeInitialDelayIsRejectedWithRealmJob001() {
        assertJobRejected(NegativeInitialDelayJobGuild.class);
    }

    @Test
    void staticJobIsRejectedWithRealmJob001() {
        assertJobRejected(StaticJobGuild.class);
    }

    @Test
    void jobWithParametersIsRejectedWithRealmJob001() {
        assertJobRejected(ParameterizedJobGuild.class);
    }

    @Test
    void nonVoidJobIsRejectedWithRealmJob001() {
        assertJobRejected(NonVoidJobGuild.class);
    }

    @Test
    void prototypeCalendarJobIsRejectedWithRealmJob001() {
        assertJobRejected(PrototypeJobGuild.class);
    }

    private static void assertJobRejected(Class<?> guildType) {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics, guildType);
        FakeScheduler scheduler = new FakeScheduler();
        RoyalCalendar calendar = new RoyalCalendar(diagnostics, scheduler);
        try {
            RealmDispute dispute = assertThrows(RealmDispute.class,
                    () -> RoyalCalendarRegistrar.register(container, calendar),
                    "job validation should reject " + guildType.getSimpleName());
            assertEquals(DiagnosticCodes.JOB_INVALID, dispute.diagnostic().code());
            assertEquals("REALM-JOB-001", dispute.diagnostic().code());
            assertEquals(Severity.ERROR, dispute.diagnostic().severity());
            assertTrue(scheduler.fixedRate.isEmpty());
            assertTrue(scheduler.fixedDelay.isEmpty());
        } finally {
            calendar.close();
            container.close();
        }
    }

    // --- Close semantics ---

    @Test
    void closeClosesSchedulerOnceAndPreventsStartFromScheduling() {
        Diagnostics diagnostics = newDiagnostics();
        FakeScheduler scheduler = new FakeScheduler();
        RoyalCalendar calendar = new RoyalCalendar(diagnostics, scheduler);
        Container container = container(diagnostics, RateJobGuild.class);
        try {
            RoyalCalendarRegistrar.register(container, calendar);

            calendar.close();
            assertEquals(1, scheduler.closeCount());
            calendar.close();
            assertEquals(1, scheduler.closeCount(), "close() must be idempotent");

            calendar.start();
            assertTrue(scheduler.fixedRate.isEmpty(), "a closed calendar must not schedule jobs");
            assertTrue(scheduler.fixedDelay.isEmpty(), "a closed calendar must not schedule jobs");
        } finally {
            calendar.close();
            container.close();
        }
    }

    @Test
    void closeNeverThrowsWhenSchedulerCloseFails() {
        Diagnostics diagnostics = newDiagnostics();
        RoyalCalendar.JobScheduler failing = new RoyalCalendar.JobScheduler() {

            @Override
            public void scheduleAtFixedRate(Runnable task, long initialDelayMillis, long periodMillis) {
            }

            @Override
            public void scheduleWithFixedDelay(Runnable task, long initialDelayMillis, long delayMillis) {
            }

            @Override
            public void close() {
                throw new IllegalStateException("scheduler-close-boom");
            }
        };
        RoyalCalendar calendar = new RoyalCalendar(diagnostics, failing);

        assertDoesNotThrow(calendar::close);
        assertDoesNotThrow(calendar::start, "start() after close() must be a no-op");
        assertDoesNotThrow(calendar::close, "close() remains idempotent after a failing scheduler close");
    }

    // --- Default scheduler lifecycle ---

    @Guild
    public static class TickJobGuild {

        private final AtomicInteger runs = new AtomicInteger();
        private final CountDownLatch twoRuns = new CountDownLatch(2);

        @CalendarJob(fixedRateMillis = 20)
        void tick() {
            runs.incrementAndGet();
            twoRuns.countDown();
        }

        int runs() {
            return runs.get();
        }

        boolean awaitTwoRuns(long timeout, TimeUnit unit) throws InterruptedException {
            return twoRuns.await(timeout, unit);
        }
    }

    @Test
    void defaultCalendarRunsFixedRateJobAndStopsCleanlyOnClose() throws Exception {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics, TickJobGuild.class);
        RoyalCalendar calendar = new RoyalCalendar(diagnostics);
        try {
            RoyalCalendarRegistrar.register(container, calendar);
            calendar.start();

            TickJobGuild guild = container.get(TickJobGuild.class);
            assertTrue(guild.awaitTwoRuns(5, TimeUnit.SECONDS),
                    "the fixed-rate job must run at least twice within 5 seconds");

            calendar.close();
            int runsAfterClose = guild.runs();
            Thread.sleep(100);
            assertEquals(runsAfterClose, guild.runs(),
                    "a closed calendar must not run further jobs");
            assertTrue(liveThreadsNamed("realm-calendar").isEmpty(),
                    "the realm-calendar thread must be stopped after close()");
        } finally {
            calendar.close();
            container.close();
        }
    }

    private static List<Thread> liveThreadsNamed(String name) {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(Thread::isAlive)
                .filter(thread -> thread.getName().equals(name))
                .toList();
    }

    private static Diagnostics newDiagnostics() {
        return new Diagnostics(new Advisor(), new PrintStream(OutputStream.nullOutputStream()));
    }

    private static Container container(Diagnostics diagnostics, Class<?>... guildTypes) {
        Container container = new Container(List.of(guildTypes), diagnostics,
                (beanClass, displayName) -> null);
        container.initialize();
        return container;
    }
}
