package dev.realmframework.calamities;

import dev.realmframework.core.CalamityLedger;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;

/**
 * Thread-safe bounded calamity ledger. When full, recording a new entry drops the oldest entry
 * and increments the overflow count (FIFO). Snapshots returned by {@link #entries()} are
 * immutable. The ledger has no close lifecycle and remains readable after the Realm closes.
 */
public final class BoundedCalamityLedger implements CalamityLedger {

    public static final int DEFAULT_CAPACITY = 10_000;

    private final int capacity;
    private final ArrayDeque<Entry> entries = new ArrayDeque<>();
    private final Object lock = new Object();
    private long overflowCount;

    public BoundedCalamityLedger() {
        this(DEFAULT_CAPACITY);
    }

    public BoundedCalamityLedger(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("Ledger capacity must be at least 1: " + capacity);
        }
        this.capacity = capacity;
    }

    /** Records a new entry, dropping the oldest entry when the ledger is at capacity. */
    public void record(Entry entry) {
        Objects.requireNonNull(entry, "entry");
        synchronized (lock) {
            if (entries.size() >= capacity) {
                entries.removeFirst();
                overflowCount++;
            }
            entries.addLast(entry);
        }
    }

    @Override
    public List<Entry> entries() {
        synchronized (lock) {
            return List.copyOf(entries);
        }
    }

    @Override
    public int count() {
        synchronized (lock) {
            return entries.size();
        }
    }

    @Override
    public int capacity() {
        return capacity;
    }

    @Override
    public long overflowCount() {
        synchronized (lock) {
            return overflowCount;
        }
    }

    @Override
    public void clear() {
        synchronized (lock) {
            entries.clear();
            overflowCount = 0;
        }
    }
}
