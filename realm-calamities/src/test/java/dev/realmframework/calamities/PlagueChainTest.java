package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;
import dev.realmframework.core.UnderSiege;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.config.EdictsLoader;
import dev.realmframework.core.diagnostics.Diagnostics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlagueChainTest {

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
    void interruptDuringPlagueDelayRestoresFlagAndContinues() throws Exception {
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "2000");
        System.setProperty(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "5000");

        CalamityEngine engine = newEngine(42L);
        Interception chain = engine.createChain(PlagueTarget.class, "Plague Target Guild");
        Method method = PlagueTarget.class.getMethod("work", String.class);
        PlagueTarget target = new PlagueTarget();

        AtomicReference<Object> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicBoolean interruptedAfter = new AtomicBoolean();
        AtomicLong elapsedMillis = new AtomicLong();

        Thread worker = new Thread(() -> {
            Thread.currentThread().interrupt();
            long start = System.nanoTime();
            try {
                result.set(chain.invoke(new Invocation(target, method, new Object[]{"x"})));
            } catch (Throwable t) {
                failure.set(t);
            }
            elapsedMillis.set((System.nanoTime() - start) / 1_000_000L);
            interruptedAfter.set(Thread.currentThread().isInterrupted());
        }, "plague-interrupt-test");
        worker.start();
        worker.join(10_000);

        assertFalse(worker.isAlive(), "an interrupted plague sleep must not hang the worker");
        assertNull(failure.get(), "unexpected failure: " + failure.get());
        assertEquals("work:x", result.get());
        assertTrue(interruptedAfter.get(), "the interrupt flag must be restored after the interrupted sleep");
        assertTrue(elapsedMillis.get() < 1_500L,
                "an interrupted sleep must return promptly, took " + elapsedMillis.get() + " ms");

        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(1, entries.size());
        assertEquals(Calamity.PLAGUE, entries.get(0).calamity());
        assertEquals(CalamityLedger.Outcome.DELAYED, entries.get(0).outcome());
    }

    @Test
    void uncoveredMethodsPassThroughWithoutCountersOrLedgerEntries() throws Throwable {
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "0");
        CalamityEngine engine = newEngine(42L);
        Interception chain = engine.createChain(PartiallyCoveredTarget.class, "Partially Covered Guild");
        PartiallyCoveredTarget target = new PartiallyCoveredTarget();

        Method open = PartiallyCoveredTarget.class.getMethod("open");
        assertEquals("open", chain.invoke(new Invocation(target, open, new Object[0])));
        assertEquals("open", chain.invoke(new Invocation(target, open, new Object[0])));
        assertTrue(engine.ledger().entries().isEmpty(),
                "an undeclared calamity must not append ledger entries");

        Method covered = PartiallyCoveredTarget.class.getMethod("covered");
        assertEquals("covered", chain.invoke(new Invocation(target, covered, new Object[0])));
        assertEquals("covered", chain.invoke(new Invocation(target, covered, new Object[0])));
        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(2, entries.size());
        assertEquals(0L, entries.get(0).callIndex(), "uncovered calls must not advance the counter");
        assertEquals(1L, entries.get(1).callIndex());
        assertEquals(CalamityLedger.Outcome.DELAYED, entries.get(0).outcome());
        assertTrue(entries.get(0).detail().contains("0 ms"), entries.get(0).detail());
    }

    @Test
    void callCountersAreIndependentPerCalamity() {
        CalamityCallCounters counters = new CalamityCallCounters();
        String signature = "example#work()";

        assertEquals(0L, counters.next(Calamity.DRAGON_ATTACK, signature));
        assertEquals(1L, counters.next(Calamity.DRAGON_ATTACK, signature));
        assertEquals(0L, counters.next(Calamity.PLAGUE, signature));
        assertEquals(0L, counters.next(Calamity.PEASANT_REBELLION, signature));
        assertEquals(2L, counters.next(Calamity.DRAGON_ATTACK, signature));
        assertEquals(1L, counters.next(Calamity.PLAGUE, signature));
    }

    private static CalamityEngine newEngine(long seed) {
        return new CalamityEngine(seed, Clock.systemUTC(), emptyEdicts(), new Diagnostics());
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
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }

    public static class PlagueTarget {
        @UnderSiege(calamities = Calamity.PLAGUE)
        public String work(String value) {
            return "work:" + value;
        }
    }

    public static class PartiallyCoveredTarget {
        @UnderSiege(calamities = Calamity.PLAGUE)
        public String covered() {
            return "covered";
        }

        public String open() {
            return "open";
        }
    }
}
