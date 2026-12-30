package dev.realmframework.guilds;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link InMemoryArchive}: save/find/delete/count/clear semantics, insertion-order preservation,
 * immutable snapshots, null handling and concurrent access.
 */
class InMemoryArchiveTest {

    private record Entry(String id, String value) {
    }

    private static final class EntryArchive extends InMemoryArchive<Entry, String> {

        @Override
        protected String idOf(Entry entry) {
            return entry.id();
        }
    }

    @Test
    void saveThenFindByIdReturnsTheStoredEntity() {
        EntryArchive archive = new EntryArchive();
        Entry entry = new Entry("a", "first");

        assertSame(entry, archive.save(entry), "save returns the stored entity");
        assertEquals(entry, archive.findById("a").orElseThrow());
        assertTrue(archive.findById("missing").isEmpty());
        assertTrue(archive.existsById("a"));
        assertFalse(archive.existsById("missing"));
    }

    @Test
    void findAllPreservesInsertionOrderAndOverwriteKeepsPosition() {
        EntryArchive archive = new EntryArchive();
        Entry first = new Entry("a", "first");
        Entry second = new Entry("b", "second");
        Entry third = new Entry("c", "third");
        archive.save(first);
        archive.save(second);
        archive.save(third);
        assertEquals(List.of(first, second, third), archive.findAll());

        Entry replacement = new Entry("b", "replacement");
        archive.save(replacement);

        assertEquals(3, archive.count());
        assertEquals(List.of(first, replacement, third), archive.findAll(),
                "overwriting an existing id replaces the value in place without changing order");
        assertEquals(replacement, archive.findById("b").orElseThrow());
    }

    @Test
    void deleteByIdReportsWhetherARecordWasRemoved() {
        EntryArchive archive = new EntryArchive();
        archive.save(new Entry("a", "first"));
        archive.save(new Entry("b", "second"));

        assertTrue(archive.deleteById("a"));
        assertFalse(archive.deleteById("a"), "deleting an absent id returns false");
        assertFalse(archive.existsById("a"));
        assertTrue(archive.findById("a").isEmpty());
        assertEquals(1, archive.count());
        assertEquals(List.of(new Entry("b", "second")), archive.findAll());
    }

    @Test
    void clearRemovesEveryRecord() {
        EntryArchive archive = new EntryArchive();
        archive.save(new Entry("a", "first"));
        archive.save(new Entry("b", "second"));

        archive.clear();

        assertEquals(0, archive.count());
        assertTrue(archive.findAll().isEmpty());
        assertFalse(archive.existsById("a"));
        assertFalse(archive.existsById("b"));

        archive.save(new Entry("c", "third"));
        assertEquals(1, archive.count(), "the archive remains usable after clear()");
    }

    @Test
    void findAllReturnsAnImmutableSnapshot() {
        EntryArchive archive = new EntryArchive();
        Entry first = new Entry("a", "first");
        archive.save(first);

        List<Entry> snapshot = archive.findAll();
        archive.save(new Entry("b", "second"));

        assertEquals(List.of(first), snapshot, "an existing snapshot is not affected by later saves");
        assertEquals(1, snapshot.size());
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.add(new Entry("c", "third")),
                "the returned snapshot must be immutable");
    }

    @Test
    void nullArgumentsAndNullIdsAreRejected() {
        EntryArchive archive = new EntryArchive();

        assertThrows(NullPointerException.class, () -> archive.save(null));
        assertThrows(NullPointerException.class, () -> archive.findById(null));
        assertThrows(NullPointerException.class, () -> archive.existsById(null));
        assertThrows(NullPointerException.class, () -> archive.deleteById(null));

        Entry noId = new Entry(null, "unidentified");
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> archive.save(noId));
        assertTrue(failure.getMessage().contains("idOf returned null"),
                "the diagnostic message should explain the null identifier");
        assertEquals(0, archive.count(), "a rejected save must not alter the archive");
    }

    @Test
    void concurrentSavesAndReadsAreSafe() throws Exception {
        EntryArchive archive = new EntryArchive();
        int threads = 8;
        int items = 100;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < items; i++) {
                int index = i;
                futures.add(executor.submit(() -> {
                    start.await();
                    Entry entry = new Entry("id-" + index, "value-" + index);
                    archive.save(entry);
                    archive.findById(entry.id());
                    archive.existsById(entry.id());
                    archive.findAll();
                    archive.count();
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS),
                    "the worker pool must shut down");
        }

        assertEquals(items, archive.count());
        List<Entry> all = archive.findAll();
        assertEquals(items, all.size());
        Set<String> ids = all.stream().map(Entry::id).collect(Collectors.toSet());
        for (int i = 0; i < items; i++) {
            assertTrue(ids.contains("id-" + i), "missing concurrent save id-" + i);
        }
    }
}
