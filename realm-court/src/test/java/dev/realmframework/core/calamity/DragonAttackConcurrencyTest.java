package dev.realmframework.core.calamity;

import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.calamities.DragonAttackInterceptor;
import dev.realmframework.calamities.TerminalInterception;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.Invocation;
import dev.realmframework.fixtures.treasury.TreasuryFixtureGuild;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Concurrent calls hand out per-method call indices atomically: every index in 0..N-1 is used
 * exactly once, so the number of dragon hits over N concurrent calls matches the sequential
 * decision sequence even though the order in which requests receive indices varies.
 */
class DragonAttackConcurrencyTest {

    private static final int CALLS = 2000;
    private static final int THREADS = 8;
    private static final long SEED = 42L;
    private static final double PROBABILITY = 0.5;

    @Test
    void concurrentCallsUseEveryIndexOnceAndProduceTheDeterministicHitCount() throws Exception {
        Method method = TreasuryFixtureGuild.class.getMethod("lookup", String.class);
        TreasuryFixtureGuild target = new TreasuryFixtureGuild();
        DragonAttackInterceptor interceptor = new DragonAttackInterceptor(
                SEED, PROBABILITY, TreasuryFixtureGuild.class, "Treasury Fixture Guild",
                TerminalInterception.INSTANCE);

        int perThread = CALLS / THREADS;
        assertEquals(CALLS, THREADS * perThread, "thread split must cover every call without truncation");

        AtomicInteger hits = new AtomicInteger();
        AtomicInteger unexpected = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < THREADS; t++) {
                futures.add(executor.submit(() -> {
                    for (int i = 0; i < perThread; i++) {
                        try {
                            interceptor.invoke(new Invocation(target, method, new Object[]{"king"}));
                        } catch (DragonAttackException e) {
                            hits.incrementAndGet();
                        } catch (Throwable other) {
                            unexpected.incrementAndGet();
                        }
                    }
                }));
            }
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS), "executor must terminate");

        assertEquals(0, unexpected.get(), "only DragonAttackException may be thrown");
        String signature = DragonAttack.signatureOf(method);
        int expected = 0;
        for (long i = 0; i < CALLS; i++) {
            if (DragonAttack.fires(SEED, signature, i, PROBABILITY)) {
                expected++;
            }
        }
        assertTrue(expected > 0 && expected < CALLS,
                "probability 0.5 over " + CALLS + " calls must produce both hits and misses");
        assertEquals(expected, hits.get(),
                "concurrent calls must use indices 0..N-1 exactly once and hit the same count");

        Field countersField = DragonAttackInterceptor.class.getDeclaredField("callCounters");
        countersField.setAccessible(true);
        @SuppressWarnings("unchecked")
        ConcurrentMap<String, AtomicLong> counters =
                (ConcurrentMap<String, AtomicLong>) countersField.get(interceptor);
        assertEquals(1, counters.size(), "only one method signature must have been counted");
        AtomicLong counter = counters.get(signature);
        assertNotNull(counter, "a call counter for " + signature + " must exist");
        assertEquals(CALLS, counter.get(), "exactly CALLS indices must have been handed out");
    }
}
