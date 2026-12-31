package dev.realmframework.calamities;

import dev.realmframework.core.BanditRaidException;
import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BanditChainTest {

    private static final long SEED = 42L;
    private final Map<String, String> savedProperties = new LinkedHashMap<>();

    @BeforeEach
    void saveAndClearProperties() {
        savedProperties.clear();
        for (String key : List.of(
                CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY,
                CalamitySettings.severityProperty(Calamity.BANDIT_RAID),
                CalamitySettings.ENABLED_PROPERTY)) {
            savedProperties.put(key, System.getProperty(key));
            System.clearProperty(key);
        }
    }

    @AfterEach
    void restoreProperties() {
        for (Map.Entry<String, String> entry : savedProperties.entrySet()) {
            if (entry.getValue() == null) {
                System.clearProperty(entry.getKey());
            } else {
                System.setProperty(entry.getKey(), entry.getValue());
            }
        }
        while (BanditEdgeContext.depth() > 0) {
            BanditEdgeContext.pop();
        }
    }

    @Test
    void outgoingCutAndIncomingGuardFailWithEdgeLedgerDetailAndCleanUp() throws Throwable {
        configureBandit("1.0", "1.0");
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        CalamityEngine engine = newEngine(SEED, clock);
        engine.setDependencyGraph(Map.of(
                FakeConsumerTarget.class, Set.of(FakeDependencyTarget.class),
                FakeNoDepsConsumer.class, Set.of()));
        assertTrue(engine.requiresInterception(FakeConsumerTarget.class));
        assertTrue(engine.requiresInterception(FakeDependencyTarget.class),
                "a bandit-edge dependency target is proxied even without @UnderSiege");
        assertFalse(engine.requiresInterception(FakeUnrelated.class));

        Interception consumerChain = engine.createChain(FakeConsumerTarget.class, "Consumer Guild");
        Interception dependencyChain = engine.createChain(FakeDependencyTarget.class, "Dependency Guild");
        FakeConsumerTarget consumer = new FakeConsumerTarget();
        consumer.dependencyChain = dependencyChain;
        Method callDep = FakeConsumerTarget.class.getMethod("callDep", String.class);
        Method dependencyWork = FakeDependencyTarget.class.getMethod("work", String.class);
        String callSignature = DragonAttack.signatureOf(callDep);
        String depSignature = DragonAttack.signatureOf(dependencyWork);

        BanditRaidException failure = assertThrows(BanditRaidException.class,
                () -> consumerChain.invoke(new Invocation(consumer, callDep, new Object[]{"x"})));
        RealmDiagnostic diagnostic = failure.diagnostic();
        assertEquals(DiagnosticCodes.CAL_BANDIT_RAID, diagnostic.code());
        assertEquals(Severity.WARN, diagnostic.severity());
        assertTrue(diagnostic.medieval().contains("Consumer Guild"), diagnostic.medieval());
        assertTrue(diagnostic.medieval().contains("Fake Dependency Target"), diagnostic.medieval());
        assertTrue(diagnostic.medieval().contains("road between"), diagnostic.medieval());
        assertTrue(diagnostic.remedy().contains("realm.calamities.bandit-raid.probability"),
                diagnostic.remedy());
        assertTrue(diagnostic.remedy().contains("severity"), diagnostic.remedy());
        assertTrue(diagnostic.remedy().contains("road between Guilds was cut"),
                diagnostic.remedy());
        assertEquals(0, BanditEdgeContext.depth(), "the cut context must be cleared after failure");
        assertEquals(null, BanditEdgeContext.findCutTo(FakeDependencyTarget.class));

        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(2, entries.size());
        double outgoingRoll = CalamityRoll.roll(SEED, Calamity.BANDIT_RAID, callSignature, 0L);
        CalamityLedger.Entry outgoing = entries.get(0);
        assertEquals(clock.instant(), outgoing.timestamp());
        assertEquals(SEED, outgoing.seed());
        assertEquals(Calamity.BANDIT_RAID, outgoing.calamity());
        assertEquals("Consumer Guild", outgoing.guild());
        assertEquals(callSignature, outgoing.methodSignature());
        assertEquals(0L, outgoing.callIndex());
        assertEquals(1.0, outgoing.probability());
        assertEquals(1.0, outgoing.severity());
        assertEquals(outgoingRoll, outgoing.roll());
        assertEquals(CalamityLedger.Outcome.EDGE_CUT, outgoing.outcome());
        assertTrue(outgoing.detail().contains("Consumer Guild -> Fake Dependency Target"),
                outgoing.detail());

        CalamityLedger.Entry incoming = entries.get(1);
        assertEquals(clock.instant(), incoming.timestamp());
        assertEquals(SEED, incoming.seed());
        assertEquals(Calamity.BANDIT_RAID, incoming.calamity());
        assertEquals("Dependency Guild", incoming.guild());
        assertEquals(depSignature, incoming.methodSignature());
        assertEquals(0L, incoming.callIndex());
        assertEquals(1.0, incoming.probability());
        assertEquals(1.0, incoming.severity());
        assertEquals(outgoingRoll, incoming.roll());
        assertEquals(CalamityLedger.Outcome.EDGE_CUT, incoming.outcome());
        assertTrue(incoming.detail().contains("Consumer Guild -> Fake Dependency Target"),
                incoming.detail());

        // A direct call to the dependency outside the consumer succeeds with no active cut.
        Method ping = FakeDependencyTarget.class.getMethod("ping");
        assertEquals("pong", dependencyChain.invoke(
                new Invocation(new FakeDependencyTarget(), ping, new Object[0])));
        assertEquals("dep:y", dependencyChain.invoke(
                new Invocation(new FakeDependencyTarget(), dependencyWork, new Object[]{"y"})));
        assertEquals(2, engine.ledger().count(),
                "the incoming guard logs nothing when no edge is cut");

        // An exception inside a covered consumer clears the cut context in finally.
        Method explode = FakeConsumerTarget.class.getMethod("explodeBeforeDep", String.class);
        IllegalStateException boom = assertThrows(IllegalStateException.class,
                () -> consumerChain.invoke(new Invocation(consumer, explode, new Object[]{"z"})));
        assertEquals("boom:z", boom.getMessage());
        assertEquals(0, BanditEdgeContext.depth());
        assertEquals(3, engine.ledger().count());
        CalamityLedger.Entry explodeEntry = engine.ledger().entries().get(2);
        assertEquals(CalamityLedger.Outcome.EDGE_CUT, explodeEntry.outcome());
        assertTrue(explodeEntry.detail().contains("Consumer Guild -> Fake Dependency Target"),
                explodeEntry.detail());
        assertEquals("dep:q", dependencyChain.invoke(
                new Invocation(new FakeDependencyTarget(), dependencyWork, new Object[]{"q"})));

        // An uncovered method on a bandit consumer makes no counter, ledger or context change.
        Method local = FakeConsumerTarget.class.getMethod("local", String.class);
        assertEquals("local:w", consumerChain.invoke(
                new Invocation(consumer, local, new Object[]{"w"})));
        assertEquals(3, engine.ledger().count());
        assertEquals(0, BanditEdgeContext.depth());
    }

    @Test
    void probabilityZeroNeverCutsAndRecordsNotTriggered() throws Throwable {
        configureBandit("0.0", "1.0");
        CalamityEngine engine = newEngine(SEED);
        engine.setDependencyGraph(Map.of(FakeConsumerTarget.class, Set.of(FakeDependencyTarget.class)));
        Interception consumerChain = engine.createChain(FakeConsumerTarget.class, "Consumer Guild");
        Interception dependencyChain = engine.createChain(FakeDependencyTarget.class, "Dependency Guild");
        FakeConsumerTarget consumer = new FakeConsumerTarget();
        consumer.dependencyChain = dependencyChain;
        Method callDep = FakeConsumerTarget.class.getMethod("callDep", String.class);

        assertEquals("consumer->dep:x",
                consumerChain.invoke(new Invocation(consumer, callDep, new Object[]{"x"})));
        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(1, entries.size());
        assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entries.get(0).outcome());
        assertEquals("Consumer Guild", entries.get(0).guild());
        assertEquals(0.0, entries.get(0).probability());
        assertEquals(0, BanditEdgeContext.depth());
    }

    @Test
    void severityZeroDisablesCutsAndSeverityHalfScalesEffectiveProbability() throws Throwable {
        configureBandit("1.0", "0.0");
        CalamityEngine disabled = newEngine(SEED);
        disabled.setDependencyGraph(Map.of(
                FakeConsumerTarget.class, Set.of(FakeDependencyTarget.class)));
        Interception disabledConsumer = disabled.createChain(FakeConsumerTarget.class, "Consumer Guild");
        Interception disabledDep = disabled.createChain(FakeDependencyTarget.class, "Dependency Guild");
        FakeConsumerTarget target = new FakeConsumerTarget();
        target.dependencyChain = disabledDep;
        Method callDep = FakeConsumerTarget.class.getMethod("callDep", String.class);
        for (int i = 0; i < 10; i++) {
            assertEquals("consumer->dep:" + i, disabledConsumer.invoke(
                    new Invocation(target, callDep, new Object[]{String.valueOf(i)})));
        }
        assertEquals(10, disabled.ledger().count());
        for (CalamityLedger.Entry entry : disabled.ledger().entries()) {
            assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entry.outcome());
            assertEquals(0.0, entry.severity());
        }
        assertEquals(0, BanditEdgeContext.depth());

        configureBandit("1.0", "0.5");
        CalamityEngine scaled = newEngine(SEED);
        scaled.setDependencyGraph(Map.of(
                FakeConsumerTarget.class, Set.of(FakeDependencyTarget.class)));
        Interception consumer = scaled.createChain(FakeConsumerTarget.class, "Consumer Guild");
        Interception dependency = scaled.createChain(FakeDependencyTarget.class, "Dependency Guild");
        FakeConsumerTarget consumerTarget = new FakeConsumerTarget();
        consumerTarget.dependencyChain = dependency;
        String signature = DragonAttack.signatureOf(callDep);
        int hits = 0;
        int misses = 0;
        for (int i = 0; i < 100; i++) {
            boolean expectedHit = BanditRaid.fires(SEED, signature, i, 0.5);
            try {
                consumer.invoke(new Invocation(consumerTarget, callDep, new Object[]{"v" + i}));
                assertFalse(expectedHit, "expected a cut at call " + i);
                misses++;
            } catch (BanditRaidException e) {
                assertTrue(expectedHit, "unexpected cut at call " + i);
                hits++;
            }
        }
        assertTrue(hits > 0 && misses > 0, "severity 0.5 should both cut and spare some calls");
        List<CalamityLedger.Entry> outgoing = scaled.ledger().entries().stream()
                .filter(entry -> entry.guild().equals("Consumer Guild")).toList();
        assertEquals(100, outgoing.size());
        for (int i = 0; i < outgoing.size(); i++) {
            CalamityLedger.Entry entry = outgoing.get(i);
            assertEquals(i, entry.callIndex());
            assertEquals(1.0, entry.probability());
            assertEquals(0.5, entry.severity());
            assertEquals(BanditRaid.decide(SEED, signature, i, 0.5).roll(), entry.roll());
            assertEquals(BanditRaid.fires(SEED, signature, i, 0.5)
                            ? CalamityLedger.Outcome.EDGE_CUT
                            : CalamityLedger.Outcome.NOT_TRIGGERED,
                    entry.outcome());
        }
        assertEquals(0, BanditEdgeContext.depth());
    }

    @Test
    void killSwitchReturnsTerminalChainWithNoDecisions() throws Throwable {
        configureBandit("1.0", "1.0");
        System.setProperty(CalamitySettings.ENABLED_PROPERTY, "false");
        CalamityEngine engine = newEngine(SEED);
        engine.setDependencyGraph(Map.of(
                FakeConsumerTarget.class, Set.of(FakeDependencyTarget.class)));
        Interception consumerChain = engine.createChain(FakeConsumerTarget.class, "Consumer Guild");
        assertSame(TerminalInterception.INSTANCE, consumerChain);
        assertEquals(TerminalInterception.INSTANCE,
                engine.createChain(FakeDependencyTarget.class, "Dependency Guild"));
        FakeConsumerTarget consumer = new FakeConsumerTarget();
        consumer.dependencyChain = TerminalInterception.INSTANCE;
        Method callDep = FakeConsumerTarget.class.getMethod("callDep", String.class);
        assertEquals("consumer->dep:x",
                consumerChain.invoke(new Invocation(consumer, callDep, new Object[]{"x"})));
        assertEquals(0, engine.ledger().count());
    }

    @Test
    void consumerWithNoDependenciesRecordsNoCut() throws Throwable {
        configureBandit("1.0", "1.0");
        CalamityEngine engine = newEngine(SEED);
        engine.setDependencyGraph(Map.of(FakeNoDepsConsumer.class, Set.of()));
        Interception chain = engine.createChain(FakeNoDepsConsumer.class, "No Deps Guild");
        FakeNoDepsConsumer consumer = new FakeNoDepsConsumer();
        Method run = FakeNoDepsConsumer.class.getMethod("run", String.class);

        assertEquals("run:x", chain.invoke(new Invocation(consumer, run, new Object[]{"x"})));
        List<CalamityLedger.Entry> entries = engine.ledger().entries();
        assertEquals(1, entries.size());
        CalamityLedger.Entry entry = entries.get(0);
        assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entry.outcome());
        assertNotNull(entry.detail());
        assertTrue(entry.detail().contains("no direct Guild dependency edge"), entry.detail());
        assertEquals(0, BanditEdgeContext.depth());
    }

    private static void configureBandit(String probability, String severity) {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, probability);
        System.setProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), severity);
    }

    private static CalamityEngine newEngine(long seed) {
        return newEngine(seed, Clock.systemUTC());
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

    public static class FakeDependencyTarget {
        public String work(String value) {
            return "dep:" + value;
        }

        public String ping() {
            return "pong";
        }
    }

    public static class FakeUnrelated {
        public String idle() {
            return "idle";
        }
    }

    public static class FakeConsumerTarget {
        Interception dependencyChain;

        private static Method dependencyWork() {
            try {
                return FakeDependencyTarget.class.getMethod("work", String.class);
            } catch (NoSuchMethodException e) {
                throw new AssertionError(e);
            }
        }

        @UnderSiege(calamities = Calamity.BANDIT_RAID)
        public String callDep(String value) {
            try {
                Object result = dependencyChain.invoke(new Invocation(
                        new FakeDependencyTarget(), dependencyWork(), new Object[]{value}));
                return "consumer->" + result;
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable t) {
                throw new RuntimeException(t);
            }
        }

        @UnderSiege(calamities = Calamity.BANDIT_RAID)
        public String explodeBeforeDep(String value) {
            throw new IllegalStateException("boom:" + value);
        }

        public String local(String value) {
            return "local:" + value;
        }
    }

    public static class FakeNoDepsConsumer {
        @UnderSiege(calamities = Calamity.BANDIT_RAID)
        public String run(String value) {
            return "run:" + value;
        }
    }
}
