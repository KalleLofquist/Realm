package dev.realmframework.guard;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RealmMetrics}: counting by method, final status and stable route label; thread-safe
 * recording; immutable snapshots; and the calamity summary computed from the realm ledger.
 */
class RealmMetricsTest {

    // --- Request counting ---

    @Test
    void recordsTotalByMethodStatusAndRouteLabel() {
        RealmMetrics metrics = new RealmMetrics(new StubLedger());

        metrics.record("GET", "GET /treasury/{id}", 200);
        metrics.record("GET", "GET /treasury/{id}", 200);
        metrics.record("POST", "POST /treasury/transfer", 200);
        metrics.record("GET", RealmMetrics.UNMATCHED_ROUTE, 404);
        metrics.record("DELETE", RealmMetrics.UNMATCHED_ROUTE, 405);

        RealmMetrics.Snapshot snapshot = metrics.snapshot();
        RealmMetrics.RequestMetrics requests = snapshot.requests();
        assertEquals(5, requests.total());
        assertEquals(Map.of("GET", 3L, "POST", 1L, "DELETE", 1L), requests.byMethod());
        assertEquals(Map.of("200", 3L, "404", 1L, "405", 1L), requests.byStatus());
        assertEquals(Map.of(
                "GET /treasury/{id}", 2L,
                "POST /treasury/transfer", 1L,
                RealmMetrics.UNMATCHED_ROUTE, 2L), requests.byRoute());
    }

    @Test
    void stableUnmatchedLabelIsDocumented() {
        assertEquals("UNMATCHED", RealmMetrics.UNMATCHED_ROUTE);
    }

    @Test
    void normalisesMethodKeysAndRouteLabels() {
        RealmMetrics metrics = new RealmMetrics(new StubLedger());

        metrics.record("get", "GET /items/{id}", 200);
        metrics.record("post", null, 201);
        metrics.record("  put  ", "   ", 200);
        metrics.record(null, "GET /items/{id}", 200);
        metrics.record("  ", "", 400);

        RealmMetrics.RequestMetrics requests = metrics.snapshot().requests();
        assertEquals(5, requests.total());
        assertEquals(Map.of("GET", 1L, "POST", 1L, "PUT", 1L, "UNKNOWN", 2L), requests.byMethod());
        assertEquals(Map.of("200", 3L, "201", 1L, "400", 1L), requests.byStatus());
        assertEquals(Map.of("GET /items/{id}", 2L, RealmMetrics.UNMATCHED_ROUTE, 3L),
                requests.byRoute());
    }

    // --- Snapshots ---

    @Test
    void snapshotIsImmutableAndIndependentOfLaterRecords() {
        RealmMetrics metrics = new RealmMetrics(new StubLedger());
        metrics.record("GET", "GET /items/{id}", 200);

        RealmMetrics.Snapshot first = metrics.snapshot();
        metrics.record("GET", "GET /items/{id}", 200);
        metrics.record("POST", "POST /items", 200);

        assertEquals(1, first.requests().total(), "a snapshot must not observe later records");
        assertEquals(Map.of("GET /items/{id}", 1L), first.requests().byRoute());
        assertEquals(3, metrics.snapshot().requests().total());

        assertThrows(UnsupportedOperationException.class,
                () -> first.requests().byMethod().put("PATCH", 1L));
        assertThrows(UnsupportedOperationException.class,
                () -> first.requests().byStatus().put("500", 1L));
        assertThrows(UnsupportedOperationException.class,
                () -> first.requests().byRoute().put("GET /other", 1L));
        assertThrows(UnsupportedOperationException.class,
                () -> first.calamities().byCalamity().put("PLAGUE", 1L));
        assertThrows(UnsupportedOperationException.class,
                () -> first.calamities().byOutcome().put("TRIGGERED", 1L));
    }

