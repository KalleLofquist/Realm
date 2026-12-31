package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.UnderSiege;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.config.EdictsLoader;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class WinterChainTest {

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

    // -------------------------------------------------------------------------
    // Settings validation
    // -------------------------------------------------------------------------

    @Test
    void winterSettingsDefaults() {
        CalamitySettings settings = CalamitySettings.resolve(edicts(""));
        assertEquals(60_000L, settings.winterRampMillis());
        assertEquals(250L, settings.winterDelayMillis());
    }

    @Test
    void winterRampMillisZeroFailsBoot() {
        RealmDispute ex = assertThrows(RealmDispute.class, () ->
                CalamitySettings.resolve(edicts("realm.calamities.winter-is-coming.ramp-millis: 0")));
        assertEquals(DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING, ex.diagnostic().code());
    }

    @Test
    void winterRampMillisNegativeFromPropertyFailsBoot() {
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "-1");
        RealmDispute ex = assertThrows(RealmDispute.class, () ->
                CalamitySettings.resolve(edicts("")));
        assertEquals(DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING, ex.diagnostic().code());
    }

    @Test
    void winterDelayMillisNegativeFailsBoot() {
        RealmDispute ex = assertThrows(RealmDispute.class, () ->
                CalamitySettings.resolve(edicts("realm.calamities.winter-is-coming.delay-millis: -1")));
        assertEquals(DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING, ex.diagnostic().code());
    }

    @Test
    void winterDelayMillisZeroIsAllowed() {
        CalamitySettings settings = CalamitySettings.resolve(
                edicts("realm.calamities.winter-is-coming.delay-millis: 0"));
        assertEquals(0L, settings.winterDelayMillis());
    }

    @Test
    void winterRampMillisFromEdicts() {
        CalamitySettings settings = CalamitySettings.resolve(
                edicts("realm.calamities.winter-is-coming.ramp-millis: 1000"));
        assertEquals(1000L, settings.winterRampMillis());
    }

    // -------------------------------------------------------------------------
    // Ramp math
    // -------------------------------------------------------------------------

    @Test
    void rampFactorIsZeroAtBoot() throws Throwable {
        // Boot clock and call clock are identical -> elapsed = 0 -> ramp = 0.
        Instant bootNow = Instant.parse("2024-01-01T00:00:00Z");
        Clock fixed = Clock.fixed(bootNow, ZoneOffset.UTC);

        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");

        CalamityEngine engine = new CalamityEngine(42L, fixed, edicts(""), new Diagnostics());
        Interception chain = engine.createChain(WinterTarget.class, "Winter Target");
        Method method = WinterTarget.class.getMethod("work");
        WinterTarget target = new WinterTarget();

        long start = System.nanoTime();
        chain.invoke(new Invocation(target, method, new Object[0]));
        long elapsed = (System.nanoTime() - start) / 1_000_000L;

        // No sleep at ramp=0 -> should complete promptly.
        assertTrue(elapsed < 200, "ramp=0 should not sleep, took " + elapsed + " ms");
        List<CalamityLedger.Entry> entries = filterWinter(engine.ledger().entries());
        assertEquals(1, entries.size());
        assertEquals(CalamityLedger.Outcome.RAMPED, entries.get(0).outcome());
        assertTrue(entries.get(0).detail().contains("rampFactor=0.0000"), entries.get(0).detail());
        assertTrue(entries.get(0).detail().contains("effectiveDelay=0 ms"), entries.get(0).detail());
    }

    @Test
    void rampFactorIsHalfAtHalfElapsed() throws Throwable {
        // Boot at T0, call at T0 + 500ms with rampMillis=1000 -> ramp=0.5
        Instant bootNow = Instant.parse("2024-01-01T00:00:00Z");
        Instant callNow = bootNow.plusMillis(500);
        Clock bootClock = Clock.fixed(bootNow, ZoneOffset.UTC);
        Clock callClock = Clock.fixed(callNow, ZoneOffset.UTC);

        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");

        // Use boot clock at boot but call with the call clock.
        // We build the interceptor directly to control the clock.
        BoundedCalamityLedger ledger = new BoundedCalamityLedger(1000);
        CalamityCallCounters counters = new CalamityCallCounters();

        WinterInterceptor interceptor = new WinterInterceptor(
                42L, 1.0, 1000L, 60L, 5000L, bootNow, WinterTarget.class, "Winter Target",
                counters, TerminalInterception.INSTANCE, ledger, callClock);

        Method method = WinterTarget.class.getMethod("work");
        WinterTarget target = new WinterTarget();

        long start = System.nanoTime();
        interceptor.invoke(new Invocation(target, method, new Object[0]));
        long elapsed = (System.nanoTime() - start) / 1_000_000L;

        // rampFactor=0.5, effectiveDelay=round(60*0.5)=30ms
        assertTrue(elapsed >= 20, "half-ramp should sleep ~30ms, took " + elapsed + " ms");
        assertTrue(elapsed < 500, "sleep should not be excessively long, took " + elapsed + " ms");

        List<CalamityLedger.Entry> entries = ledger.entries();
        assertEquals(1, entries.size());
        assertTrue(entries.get(0).detail().contains("rampFactor=0.5000"), entries.get(0).detail());
        assertTrue(entries.get(0).detail().contains("effectiveDelay=30 ms"), entries.get(0).detail());
    }

    @Test
    void rampFactorIsOneAtFullElapsed() throws Throwable {
        Instant bootNow = Instant.parse("2024-01-01T00:00:00Z");
        Instant callNow = bootNow.plusMillis(1000);

        BoundedCalamityLedger ledger = new BoundedCalamityLedger(1000);
        CalamityCallCounters counters = new CalamityCallCounters();

        WinterInterceptor interceptor = new WinterInterceptor(
                42L, 1.0, 1000L, 60L, 5000L, bootNow, WinterTarget.class, "Winter Target",
                counters, TerminalInterception.INSTANCE, ledger, Clock.fixed(callNow, ZoneOffset.UTC));

        Method method = WinterTarget.class.getMethod("work");
        interceptor.invoke(new Invocation(new WinterTarget(), method, new Object[0]));

        List<CalamityLedger.Entry> entries = ledger.entries();
        assertTrue(entries.get(0).detail().contains("rampFactor=1.0000"), entries.get(0).detail());
        assertTrue(entries.get(0).detail().contains("effectiveDelay=60 ms"), entries.get(0).detail());
    }

    @Test
    void clockBackwardsYieldsElapsedZero() throws Throwable {
        Instant bootNow = Instant.parse("2024-01-01T00:00:00Z");
        // Call clock is before boot
        Instant callNow = bootNow.minusMillis(5000);

        BoundedCalamityLedger ledger = new BoundedCalamityLedger(1000);
        CalamityCallCounters counters = new CalamityCallCounters();

        WinterInterceptor interceptor = new WinterInterceptor(
                42L, 1.0, 1000L, 60L, 5000L, bootNow, WinterTarget.class, "Winter Target",
                counters, TerminalInterception.INSTANCE, ledger, Clock.fixed(callNow, ZoneOffset.UTC));

        Method method = WinterTarget.class.getMethod("work");
        interceptor.invoke(new Invocation(new WinterTarget(), method, new Object[0]));

        List<CalamityLedger.Entry> entries = ledger.entries();
        assertTrue(entries.get(0).detail().contains("rampFactor=0.0000"), entries.get(0).detail());
        assertTrue(entries.get(0).detail().contains("effectiveDelay=0 ms"), entries.get(0).detail());
    }

    @Test
    void severityScalesWinterEffect() throws Throwable {
        Instant bootNow = Instant.parse("2024-01-01T00:00:00Z");
        // At full ramp with severity 0.5, winterEffectFactor = 0.5
        Instant callNow = bootNow.plusMillis(10000); // well past ramp
        BoundedCalamityLedger ledger = new BoundedCalamityLedger(1000);
        CalamityCallCounters counters = new CalamityCallCounters();

        WinterInterceptor interceptor = new WinterInterceptor(
                42L, 0.5, 1000L, 60L, 5000L, bootNow, WinterTarget.class, "Winter Target",
                counters, TerminalInterception.INSTANCE, ledger, Clock.fixed(callNow, ZoneOffset.UTC));

        Method method = WinterTarget.class.getMethod("work");
        interceptor.invoke(new Invocation(new WinterTarget(), method, new Object[0]));

        List<CalamityLedger.Entry> entries = ledger.entries();
        // severity=0.5 * rampFactor=1.0 = winterEffectFactor=0.5
        assertTrue(entries.get(0).detail().contains("winterEffectFactor=0.5000"), entries.get(0).detail());
    }

    @Test
    void severityZeroMeansNoDelay() throws Throwable {
        Instant bootNow = Instant.parse("2024-01-01T00:00:00Z");
        Instant callNow = bootNow.plusMillis(10000);

        BoundedCalamityLedger ledger = new BoundedCalamityLedger(1000);
        CalamityCallCounters counters = new CalamityCallCounters();

        WinterInterceptor interceptor = new WinterInterceptor(
                42L, 0.0, 1000L, 60L, 5000L, bootNow, WinterTarget.class, "Winter Target",
                counters, TerminalInterception.INSTANCE, ledger, Clock.fixed(callNow, ZoneOffset.UTC));

        Method method = WinterTarget.class.getMethod("work");
        long start = System.nanoTime();
        interceptor.invoke(new Invocation(new WinterTarget(), method, new Object[0]));
        long elapsed = (System.nanoTime() - start) / 1_000_000L;

        assertTrue(elapsed < 100, "severity=0 should not sleep, took " + elapsed + " ms");
        List<CalamityLedger.Entry> entries = ledger.entries();
        assertTrue(entries.get(0).detail().contains("effectiveDelay=0 ms"), entries.get(0).detail());
        // Even with factor=0, RAMPED entry is still recorded
        assertEquals(CalamityLedger.Outcome.RAMPED, entries.get(0).outcome());
    }

    @Test
    void uncoveredMethodPassesThroughWithoutLedgerEntry() throws Throwable {
        Instant bootNow = Instant.parse("2024-01-01T00:00:00Z");
        Instant callNow = bootNow.plusMillis(5000);
        BoundedCalamityLedger ledger = new BoundedCalamityLedger(1000);
        CalamityCallCounters counters = new CalamityCallCounters();

        WinterInterceptor interceptor = new WinterInterceptor(
                42L, 1.0, 1000L, 60L, 5000L, bootNow, UncoveredTarget.class, "Uncovered Target",
                counters, TerminalInterception.INSTANCE, ledger, Clock.fixed(callNow, ZoneOffset.UTC));

        Method method = UncoveredTarget.class.getMethod("work");
        interceptor.invoke(new Invocation(new UncoveredTarget(), method, new Object[0]));

        assertTrue(ledger.entries().isEmpty(), "uncovered method must not append ledger entries");
    }

    @Test
    void interruptFlagIsRestoredAfterSleep() throws Throwable {
        Instant bootNow = Instant.parse("2024-01-01T00:00:00Z");
        Instant callNow = bootNow.plusMillis(5000);

        BoundedCalamityLedger ledger = new BoundedCalamityLedger(1000);
        CalamityCallCounters counters = new CalamityCallCounters();

        WinterInterceptor interceptor = new WinterInterceptor(
                42L, 1.0, 1000L, 2000L, 5000L, bootNow, WinterTarget.class, "Winter Target",
                counters, TerminalInterception.INSTANCE, ledger, Clock.fixed(callNow, ZoneOffset.UTC));

        Method method = WinterTarget.class.getMethod("work");
        WinterTarget target = new WinterTarget();

        AtomicBoolean interruptedAfter = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicBoolean completed = new AtomicBoolean();

        Thread worker = new Thread(() -> {
            Thread.currentThread().interrupt(); // pre-interrupt
            try {
                interceptor.invoke(new Invocation(target, method, new Object[0]));
                completed.set(true);
            } catch (Throwable t) {
                failure.set(t);
            }
            interruptedAfter.set(Thread.currentThread().isInterrupted());
        }, "winter-interrupt-test");
        worker.start();
        worker.join(10_000);

        assertFalse(worker.isAlive(), "interrupted sleep must not hang");
        assertNull(failure.get(), "unexpected failure: " + failure.get());
        assertTrue(completed.get());
        assertTrue(interruptedAfter.get(), "interrupt flag must be restored");
    }

    @Test
    void winterContextIsSetDuringChainAndClearedAfter() throws Throwable {
        Instant bootNow = Instant.parse("2024-01-01T00:00:00Z");
        Instant callNow = bootNow.plusMillis(1000);

        BoundedCalamityLedger ledger = new BoundedCalamityLedger(1000);
        CalamityCallCounters counters = new CalamityCallCounters();

        double[] capturedFactor = {-99.0};
        Interception probe = inv -> {
            capturedFactor[0] = WinterContext.findFor(WinterTarget.class);
            return "done";
        };

        WinterInterceptor interceptor = new WinterInterceptor(
                42L, 1.0, 1000L, 0L, 5000L, bootNow, WinterTarget.class, "Winter Target",
                counters, probe, ledger, Clock.fixed(callNow, ZoneOffset.UTC));

        Method method = WinterTarget.class.getMethod("work");
        interceptor.invoke(new Invocation(new WinterTarget(), method, new Object[0]));

        // During chain, factor should be ~1.0 (elapsed=ramp=1000ms)
        assertEquals(1.0, capturedFactor[0], 0.001);
        // After chain completes, context is cleared
        assertEquals(-1.0, WinterContext.findFor(WinterTarget.class));
    }

    // -------------------------------------------------------------------------
    // Helpers / fixtures
    // -------------------------------------------------------------------------

    private List<CalamityLedger.Entry> filterWinter(List<CalamityLedger.Entry> entries) {
        return entries.stream().filter(e -> e.calamity() == Calamity.WINTER_IS_COMING).toList();
    }

    private static CalamityEngine newEngine(long seed) {
        return new CalamityEngine(seed, Clock.systemUTC(), edicts(""), new Diagnostics());
    }

    private static Edicts edicts(String yaml) {
        byte[] bytes = yaml.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        ClassLoader loader = new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                if ("realm.yml".equals(name)) {
                    return new ByteArrayInputStream(bytes);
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
        keys.add(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY);
        keys.add(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY);
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }

    @UnderSiege(calamities = Calamity.WINTER_IS_COMING)
    public static class WinterTarget {
        public String work() {
            return "done";
        }
    }

    public static class UncoveredTarget {
        public String work() {
            return "done";
        }
    }
}
