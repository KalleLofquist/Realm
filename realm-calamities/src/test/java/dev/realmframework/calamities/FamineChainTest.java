package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.FamineException;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;
import dev.realmframework.core.UnderSiege;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.config.EdictsLoader;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FamineChainTest {

    private static final List<String> KEYS = allKeys();
    private final Map<String, String> savedProperties = new LinkedHashMap<>();

    @BeforeEach
    void saveAndClearProperties() {
        savedProperties.clear();
        for (String key : KEYS) {
            savedProperties.put(key, System.getProperty(key));
            System.clearProperty(key);
        }
    }

    @AfterEach
    void restoreProperties() {
        for (String key : KEYS) {
            String saved = savedProperties.get(key);
            if (saved == null) {
                System.clearProperty(key);
            } else {
                System.setProperty(key, saved);
            }
        }
    }

    @Test
    void immediateAdmissionRecordsLedgerEntryWithUsefulDetail() throws Throwable {
        configureFamine("1", "0", "0", "1.0");
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        CalamityEngine engine = newEngine(42L, clock);
        Interception chain = engine.createChain(SimpleTarget.class, "Famine Target Guild");
        SimpleTarget target = new SimpleTarget();
        Method work = SimpleTarget.class.getMethod("work", String.class);

        assertEquals("work:x", chain.invoke(new Invocation(target, work, new Object[]{"x"})));

        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(1, entries.size());
        CalamityLedger.Entry entry = entries.get(0);
        assertEquals(clock.instant(), entry.timestamp());
        assertEquals(42L, entry.seed());
        assertEquals(Calamity.FAMINE, entry.calamity());
        assertEquals("Famine Target Guild", entry.guild());
        assertEquals(DragonAttack.signatureOf(work), entry.methodSignature());
        assertEquals(0L, entry.callIndex());
        assertEquals(1.0, entry.probability());
        assertEquals(1.0, entry.severity());
        assertEquals(1.0, entry.roll());
        assertEquals(CalamityLedger.Outcome.ADMITTED, entry.outcome());
        assertTrue(entry.detail().contains("capacity 1"), entry.detail());
        assertTrue(entry.detail().contains("active 1"), entry.detail());
        assertTrue(entry.detail().contains("queued 0"), entry.detail());
        assertTrue(entry.detail().contains("wait"), entry.detail());
    }

    @Test
    void uncoveredMethodsPassThroughWithoutCountersOrLedgerEntries() throws Throwable {
        configureFamine("1", "0", "0", "1.0");
        CalamityEngine engine = newEngine(42L);
        Interception chain = engine.createChain(SimpleTarget.class, "Famine Target Guild");
        SimpleTarget target = new SimpleTarget();

        Method open = SimpleTarget.class.getMethod("open");
        assertEquals("open", chain.invoke(new Invocation(target, open, new Object[0])));
        assertEquals("open", chain.invoke(new Invocation(target, open, new Object[0])));
        assertTrue(engine.ledger().entries().isEmpty(),
                "an undeclared method must not append ledger entries");

        Method work = SimpleTarget.class.getMethod("work", String.class);
        assertEquals("work:y", chain.invoke(new Invocation(target, work, new Object[]{"y"})));
        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(1, entries.size());
        assertEquals(0L, entries.get(0).callIndex(), "uncovered calls must not advance the counter");
    }

    @Test
    void slotIsReleasedWhenTheInnerMethodThrows() throws Throwable {
        configureFamine("1", "0", "0", "1.0");
        CalamityEngine engine = newEngine(42L);
        Interception chain = engine.createChain(FailingTarget.class, "Failing Guild");
        FailingTarget target = new FailingTarget();
        Method explode = FailingTarget.class.getMethod("explode");
        Method work = FailingTarget.class.getMethod("work");

        for (int i = 0; i < 3; i++) {
            IllegalStateException failure = assertThrows(IllegalStateException.class,
                    () -> chain.invoke(new Invocation(target, explode, new Object[0])));
            assertEquals("boom", failure.getMessage());
        }
        assertEquals("ok", chain.invoke(new Invocation(target, work, new Object[0])));
        assertEquals("ok", chain.invoke(new Invocation(target, work, new Object[0])));

        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(5, entries.size());
        String explodeSignature = DragonAttack.signatureOf(explode);
        String workSignature = DragonAttack.signatureOf(work);
        for (int i = 0; i < entries.size(); i++) {
            CalamityLedger.Entry entry = entries.get(i);
            assertEquals(Calamity.FAMINE, entry.calamity());
            assertEquals(CalamityLedger.Outcome.ADMITTED, entry.outcome());
            if (i < 3) {
                assertEquals(explodeSignature, entry.methodSignature());
                assertEquals(i, entry.callIndex(), "explode call index");
            } else {
                assertEquals(workSignature, entry.methodSignature());
                assertEquals(i - 3, entry.callIndex(), "work call index");
            }
        }
    }

    @Test
    void slotIsReleasedWhenAnInnerCalamityThrows() throws Throwable {
        configureFamine("1", "0", "0", "1.0");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        CalamityEngine engine = newEngine(42L);
        Interception chain = engine.createChain(DualTarget.class, "Dual Guild");
        DualTarget target = new DualTarget();
        Method work = DualTarget.class.getMethod("work", String.class);

        for (int i = 0; i < 2; i++) {
            assertThrows(DragonAttackException.class,
                    () -> chain.invoke(new Invocation(target, work, new Object[]{"x"})),
                    "call " + i + " must reach the dragon, not be refused by Famine");
        }

        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        List<CalamityLedger.Entry> famineEntries = entriesFor(entries, Calamity.FAMINE);
        List<CalamityLedger.Entry> dragonEntries = entriesFor(entries, Calamity.DRAGON_ATTACK);
        assertEquals(2, famineEntries.size());
        assertEquals(2, dragonEntries.size());
        for (int i = 0; i < 2; i++) {
            assertEquals(i, famineEntries.get(i).callIndex());
            assertEquals(CalamityLedger.Outcome.ADMITTED, famineEntries.get(i).outcome());
            assertEquals(i, dragonEntries.get(i).callIndex());
            assertEquals(CalamityLedger.Outcome.TRIGGERED, dragonEntries.get(i).outcome());
        }
    }

    @Test
    void queuedAndRefusedCallsRecordOutcomesAndReleaseSlots() throws Exception {
        configureFamine("1", "1", "2000", "1.0");
        CalamityEngine engine = newEngine(42L);
        Interception chain = engine.createChain(BlockingTarget.class, "Blocking Guild");
        BlockingTarget target = new BlockingTarget();
        target.arm(1);
        Method hold = BlockingTarget.class.getMethod("hold", String.class);

        AtomicReference<Object> holderResult = new AtomicReference<>();
        AtomicReference<Throwable> holderFailure = new AtomicReference<>();
        AtomicReference<Object> waiterResult = new AtomicReference<>();
        AtomicReference<Throwable> waiterFailure = new AtomicReference<>();
        Thread holder = new Thread(() -> {
            try {
                holderResult.set(chain.invoke(new Invocation(target, hold, new Object[]{"a"})));
            } catch (Throwable t) {
                holderFailure.set(t);
            }
        }, "famine-holder");
        Thread waiter = new Thread(() -> {
            try {
                waiterResult.set(chain.invoke(new Invocation(target, hold, new Object[]{"b"})));
            } catch (Throwable t) {
                waiterFailure.set(t);
            }
        }, "famine-waiter");

        try {
            holder.start();
            assertTrue(target.entered.await(2, TimeUnit.SECONDS),
                    "the holder must enter the covered method");
            waiter.start();
            awaitWaiting(waiter, "the second caller must queue for a slot");

            FamineException refused = assertThrows(FamineException.class,
                    () -> chain.invoke(new Invocation(target, hold, new Object[]{"c"})));
            RealmDiagnostic diagnostic = refused.diagnostic();
            assertEquals(DiagnosticCodes.CAL_FAMINE, diagnostic.code());
            assertEquals(Severity.WARN, diagnostic.severity());
            assertTrue(diagnostic.medieval().contains("Blocking Guild"), diagnostic.medieval());
            assertTrue(diagnostic.remedy().contains("realm.calamities.famine."), diagnostic.remedy());
            assertTrue(diagnostic.remedy().contains("severity"), diagnostic.remedy());

            target.open();
            holder.join(2_000L);
            waiter.join(2_000L);
        } finally {
            target.open();
            holder.join(2_000L);
            waiter.join(2_000L);
        }

        assertFalse(holder.isAlive(), "holder must terminate");
        assertFalse(waiter.isAlive(), "waiter must terminate");
        assertTrue(holderFailure.get() == null, "unexpected holder failure: " + holderFailure.get());
        assertTrue(waiterFailure.get() == null, "unexpected waiter failure: " + waiterFailure.get());
        assertEquals("hold:a", holderResult.get());
        assertEquals("hold:b", waiterResult.get());

        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(3, entries.size());
        CalamityLedger.Entry first = entryWithCallIndex(entries, 0L);
        CalamityLedger.Entry second = entryWithCallIndex(entries, 1L);
        CalamityLedger.Entry third = entryWithCallIndex(entries, 2L);
        assertEquals(CalamityLedger.Outcome.ADMITTED, first.outcome());
        assertEquals(CalamityLedger.Outcome.QUEUED, second.outcome());
        assertEquals(CalamityLedger.Outcome.REFUSED, third.outcome());
        assertTrue(third.detail().contains("queue full"), third.detail());
        assertTrue(second.detail().contains("capacity 1"), second.detail());
        assertEquals("Blocking Guild", third.guild());
        assertEquals(1.0, second.probability());
        assertEquals(1.0, second.roll());
    }

    @Test
    void interruptedWaiterIsRefusedWithFamineExceptionAndRestoresFlag() throws Exception {
        configureFamine("1", "1", "5000", "1.0");
        CalamityEngine engine = newEngine(42L);
        Interception chain = engine.createChain(BlockingTarget.class, "Blocking Guild");
        BlockingTarget target = new BlockingTarget();
        target.arm(1);
        Method hold = BlockingTarget.class.getMethod("hold", String.class);

        AtomicReference<Throwable> holderFailure = new AtomicReference<>();
        Thread holder = new Thread(() -> {
            try {
                chain.invoke(new Invocation(target, hold, new Object[]{"a"}));
            } catch (Throwable t) {
                holderFailure.set(t);
            }
        }, "famine-interrupt-holder");

        AtomicReference<Throwable> waiterFailure = new AtomicReference<>();
        AtomicBoolean interruptedAfter = new AtomicBoolean();
        CountDownLatch done = new CountDownLatch(1);
        Thread waiter = new Thread(() -> {
            try {
                chain.invoke(new Invocation(target, hold, new Object[]{"b"}));
            } catch (Throwable t) {
                waiterFailure.set(t);
            } finally {
                interruptedAfter.set(Thread.currentThread().isInterrupted());
                done.countDown();
            }
        }, "famine-interrupt-waiter");

        try {
            holder.start();
            assertTrue(target.entered.await(2, TimeUnit.SECONDS));
            waiter.start();
            awaitWaiting(waiter, "the waiter must block before interruption");
            waiter.interrupt();
            assertTrue(done.await(2, TimeUnit.SECONDS), "interruption must release the waiter");
            assertTrue(waiterFailure.get() instanceof FamineException,
                    "expected FamineException, got " + waiterFailure.get());
            FamineException refused = (FamineException) waiterFailure.get();
            assertEquals(DiagnosticCodes.CAL_FAMINE, refused.diagnostic().code());
            assertTrue(interruptedAfter.get(), "the interrupt flag must be restored");
            assertTrue(refused.diagnostic().technical().contains("interrupted"),
                    refused.diagnostic().technical());
        } finally {
            target.open();
            holder.join(2_000L);
            waiter.join(2_000L);
        }

        assertTrue(holderFailure.get() == null, "unexpected holder failure: " + holderFailure.get());
        assertFalse(waiter.isAlive());
        assertEquals(CalamityLedger.Outcome.REFUSED,
                entryWithCallIndex(engine.ledger().entries(), 1L).outcome());
    }

    @Test
    void severityShrinksBaseCapacity() throws Exception {
        // Base capacity 4 with severity 0.5 -> effective capacity max(1, round(4 - 0.5 * 3)) = 3.
        configureFamine("4", "0", "0", "0.5");
        CalamityEngine engine = newEngine(42L);
        Interception chain = engine.createChain(BlockingTarget.class, "Shrunk Guild");
        BlockingTarget target = new BlockingTarget();
        target.arm(3);
        Method hold = BlockingTarget.class.getMethod("hold", String.class);

        List<Thread> threads = new ArrayList<>();
        List<AtomicReference<Throwable>> failures = new ArrayList<>();
        List<AtomicReference<Object>> results = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            String value = "h" + i;
            AtomicReference<Object> result = new AtomicReference<>();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            results.add(result);
            failures.add(failure);
            Thread thread = new Thread(() -> {
                try {
                    result.set(chain.invoke(new Invocation(target, hold, new Object[]{value})));
                } catch (Throwable t) {
                    failure.set(t);
                }
            }, "famine-shrink-" + i);
            threads.add(thread);
        }
        try {
            threads.forEach(Thread::start);
            assertTrue(target.entered.await(2, TimeUnit.SECONDS),
                    "three callers must fit the shrunk capacity of 3");

            FamineException refused = assertThrows(FamineException.class,
                    () -> chain.invoke(new Invocation(target, hold, new Object[]{"overflow"})));
            assertTrue(refused.diagnostic().technical().contains("capacity 3"),
                    refused.diagnostic().technical());
            assertTrue(refused.diagnostic().technical().contains("no free slot"),
                    refused.diagnostic().technical());
        } finally {
            target.open();
            for (Thread thread : threads) {
                thread.join(2_000L);
            }
        }

        for (int i = 0; i < threads.size(); i++) {
            assertFalse(threads.get(i).isAlive(), "holder " + i + " must terminate");
            assertTrue(failures.get(i).get() == null, "unexpected failure: " + failures.get(i).get());
            assertEquals("hold:h" + i, results.get(i).get());
        }
        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(4, entries.size());
        assertEquals(3, entries.stream()
                .filter(entry -> entry.outcome() == CalamityLedger.Outcome.ADMITTED).count());
        assertEquals(1, entries.stream()
                .filter(entry -> entry.outcome() == CalamityLedger.Outcome.REFUSED).count());
    }

    @Test
    void severityZeroDisablesFamineEntirely() throws Exception {
        configureFamine("1", "0", "0", "0.0");
        CalamityEngine engine = newEngine(42L);
        Interception chain = engine.createChain(BlockingTarget.class, "Disabled Guild");
        BlockingTarget target = new BlockingTarget();
        target.arm(2);
        Method hold = BlockingTarget.class.getMethod("hold", String.class);

        AtomicReference<Object> first = new AtomicReference<>();
        AtomicReference<Object> second = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread one = new Thread(() -> invokeInto(chain, target, hold, "a", first, failure), "famine-disabled-1");
        Thread two = new Thread(() -> invokeInto(chain, target, hold, "b", second, failure), "famine-disabled-2");
        try {
            one.start();
            two.start();
            assertTrue(target.entered.await(2, TimeUnit.SECONDS),
                    "severity 0.0 must disable admission control so both callers enter");
        } finally {
            target.open();
            one.join(2_000L);
            two.join(2_000L);
        }

        assertTrue(failure.get() == null, "unexpected failure: " + failure.get());
        assertEquals("hold:a", first.get());
        assertEquals("hold:b", second.get());
        assertTrue(engine.ledger().entries().isEmpty(),
                "disabled Famine must not append ledger entries");
    }

    @Test
    void refusedCallDoesNotReachTheDragon() throws Throwable {
        configureFamine("1", "0", "0", "1.0");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        CalamityEngine engine = newEngine(42L);
        Interception chain = engine.createChain(DualBlockingTarget.class, "Dual Blocking Guild");
        DualBlockingTarget target = new DualBlockingTarget();
        target.arm(1);
        Method hold = DualBlockingTarget.class.getMethod("hold", String.class);
        Method work = DualBlockingTarget.class.getMethod("work", String.class);

        AtomicReference<Object> holderResult = new AtomicReference<>();
        AtomicReference<Throwable> holderFailure = new AtomicReference<>();
        Thread holder = new Thread(() -> invokeInto(chain, target, hold, "a", holderResult, holderFailure),
                "famine-dragon-holder");
        try {
            holder.start();
            assertTrue(target.entered.await(2, TimeUnit.SECONDS),
                    "the holder must reach the target method holding the slot");

            assertThrows(FamineException.class,
                    () -> chain.invoke(new Invocation(target, work, new Object[]{"b"})));

            List<CalamityLedger.Entry> beforeRelease = engine.ledger().entries();
            List<CalamityLedger.Entry> dragonEntries = entriesFor(beforeRelease, Calamity.DRAGON_ATTACK);
            assertEquals(1, dragonEntries.size(),
                    "a refused call must not reach the dragon link");
            assertEquals(0L, dragonEntries.get(0).callIndex());
            List<CalamityLedger.Entry> famineEntries = entriesFor(beforeRelease, Calamity.FAMINE);
            assertEquals(2, famineEntries.size());
            assertEquals(CalamityLedger.Outcome.ADMITTED, famineEntries.get(0).outcome());
            assertEquals(CalamityLedger.Outcome.REFUSED, famineEntries.get(1).outcome());
        } finally {
            target.open();
            holder.join(2_000L);
        }
        assertTrue(holderFailure.get() == null, "unexpected holder failure: " + holderFailure.get());
        assertEquals("hold:a", holderResult.get());

        assertEquals("work:c", chain.invoke(new Invocation(target, work, new Object[]{"c"})));
        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(2, entriesFor(entries, Calamity.DRAGON_ATTACK).size());
        assertEquals(3, entriesFor(entries, Calamity.FAMINE).size());
        assertEquals(CalamityLedger.Outcome.ADMITTED,
                entriesFor(entries, Calamity.FAMINE).get(2).outcome());
    }

    private static void invokeInto(Interception chain, Object target, Method method, String value,
                                   AtomicReference<Object> result, AtomicReference<Throwable> failure) {
        try {
            result.set(chain.invoke(new Invocation(target, method, new Object[]{value})));
        } catch (Throwable t) {
            failure.set(t);
        }
    }

    private static void configureFamine(String capacity, String queue, String waitMillis,
                                        String severity) {
        System.setProperty(CalamitySettings.FAMINE_CAPACITY_PROPERTY, capacity);
        System.setProperty(CalamitySettings.FAMINE_QUEUE_PROPERTY, queue);
        System.setProperty(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY, waitMillis);
        System.setProperty(CalamitySettings.severityProperty(Calamity.FAMINE), severity);
    }

    private static CalamityLedger.Entry entryWithCallIndex(List<CalamityLedger.Entry> entries,
                                                           long callIndex) {
        return entries.stream()
                .filter(entry -> entry.callIndex() == callIndex)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no Famine entry with call index " + callIndex));
    }

    private static List<CalamityLedger.Entry> entriesFor(List<CalamityLedger.Entry> entries,
                                                         Calamity calamity) {
        return entries.stream().filter(entry -> entry.calamity() == calamity).toList();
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

    private static CalamityEngine newEngine(long seed) {
        return new CalamityEngine(seed, Clock.systemUTC(), emptyEdicts(), new Diagnostics());
    }

    private static CalamityEngine newEngine(long seed, Clock clock) {
        return new CalamityEngine(seed, clock, emptyEdicts(), new Diagnostics());
    }

    private static Edicts emptyEdicts() {
        ClassLoader loader = new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                if ("realm.yml".equals(name)) {
                    return new ByteArrayInputStream(new byte[0]);
                }
                return null;
            }
        };
        return EdictsLoader.load(List.of(), null, null, loader, Map.of());
    }

    private static List<String> allKeys() {
        List<String> keys = new ArrayList<>();
        keys.add(CalamitySettings.ENABLED_PROPERTY);
        keys.add(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY);
        keys.add(CalamitySettings.LEDGER_CAPACITY_PROPERTY);
        keys.add(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY);
        keys.add(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.FAMINE_CAPACITY_PROPERTY);
        keys.add(CalamitySettings.FAMINE_QUEUE_PROPERTY);
        keys.add(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY);
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }

    public static class SimpleTarget {
        @UnderSiege(calamities = Calamity.FAMINE)
        public String work(String value) {
            return "work:" + value;
        }

        public String open() {
            return "open";
        }
    }

    public static class FailingTarget {
        @UnderSiege(calamities = Calamity.FAMINE)
        public String explode() {
            throw new IllegalStateException("boom");
        }

        @UnderSiege(calamities = Calamity.FAMINE)
        public String work() {
            return "ok";
        }
    }

    public static class BlockingTarget {
        volatile CountDownLatch entered = new CountDownLatch(1);
        volatile CountDownLatch release = new CountDownLatch(0);

        public void arm(int parties) {
            entered = new CountDownLatch(parties);
            release = new CountDownLatch(1);
        }

        public void open() {
            release.countDown();
        }

        @UnderSiege(calamities = Calamity.FAMINE)
        public String hold(String value) throws InterruptedException {
            entered.countDown();
            release.await(5, TimeUnit.SECONDS);
            return "hold:" + value;
        }
    }

    public static class DualTarget {
        @UnderSiege(calamities = {Calamity.FAMINE, Calamity.DRAGON_ATTACK})
        public String work(String value) {
            return "dual:" + value;
        }
    }

    public static class DualBlockingTarget {
        volatile CountDownLatch entered = new CountDownLatch(1);
        volatile CountDownLatch release = new CountDownLatch(0);

        public void arm(int parties) {
            entered = new CountDownLatch(parties);
            release = new CountDownLatch(1);
        }

        public void open() {
            release.countDown();
        }

        @UnderSiege(calamities = {Calamity.FAMINE, Calamity.DRAGON_ATTACK})
        public String hold(String value) throws InterruptedException {
            entered.countDown();
            release.await(5, TimeUnit.SECONDS);
            return "hold:" + value;
        }

        @UnderSiege(calamities = {Calamity.FAMINE, Calamity.DRAGON_ATTACK})
        public String work(String value) {
            return "work:" + value;
        }
    }
}