    @Test
    void emptyMetricsHaveZeroCountsAndEmptyMaps() {
        RealmMetrics metrics = new RealmMetrics(new StubLedger());

        RealmMetrics.Snapshot snapshot = metrics.snapshot();
        assertEquals(0, snapshot.requests().total());
        assertTrue(snapshot.requests().byMethod().isEmpty());
        assertTrue(snapshot.requests().byStatus().isEmpty());
        assertTrue(snapshot.requests().byRoute().isEmpty());
        assertEquals(0, snapshot.calamities().entries());
        assertEquals(0, snapshot.calamities().overflow());
        assertTrue(snapshot.calamities().byCalamity().isEmpty());
        assertTrue(snapshot.calamities().byOutcome().isEmpty());
    }

    // --- Calamity summary ---

    @Test
    void calamitySummaryCountsEntriesByCalamityAndOutcomeAndReportsOverflow() {
        StubLedger ledger = new StubLedger(List.of(
                entry(Calamity.DRAGON_ATTACK, CalamityLedger.Outcome.TRIGGERED),
                entry(Calamity.DRAGON_ATTACK, CalamityLedger.Outcome.NOT_TRIGGERED),
                entry(Calamity.PLAGUE, CalamityLedger.Outcome.DELAYED)), 4L);
        RealmMetrics metrics = new RealmMetrics(ledger);

        RealmMetrics.CalamityMetrics calamities = metrics.snapshot().calamities();

        assertEquals(3, calamities.entries());
        assertEquals(4, calamities.overflow());
        assertEquals(Map.of("DRAGON_ATTACK", 2L, "PLAGUE", 1L), calamities.byCalamity());
        assertEquals(Map.of("TRIGGERED", 1L, "NOT_TRIGGERED", 1L, "DELAYED", 1L),
                calamities.byOutcome());
    }

    @Test
    void calamitySummaryFollowsLaterLedgerChanges() {
        StubLedger ledger = new StubLedger();
        RealmMetrics metrics = new RealmMetrics(ledger);

        assertTrue(metrics.snapshot().calamities().byCalamity().isEmpty());

        ledger.add(entry(Calamity.FAMINE, CalamityLedger.Outcome.REFUSED));
        RealmMetrics.CalamityMetrics calamities = metrics.snapshot().calamities();

        assertEquals(1, calamities.entries());
        assertEquals(Map.of("FAMINE", 1L), calamities.byCalamity());
        assertEquals(Map.of("REFUSED", 1L), calamities.byOutcome());
    }

    // --- Thread safety ---

    @Test
    void concurrentRecordingCountsEveryRequestExactlyOnce() throws Exception {
        RealmMetrics metrics = new RealmMetrics(new StubLedger());
        int threads = 8;
        int perThread = 250;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int thread = 0; thread < threads; thread++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < perThread; i++) {
                        if (i % 2 == 0) {
                            metrics.record("GET", "GET /item/{id}", 200);
                        } else {
                            metrics.record("POST", "POST /item", 201);
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        long half = (long) threads * perThread / 2;
        RealmMetrics.RequestMetrics requests = metrics.snapshot().requests();
        assertEquals((long) threads * perThread, requests.total());
        assertEquals(Map.of("GET", half, "POST", half), requests.byMethod());
        assertEquals(Map.of("200", half, "201", half), requests.byStatus());
        assertEquals(Map.of("GET /item/{id}", half, "POST /item", half), requests.byRoute());
    }

    // --- helpers ---

    private static CalamityLedger.Entry entry(Calamity calamity, CalamityLedger.Outcome outcome) {
        return new CalamityLedger.Entry(
                Instant.EPOCH, 42L, calamity, "Treasury Guild", "sig", 0L,
                0.5, 1.0, 0.25, outcome, "detail");
    }

    private static final class StubLedger implements CalamityLedger {

        private final List<Entry> entries = new ArrayList<>();
        private final long overflow;

        StubLedger() {
            this(List.of(), 0L);
        }

        StubLedger(List<Entry> entries, long overflow) {
            this.entries.addAll(entries);
            this.overflow = overflow;
        }

        void add(Entry entry) {
            entries.add(entry);
        }

        @Override
        public List<Entry> entries() {
            return List.copyOf(entries);
        }

        @Override
        public int count() {
            return entries.size();
        }

        @Override
        public int capacity() {
            return 100;
        }

        @Override
        public long overflowCount() {
            return overflow;
        }

        @Override
        public void clear() {
            entries.clear();
        }
    }
}
