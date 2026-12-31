package dev.realmframework.calamities;

import dev.realmframework.core.CalamityLedger;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Bounded admission gate for one proxied bean instance.
 *
 * <p>At most {@code capacity} callers hold a slot at once. Callers arriving while the gate is full
 * may wait in a bounded queue of at most {@code queueCapacity} waiters for up to the requested
 * wait in real elapsed time ({@link System#nanoTime()}, not the realm clock). No extra threads
 * are created: waiters block on a {@link Condition} signalled when a slot is released.
 *
 * <p>The lock is created fair ({@code new ReentrantLock(true)}) so waiters are served in arrival
 * order rather than being starved by fresh arrivals.
 */
final class FamineGate {

    /** Result of one admission attempt. */
    record Admission(CalamityLedger.Outcome outcome, int capacity, int active, int queued,
                     long waitMillis, long waitedMillis, String reason) {
        boolean admitted() {
            return outcome != CalamityLedger.Outcome.REFUSED;
        }
    }

    private final int capacity;
    private final int queueCapacity;
    private final ReentrantLock lock = new ReentrantLock(true);
    private final Condition slotFreed = lock.newCondition();
    private int active;
    private int queued;

    FamineGate(int capacity, int queueCapacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("Famine capacity must be at least 1: " + capacity);
        }
        if (queueCapacity < 0) {
            throw new IllegalArgumentException("Famine queue must be at least 0: " + queueCapacity);
        }
        this.capacity = capacity;
        this.queueCapacity = queueCapacity;
    }

    /**
     * Attempts to claim a slot, waiting up to {@code waitMillis} if the gate is full. A successful
     * admission must be paired with {@link #release()} in a {@code finally} block.
     */
    Admission acquire(long waitMillis) {
        if (waitMillis < 0) {
            throw new IllegalArgumentException("Famine wait must be at least 0: " + waitMillis);
        }
        long startNanos = System.nanoTime();
        lock.lock();
        try {
            if (active < capacity) {
                active++;
                return new Admission(CalamityLedger.Outcome.ADMITTED, capacity, active, queued,
                        waitMillis, elapsedMillis(startNanos), "slot available");
            }
            if (waitMillis == 0L) {
                return new Admission(CalamityLedger.Outcome.REFUSED, capacity, active, queued,
                        waitMillis, elapsedMillis(startNanos), "no wait and no free slot");
            }
            if (queued >= queueCapacity) {
                return new Admission(CalamityLedger.Outcome.REFUSED, capacity, active, queued,
                        waitMillis, elapsedMillis(startNanos), "queue full");
            }
            queued++;
            try {
                // The queue depth reported in the decision excludes this caller, which is leaving
                // the queue on every path (admitted, timed out or interrupted).
                int othersQueued = queued - 1;
                long remainingNanos = TimeUnit.MILLISECONDS.toNanos(waitMillis);
                long deadlineNanos = startNanos + remainingNanos;
                while (active >= capacity) {
                    if (remainingNanos <= 0L) {
                        return new Admission(CalamityLedger.Outcome.REFUSED, capacity, active,
                                othersQueued, waitMillis, elapsedMillis(startNanos), "wait timed out");
                    }
                    try {
                        slotFreed.awaitNanos(remainingNanos);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return new Admission(CalamityLedger.Outcome.REFUSED, capacity, active,
                                othersQueued, waitMillis, elapsedMillis(startNanos),
                                "interrupted while waiting");
                    }
                    remainingNanos = deadlineNanos - System.nanoTime();
                }
                active++;
                return new Admission(CalamityLedger.Outcome.QUEUED, capacity, active, othersQueued,
                        waitMillis, elapsedMillis(startNanos), "waited for a slot");
            } finally {
                queued--;
            }
        } finally {
            lock.unlock();
        }
    }

    /** Releases a previously claimed slot and wakes queued waiters, if any. */
    void release() {
        lock.lock();
        try {
            if (active <= 0) {
                throw new IllegalStateException("Famine gate has no active slot to release");
            }
            active--;
            if (queued > 0) {
                // Bound the wakeup to the bounded queue: waking every waiter avoids a signalled
                // waiter being interrupted and swallowing the only wakeup while a slot is free.
                slotFreed.signalAll();
            }
        } finally {
            lock.unlock();
        }
    }

    int capacity() {
        return capacity;
    }

    int activeCount() {
        lock.lock();
        try {
            return active;
        } finally {
            lock.unlock();
        }
    }

    int queuedCount() {
        lock.lock();
        try {
            return queued;
        } finally {
            lock.unlock();
        }
    }

    private static long elapsedMillis(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }
}
