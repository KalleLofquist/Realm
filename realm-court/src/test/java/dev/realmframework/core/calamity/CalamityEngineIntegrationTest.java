package dev.realmframework.core.calamity;

import dev.realmframework.calamities.CalamitySettings;
import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.m4calamityledger.LedgerFixtureGuild;
import dev.realmframework.fixtures.m4calamityledger.LedgerFixtureKingdom;
import dev.realmframework.test.MutableClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalamityEngineIntegrationTest {

    private static final List<String> PROPERTY_KEYS = allPropertyKeys();
    private final Map<String, String> savedProperties = new LinkedHashMap<>();

    @BeforeEach
    void saveAndClearProperties() {
        savedProperties.clear();
        for (String key : PROPERTY_KEYS) {
            savedProperties.put(key, System.getProperty(key));
            System.clearProperty(key);
        }
    }

    @AfterEach
    void restoreProperties() {
        for (String key : PROPERTY_KEYS) {
            String saved = savedProperties.get(key);
            if (saved == null) {
                System.clearProperty(key);
            } else {
                System.setProperty(key, saved);
            }
        }
    }

    @Test
    void ledgerRecordsMissesAndHitsWithDeterministicFields() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.5");
        Method echo = LedgerFixtureGuild.class.getMethod("echo", String.class);
        String signature = DragonAttack.signatureOf(echo);
        int calls = 200;

        try (RealmHandle handle = boot(42L)) {
            LedgerFixtureGuild guild = handle.bean(LedgerFixtureGuild.class);
            assertSame(handle.ledger(), handle.bean(CalamityLedger.class));
            assertSame(handle.ledger(), guild.ledger());

            List<Boolean> hits = new ArrayList<>();
            for (int i = 0; i < calls; i++) {
                try {
                    assertEquals("echo:x", guild.echo("x"));
                    hits.add(false);
                } catch (DragonAttackException e) {
                    assertEquals(DiagnosticCodes.CAL_DRAGON_ATTACK, e.diagnostic().code());
                    hits.add(true);
                }
            }

            CalamityLedger ledger = handle.ledger();
            assertEquals(calls, ledger.count());
            List<CalamityLedger.Entry> entries = ledger.entries();
            assertEquals(calls, entries.size());
            int hitCount = 0;
            for (int i = 0; i < calls; i++) {
                boolean expectedFire = DragonAttack.fires(42L, signature, i, 0.5);
                assertEquals(expectedFire, hits.get(i), "decision at call " + i);
                CalamityLedger.Entry entry = entries.get(i);
                assertEquals(42L, entry.seed());
                assertEquals(Calamity.DRAGON_ATTACK, entry.calamity());
                assertEquals("Ledger Fixture Guild", entry.guild());
                assertEquals(signature, entry.methodSignature());
                assertEquals(i, entry.callIndex());
                assertEquals(0.5, entry.probability());
                assertEquals(1.0, entry.severity());
                assertEquals(DragonAttack.roll(42L, signature, i), entry.roll());
                assertEquals(expectedFire
                                ? CalamityLedger.Outcome.TRIGGERED
                                : CalamityLedger.Outcome.NOT_TRIGGERED,
                        entry.outcome());
                assertFalse(entry.detail().isBlank());
                if (expectedFire) {
                    hitCount++;
                }
            }
            assertTrue(hitCount > 0 && hitCount < calls,
                    "expected both hits and misses at p=0.5, got " + hitCount + "/" + calls);
        }
    }

    @Test
    void ledgerEntriesUseTheInjectedClock() {
        MutableClock clock = MutableClock.at(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");

        try (RealmHandle handle = boot(42L, clock)) {
            LedgerFixtureGuild guild = handle.bean(LedgerFixtureGuild.class);
            guild.echo("a");
            Instant first = clock.instant();
            clock.advance(Duration.ofSeconds(5));
            guild.echo("b");

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(2, entries.size());
            assertEquals(first, entries.get(0).timestamp());
            assertEquals(first.plusSeconds(5), entries.get(1).timestamp());
        }
    }

    @Test
    void ledgerRemainsReadableAfterClose() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        RealmHandle handle = boot(42L);
        CalamityLedger ledger = handle.ledger();
        try {
            LedgerFixtureGuild guild = handle.bean(LedgerFixtureGuild.class);
            guild.echo("a");
            guild.echo("b");
            assertEquals(2, ledger.count());
        } finally {
            handle.close();
        }

        assertSame(ledger, handle.ledger());
        assertEquals(2, handle.ledger().count());
        assertEquals(2, ledger.entries().size());
        assertThrows(IllegalStateException.class, () -> handle.bean(LedgerFixtureGuild.class));
    }

    @Test
    void globalKillSwitchDisablesDragonEvenAtProbabilityOne() {
        System.setProperty(CalamitySettings.ENABLED_PROPERTY, "false");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(42L)) {
            LedgerFixtureGuild guild = handle.bean(LedgerFixtureGuild.class);
            assertNotEquals(LedgerFixtureGuild.class, guild.getClass(),
                    "besieged Guild is still proxied when calamities are disabled");
            for (int i = 0; i < 20; i++) {
                assertEquals("echo:" + i, guild.echo(String.valueOf(i)));
            }
            assertEquals(0, handle.ledger().count());
            assertTrue(handle.ledger().entries().isEmpty());
        }
    }

    @Test
    void severityZeroDisablesDragonEvenAtProbabilityOne() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "0.0");
        String signature = DragonAttack.signatureOf(LedgerFixtureGuild.class.getMethod("echo", String.class));

        try (RealmHandle handle = boot(42L)) {
            LedgerFixtureGuild guild = handle.bean(LedgerFixtureGuild.class);
            for (int i = 0; i < 20; i++) {
                assertEquals("echo:v", guild.echo("v"));
            }
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(20, entries.size());
            for (int i = 0; i < entries.size(); i++) {
                CalamityLedger.Entry entry = entries.get(i);
                assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entry.outcome());
                assertEquals(1.0, entry.probability());
                assertEquals(0.0, entry.severity());
                assertEquals(DragonAttack.roll(42L, signature, i), entry.roll());
            }
        }
    }

    @Test
    void severityHalfHalvesTheEffectiveProbability() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "0.5");
        String signature = DragonAttack.signatureOf(LedgerFixtureGuild.class.getMethod("echo", String.class));
        int calls = 200;

        try (RealmHandle handle = boot(42L)) {
            LedgerFixtureGuild guild = handle.bean(LedgerFixtureGuild.class);
            List<Boolean> hits = new ArrayList<>();
            for (int i = 0; i < calls; i++) {
                try {
                    guild.echo("x");
                    hits.add(false);
                } catch (DragonAttackException e) {
                    hits.add(true);
                }
            }

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(calls, entries.size());
            int hitCount = 0;
            for (int i = 0; i < calls; i++) {
                double roll = DragonAttack.roll(42L, signature, i);
                boolean expected = DragonAttack.fires(42L, signature, i, 0.5);
                assertEquals(roll < 0.5, expected, "sanity check on the roll helper");
                assertEquals(expected, hits.get(i), "severity 0.5 must halve probability 1.0 to 0.5");
                CalamityLedger.Entry entry = entries.get(i);
                assertEquals(1.0, entry.probability());
                assertEquals(0.5, entry.severity());
                assertEquals(roll, entry.roll());
                assertEquals(expected
                                ? CalamityLedger.Outcome.TRIGGERED
                                : CalamityLedger.Outcome.NOT_TRIGGERED,
                        entry.outcome());
                if (expected) {
                    hitCount++;
                }
            }
            assertTrue(hitCount > 0 && hitCount < calls,
                    "expected both hits and misses at effective p=0.5, got " + hitCount + "/" + calls);
        }
    }

    @Test
    void ledgerCapacityAndOverflowComeFromSettings() {
        System.setProperty(CalamitySettings.LEDGER_CAPACITY_PROPERTY, "3");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");

        try (RealmHandle handle = boot(42L)) {
            LedgerFixtureGuild guild = handle.bean(LedgerFixtureGuild.class);
            for (int i = 0; i < 5; i++) {
                guild.echo("call-" + i);
            }

            CalamityLedger ledger = handle.ledger();
            assertEquals(3, ledger.capacity());
            assertEquals(3, ledger.count());
            assertEquals(2L, ledger.overflowCount());
            assertEquals(List.of(2L, 3L, 4L),
                    ledger.entries().stream().map(CalamityLedger.Entry::callIndex).toList());
        }
    }

    @Test
    void settingsAreReadOnceAtBoot() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.0");

        try (RealmHandle handle = boot(42L)) {
            System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
            System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "0.0");

            LedgerFixtureGuild guild = handle.bean(LedgerFixtureGuild.class);
            DragonAttackException e = assertThrows(DragonAttackException.class, () -> guild.echo("once"));
            assertEquals(DiagnosticCodes.CAL_DRAGON_ATTACK, e.diagnostic().code());
            assertEquals(1, handle.ledger().count());
            CalamityLedger.Entry entry = handle.ledger().entries().get(0);
            assertEquals(1.0, entry.probability());
            assertEquals(1.0, entry.severity());
            assertEquals(CalamityLedger.Outcome.TRIGGERED, entry.outcome());
        }
    }

    @Test
    void edictProfileSuppliesCalamitySettings() {
        try (RealmHandle handle = bootWithProfiles(42L, "calamities")) {
            LedgerFixtureGuild guild = handle.bean(LedgerFixtureGuild.class);
            try {
                guild.echo("from-profile");
            } catch (DragonAttackException ignored) {
                // Either outcome is fine; the ledger records the decision in both cases.
            }
            CalamityLedger ledger = handle.ledger();
            assertEquals(7, ledger.capacity());
            assertEquals(1, ledger.count());
            CalamityLedger.Entry entry = ledger.entries().get(0);
            assertEquals(0.25, entry.probability());
            assertEquals(0.5, entry.severity());
        }
    }

    @Test
    void systemPropertyOverridesEdictProfileSetting() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.0");

        try (RealmHandle handle = bootWithProfiles(42L, "calamities")) {
            LedgerFixtureGuild guild = handle.bean(LedgerFixtureGuild.class);
            assertThrows(DragonAttackException.class, () -> guild.echo("forced"));
            CalamityLedger.Entry entry = handle.ledger().entries().get(0);
            assertEquals(1.0, entry.probability());
            assertEquals(1.0, entry.severity());
            assertEquals(CalamityLedger.Outcome.TRIGGERED, entry.outcome());
        }
    }

    @Test
    void invalidSettingsFailBootWithExpectedDiagnostics() {
        assertBootFailure(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.5",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.severityProperty(Calamity.PLAGUE), "loud",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.LEDGER_CAPACITY_PROPERTY, "0",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "-1",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.ENABLED_PROPERTY, "maybe",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(DragonAttack.PROBABILITY_PROPERTY, "2.0",
                DiagnosticCodes.CFG_INVALID_PROBABILITY);
    }

    @Test
    void calamityLedgerIsProvidedBeanExcludedFromContainerViews() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");

        try (RealmHandle handle = boot(42L)) {
            Container container = ((RealmRuntime) handle).container();
            CalamityLedger ledger = handle.ledger();

            // Provided bean is reachable via handle.ledger() and handle.bean(CalamityLedger.class).
            assertSame(ledger, handle.bean(CalamityLedger.class),
                    "handle.bean(CalamityLedger.class) must return the ledger");
            assertSame(ledger, container.get(CalamityLedger.class),
                    "container.get(CalamityLedger.class) must return the ledger");

            // Provided beans are excluded from all container views.
            assertTrue(container.beanTypes().stream().noneMatch(t -> t == CalamityLedger.class),
                    "CalamityLedger must not appear in beanTypes(): " + container.beanTypes());
            assertTrue(container.definitions().stream().noneMatch(d -> d.type() == CalamityLedger.class),
                    "CalamityLedger must not appear in definitions(): " + container.definitions());
            assertTrue(container.beans().stream().noneMatch(b -> b.type() == CalamityLedger.class),
                    "CalamityLedger must not appear in beans(): " + container.beans());
        }
    }

    private static void assertBootFailure(String key, String value, String expectedCode) {
        System.setProperty(key, value);
        try {
            RealmDispute dispute = assertThrows(RealmDispute.class, () -> boot(42L));
            RealmDiagnostic diagnostic = dispute.diagnostic();
            assertEquals(expectedCode, diagnostic.code());
            assertEquals(Severity.ERROR, diagnostic.severity());
            assertFalse(diagnostic.technical().isBlank());
            assertFalse(diagnostic.medieval().isBlank());
            assertFalse(diagnostic.remedy().isBlank());
        } finally {
            System.clearProperty(key);
        }
    }

    private static RealmHandle boot(long seed) {
        return Realm.builder()
                .seed(seed)
                .port(0)
                .banner(Banner.OFF)
                .profiles()
                .establish(LedgerFixtureKingdom.class);
    }

    private static RealmHandle boot(long seed, Clock clock) {
        return Realm.builder()
                .seed(seed)
                .port(0)
                .banner(Banner.OFF)
                .profiles()
                .clock(clock)
                .establish(LedgerFixtureKingdom.class);
    }

    private static RealmHandle bootWithProfiles(long seed, String... profiles) {
        return Realm.builder()
                .seed(seed)
                .port(0)
                .banner(Banner.OFF)
                .profiles(profiles)
                .establish(LedgerFixtureKingdom.class);
    }

    private static List<String> allPropertyKeys() {
        List<String> keys = new ArrayList<>();
        keys.add(CalamitySettings.ENABLED_PROPERTY);
        keys.add(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY);
        keys.add(CalamitySettings.LEDGER_CAPACITY_PROPERTY);
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }
}
