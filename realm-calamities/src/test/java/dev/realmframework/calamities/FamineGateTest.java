package dev.realmframework.calamities;

import dev.realmframework.core.CalamityLedger;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FamineGateTest {

    @Test
    void admitsImmediatelyWhenSlotFreeAndRefusesWithNoWait() {
        FamineGate gate = new FamineGate(1, 0);

        FamineGate.Admission first = gate.acquire(0L);
        assertEquals(CalamityLedger.Outcome.ADMITTED, first.outcome());
        assertEquals(1, first.active());
        assertEquals(1, gate.activeCount());

        FamineGate.Admission refused = gate.acquire(0L);
        assertEquals(CalamityLedger.Outcome.REFUSED, refused.outcome());
        assertTrue(refused.reason().contains("no wait"), refused.reason());
        assertEquals(1, gate.activeCount());
        assertEquals(0, gate.queuedCount());

        gate.release();
        assertEquals(0, gate.activeCount());
        FamineGate.Admission second = gate.acquire(0L);
        assertEquals(CalamityLedger.Outcome.ADMITTED, second.outcome());
        gate.release();
        assertEquals(0, gate.activeCount());
    }

    @Test
    void queuedCallerIsAdmittedWhenSlotFreesAndQueueFullRefuses() throws Exception {
        FamineGate gate = new FamineGate(1, 1);
        FamineGate.Admission held = gate.acquire(0L);
        assertEquals(CalamityLedger.Outcome.ADMITTED, held.outcome());
        assertTrue(held.admitted());

        AtomicReference<FamineGate.Admission> waiterAdmission = new AtomicReference<>();
        AtomicReference<Throwable> waiterFailure = new AtomicReference<>();
        CountDownLatch waiterDone = new CountDownLatch(1);
        Thread waiter = new Thread(() -> {
            try {
                FamineGate.Admission admission = gate.acquire(2_000L);
                waiterAdmission.set(admission);
                gate.release();
            } catch (Throwable t) {
                waiterFailure.set(t);
            } finally {
                waiterDone.countDown();
            }
        }, "famine-gate-waiter");
        waiter.start();
        try {
            awaitWaiting(waiter, "waiter must block on the condition");
            assertEquals(1, gate.queuedCount());

            FamineGate.Admission refused = gate.acquire(2_000L);
            assertEquals(CalamityLedger.Outcome.REFUSED, refused.outcome());
            assertTrue(refused.reason().contains("queue full"), refused.reason());
            assertEquals(1, refused.queued(), "the queued waiter is still counted");

            gate.release();
            assertTrue(waiterDone.await(2, TimeUnit.SECONDS), "the queued waiter must be admitted");
            assertTrue(waiterFailure.get() == null, "unexpected waiter failure: " + waiterFailure.get());
            assertEquals(CalamityLedger.Outcome.QUEUED, waiterAdmission.get().outcome());
            assertEquals(1, waiterAdmission.get().active());
            assertTrue(waiterAdmission.get().waitedMillis() < 2_000L);
            assertEquals(0, gate.activeCount(), "the waiter released its slot");
            assertEquals(0, gate.queuedCount());
        } finally {
            // Defensive: release any slot still held if an assertion failed above.
            if (gate.activeCount() > 0) {
                gate.release();
            }
            waiter.join(2_000L);
        }
    }

    @Test
    void waitTimesOutAndRefusesWithoutLeakingAQueueEntry() {
        FamineGate gate = new FamineGate(1, 1);
        FamineGate.Admission held = gate.acquire(0L);
        try {
            long start = System.nanoTime();
            FamineGate.Admission refused = gate.acquire(100L);
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;

            assertEquals(CalamityLedger.Outcome.REFUSED, refused.outcome());
            assertTrue(refused.reason().contains("timed out"), refused.reason());
            assertTrue(elapsedMillis >= 60L, "must actually wait, waited " + elapsedMillis + " ms");
            assertTrue(elapsedMillis < 2_000L, "must time out promptly, waited " + elapsedMillis + " ms");
            assertEquals(0, refused.queued(), "a timed-out waiter must leave the queue");
            assertEquals(1, gate.activeCount(), "the holder still owns its slot");
            assertEquals(0, gate.queuedCount());
        } finally {
            gate.release();
        }
        assertEquals(0, gate.activeCount());
        FamineGate.Admission after = gate.acquire(0L);
        assertEquals(CalamityLedger.Outcome.ADMITTED, after.outcome());
        gate.release();
    }

    @Test
    void interruptedWaiterRestoresFlagAndRefusesWithoutLeakingASlot() throws Exception {
        FamineGate gate = new FamineGate(1, 1);
        gate.acquire(0L);

        AtomicReference<FamineGate.Admission> admissionRef = new AtomicReference<>();
        AtomicBoolean interruptedAfter = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        Thread waiter = new Thread(() -> {
            try {
                FamineGate.Admission admission = gate.acquire(5_000L);
                admissionRef.set(admission);
                interruptedAfter.set(Thread.currentThread().isInterrupted());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                done.countDown();
            }
        }, "famine-gate-interrupt");
        waiter.start();
        try {
            awaitWaiting(waiter, "waiter must block before interruption");
            waiter.interrupt();
            assertTrue(done.await(2, TimeUnit.SECONDS), "interruption must release the waiter");
            assertTrue(failure.get() == null, "unexpected failure: " + failure.get());
            FamineGate.Admission admission = admissionRef.get();
            assertEquals(CalamityLedger.Outcome.REFUSED, admission.outcome());
            assertTrue(admission.reason().contains("interrupted"), admission.reason());
            assertTrue(interruptedAfter.get(), "the interrupt flag must be restored");
            assertEquals(0, gate.queuedCount(), "an interrupted waiter must leave the queue");
            assertEquals(1, gate.activeCount(), "the holder keeps its slot");
        } finally {
            gate.release();
            waiter.join(2_000L);
        }
        assertFalse(waiter.isAlive(), "waiter thread must terminate");
        assertEquals(0, gate.activeCount());
        FamineGate.Admission after = gate.acquire(0L);
        assertEquals(CalamityLedger.Outcome.ADMITTED, after.outcome());
        gate.release();
    }

    private static void awaitWaiting(Thread thread, String message) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (System.nanoTime() < deadline) {
            Thread.State state = thread.getState();
            if (state == Thread.State.TIMED_WAITING || state == Thread.State.WAITING) {
                return;
            }
            Thread.sleep(2L);
        }
        throw new AssertionError(message + " (state was " + thread.getState() + ")");
    }
}
