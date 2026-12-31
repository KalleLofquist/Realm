package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoundedCalamityLedgerTest {

    @Test
    void defaultsToTenThousandCapacity() {
        BoundedCalamityLedger ledger = new BoundedCalamityLedger();
        assertEquals(10_000, ledger.capacity());
        assertEquals(0, ledger.count());
        assertEquals(0L, ledger.overflowCount());
        assertTrue(ledger.entries().isEmpty());
    }

    @Test
    void rejectsNonPositiveCapacity() {
        assertThrows(IllegalArgumentException.class, () -> new BoundedCalamityLedger(0));
        assertThrows(IllegalArgumentException.class, () -> new BoundedCalamityLedger(-1));
    }

    @Test
    void recordsEntriesInOrderUntilCapacity() {
        BoundedCalamityLedger ledger = new BoundedCalamityLedger(3);
        ledger.record(entry(1));
        ledger.record(entry(2));
        ledger.record(entry(3));

        assertEquals(3, ledger.count());
        assertEquals(0L, ledger.overflowCount());
        assertEquals(List.of(1L, 2L, 3L),
                ledger.entries().stream().map(CalamityLedger.Entry::callIndex).toList());
        assertEquals(3, ledger.capacity());
    }

    @Test
    void dropsOldestEntriesFifoAndCountsOverflow() {
        BoundedCalamityLedger ledger = new BoundedCalamityLedger(3);
        for (int i = 1; i <= 5; i++) {
            ledger.record(entry(i));
        }

        assertEquals(3, ledger.count());
        assertEquals(2L, ledger.overflowCount());
        assertEquals(List.of(3L, 4L, 5L),
                ledger.entries().stream().map(CalamityLedger.Entry::callIndex).toList());
    }

    @Test
    void entriesSnapshotIsImmutableAndUnaffectedByLaterRecords() {
        BoundedCalamityLedger ledger = new BoundedCalamityLedger(5);
        ledger.record(entry(1));
        ledger.record(entry(2));

        List<CalamityLedger.Entry> snapshot = ledger.entries();
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add(entry(3)));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.remove(0));

        ledger.record(entry(3));
        assertEquals(2, snapshot.size(), "snapshot must not change when the ledger grows");
        assertEquals(3, ledger.entries().size());
    }

    @Test
    void clearRemovesEntriesAndResetsOverflow() {
        BoundedCalamityLedger ledger = new BoundedCalamityLedger(2);
        ledger.record(entry(1));
        ledger.record(entry(2));
        ledger.record(entry(3));
        assertEquals(1L, ledger.overflowCount());

        ledger.clear();

        assertEquals(0, ledger.count());
        assertEquals(0L, ledger.overflowCount());
        assertTrue(ledger.entries().isEmpty());
        assertEquals(2, ledger.capacity());

        ledger.record(entry(4));
        assertEquals(1, ledger.count());
        assertEquals(0L, ledger.overflowCount());
        assertEquals(List.of(4L),
                ledger.entries().stream().map(CalamityLedger.Entry::callIndex).toList());
    }

    @Test
    void rejectsNullEntry() {
        BoundedCalamityLedger ledger = new BoundedCalamityLedger(10);
        assertThrows(NullPointerException.class, () -> ledger.record(null));
    }

    @Test
    void concurrentAppendsWithinCapacityAreAllRetained() throws Exception {
        int threads = 8;
        int perThread = 2_000;
        int total = threads * perThread;
        BoundedCalamityLedger ledger = new BoundedCalamityLedger(total);

        runConcurrently(threads, perThread, index -> ledger.record(entry(index)));

        assertEquals(total, ledger.count());
        assertEquals(0L, ledger.overflowCount());
        assertEquals(total, ledger.entries().size());
    }

    @Test
    void concurrentAppendsBeyondCapacityKeepCapacityAndCountOverflow() throws Exception {
        int threads = 8;
        int perThread = 1_000;
        int capacity = 500;
        int total = threads * perThread;
        BoundedCalamityLedger ledger = new BoundedCalamityLedger(capacity);

        runConcurrently(threads, perThread, index -> ledger.record(entry(index)));

        assertEquals(capacity, ledger.count());
        assertEquals(total - capacity, ledger.overflowCount());
        assertEquals(capacity, ledger.entries().size());
    }

    private interface Recorder {
        void record(int index);
    }

    private static void runConcurrently(int threads, int perThread, Recorder recorder) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < threads; t++) {
                futures.add(executor.submit(() -> {
                    try {
                        start.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                    for (int i = 0; i < perThread; i++) {
                        recorder.record(Thread.currentThread().hashCode() + i);
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS), "executor must terminate");
    }

    private static CalamityLedger.Entry entry(int index) {
        return new CalamityLedger.Entry(
                Instant.ofEpochSecond(index),
                42L,
                Calamity.DRAGON_ATTACK,
                "Treasury Guild",
                "dev.realmframework.TreasuryGuild#lookup(java.lang.String)",
                index,
                0.5,
                1.0,
                0.25,
                CalamityLedger.Outcome.NOT_TRIGGERED,
                "entry " + index);
    }
}
