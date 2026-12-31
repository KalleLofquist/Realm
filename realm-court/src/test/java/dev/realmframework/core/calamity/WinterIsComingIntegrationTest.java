package dev.realmframework.core.calamity;

import dev.realmframework.calamities.CalamitySettings;
import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.fixtures.m4winter.WinterConsumerGuild;
import dev.realmframework.fixtures.m4winter.WinterDependencyGuild;
import dev.realmframework.fixtures.m4winter.WinterDragonGuild;
import dev.realmframework.fixtures.m4winter.WinterFixtureKingdom;
import dev.realmframework.fixtures.m4winter.WinterMethodOverrideGuild;
import dev.realmframework.fixtures.m4winter.WinterOnlyGuild;
import dev.realmframework.test.MutableClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for the Winter Is Coming calamity via a live realm booted with
 * a {@link MutableClock} so the ramp can be advanced deterministically.
 */
class WinterIsComingIntegrationTest {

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

    // -------------------------------------------------------------------------
    // Ramp and delay tests
    // -------------------------------------------------------------------------

    @Test
    void atBootRampIsZeroAndNoDelay() {
        // ramp=1000ms, delay=60ms; call at boot -> rampFactor=0 -> effectiveDelay=0
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            WinterOnlyGuild guild = handle.bean(WinterOnlyGuild.class);
            long start = System.nanoTime();
            assertEquals("winter:hello", guild.work("hello"));
            long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
            assertTrue(elapsedMs < 200, "no delay expected at boot, took " + elapsedMs + " ms");

            List<CalamityLedger.Entry> entries = winterEntries(handle.ledger());
            assertEquals(1, entries.size());
            assertTrue(entries.get(0).detail().contains("effectiveDelay=0 ms"),
                    entries.get(0).detail());
            assertTrue(entries.get(0).detail().contains("rampFactor=0.0000"),
                    entries.get(0).detail());
        }
    }

    @Test
    void advanceToHalfRampAddsHalfDelay() {
        // ramp=1000ms, delay=60ms; advance 500ms -> rampFactor=0.5 -> effectiveDelay=30ms
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            clock.advance(Duration.ofMillis(500));
            WinterOnlyGuild guild = handle.bean(WinterOnlyGuild.class);
            guild.work("test");
            List<CalamityLedger.Entry> entries = winterEntries(handle.ledger());
            assertTrue(entries.get(0).detail().contains("rampFactor=0.5000"),
                    entries.get(0).detail());
            assertTrue(entries.get(0).detail().contains("effectiveDelay=30 ms"),
                    entries.get(0).detail());
        }
    }

    @Test
    void advanceToFullRampAddsFullDelay() {
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            clock.advance(Duration.ofSeconds(2)); // past ramp
            WinterOnlyGuild guild = handle.bean(WinterOnlyGuild.class);
            guild.work("test");
            List<CalamityLedger.Entry> entries = winterEntries(handle.ledger());
            assertTrue(entries.get(0).detail().contains("rampFactor=1.0000"),
                    entries.get(0).detail());
            assertTrue(entries.get(0).detail().contains("effectiveDelay=60 ms"),
                    entries.get(0).detail());
        }
    }

    // -------------------------------------------------------------------------
    // Winter + Dragon scaling
    // -------------------------------------------------------------------------

    @Test
    void atBootWinterScalesDragonToZeroSoDragonNeverFires() {
        // dragon probability=1.0 but winter rampFactor=0 -> effective dragon probability=0
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            WinterDragonGuild guild = handle.bean(WinterDragonGuild.class);
            // At boot (ramp=0), winterEffectFactor=0, dragon effective probability=0: never fires
            for (int i = 0; i < 10; i++) {
                assertDoesNotThrow(() -> guild.work("test"),
                        "dragon must not fire when winter ramp=0");
            }
        }
    }

    @Test
    void atFullRampWinterScalesDragonToFullProbabilityAndFiresAtProbabilityOne() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            clock.advance(Duration.ofSeconds(2)); // full ramp
            WinterDragonGuild guild = handle.bean(WinterDragonGuild.class);
            assertThrows(DragonAttackException.class, () -> guild.work("test"),
                    "dragon must fire at full ramp with probability 1.0");
        }
    }

    @Test
    void dragonLedgerEntryIncludesWinterRampNote() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            clock.advance(Duration.ofMillis(500)); // half ramp
            WinterDragonGuild guild = handle.bean(WinterDragonGuild.class);
            try {
                guild.work("test");
            } catch (DragonAttackException ignored) {
                // expected at some points
            }
            List<CalamityLedger.Entry> dragonEntries = handle.ledger().entries().stream()
                    .filter(e -> e.calamity() == Calamity.DRAGON_ATTACK).toList();
            assertFalse(dragonEntries.isEmpty());
            assertTrue(dragonEntries.get(0).detail().contains("winterRamp=0.50"),
                    dragonEntries.get(0).detail());
        }
    }

    // -------------------------------------------------------------------------
    // Global kill switch
    // -------------------------------------------------------------------------

    @Test
    void globalKillSwitchSuppressesWinter() {
        System.setProperty(CalamitySettings.ENABLED_PROPERTY, "false");
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            clock.advance(Duration.ofSeconds(10)); // well past ramp
            WinterOnlyGuild guild = handle.bean(WinterOnlyGuild.class);
            long start = System.nanoTime();
            guild.work("x");
            long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
            assertTrue(elapsedMs < 200, "disabled calamities must not add delay, took " + elapsedMs + " ms");
            assertEquals(0, handle.ledger().count(), "disabled calamities must not log ledger entries");
        }
    }

    // -------------------------------------------------------------------------
    // Severity zero
    // -------------------------------------------------------------------------

    @Test
    void severityZeroMeansEffectFactorIsZeroAndNoDelay() {
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "0.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            clock.advance(Duration.ofSeconds(10)); // ramp would be 1.0, but severity=0
            WinterOnlyGuild guild = handle.bean(WinterOnlyGuild.class);
            long start = System.nanoTime();
            guild.work("x");
            long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
            assertTrue(elapsedMs < 200, "severity=0 should not delay, took " + elapsedMs + " ms");
            List<CalamityLedger.Entry> entries = winterEntries(handle.ledger());
            assertEquals(1, entries.size()); // ledger entry still recorded
            assertTrue(entries.get(0).detail().contains("winterEffectFactor=0.0000"),
                    entries.get(0).detail());
        }
    }

    // -------------------------------------------------------------------------
    // Cross-guild isolation
    // -------------------------------------------------------------------------

    @Test
    void winterContextDoesNotLeakToOtherGuildDependency() {
        // Consumer has WINTER; dependency has only DRAGON_ATTACK.
        // At full ramp, consumer's winter factor=1.0 but dependency dragon should fire at full
        // base probability 1.0 (not scaled by any winter context from consumer).
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            clock.advance(Duration.ofSeconds(10)); // full ramp
            WinterConsumerGuild consumer = handle.bean(WinterConsumerGuild.class);
            // The dependency has DRAGON_ATTACK at probability 1.0; it must fire (not be suppressed
            // by a non-existent winter context on the dependency bean class).
            assertThrows(DragonAttackException.class, () -> consumer.callDependency("test"),
                    "dependency dragon must fire at full base probability regardless of consumer's winter");
        }
    }

    // -------------------------------------------------------------------------
    // Method-level @UnderSiege override
    // -------------------------------------------------------------------------

    @Test
    void methodOverrideWithOnlyDragonDoesNotApplyWinter() {
        // class: {WINTER_IS_COMING, DRAGON_ATTACK}; dragonOnly method: {DRAGON_ATTACK} only
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            // At boot (ramp=0): winter factor=0 -> if winter context was active, dragon would
            // scale to 0 and never fire. But the method override removes winter, so dragon
            // uses base probability 1.0 and must fire.
            WinterMethodOverrideGuild guild = handle.bean(WinterMethodOverrideGuild.class);
            // At boot: no winter context, dragon probability=1.0*1.0=1.0: fires
            assertThrows(DragonAttackException.class, () -> guild.dragonOnly("test"),
                    "dragon must use base probability (not winter-scaled) when method override removes WINTER");
        }
    }

    @Test
    void methodOverrideBothCalamitiesAtBootDoesNotFireDragonDueToWinterRampZero() {
        // class: {WINTER_IS_COMING, DRAGON_ATTACK}; bothCalamities has no override -> class applies
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.0");

        MutableClock clock = MutableClock.at(Instant.parse("2024-01-01T00:00:00Z"), ZoneOffset.UTC);
        try (RealmHandle handle = boot(clock)) {
            WinterMethodOverrideGuild guild = handle.bean(WinterMethodOverrideGuild.class);
            // At boot (ramp=0): winter factor=0 -> dragon effective probability=0: never fires
            for (int i = 0; i < 5; i++) {
                assertDoesNotThrow(() -> guild.bothCalamities("test"),
                        "dragon must be winter-scaled to 0 at boot on the class-level method");
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private List<CalamityLedger.Entry> winterEntries(CalamityLedger ledger) {
        return ledger.entries().stream()
                .filter(e -> e.calamity() == Calamity.WINTER_IS_COMING)
                .toList();
    }

    private static RealmHandle boot(MutableClock clock) {
        return Realm.builder()
                .seed(42L)
                .port(0)
                .banner(Banner.OFF)
                .profiles()
                .clock(clock)
                .establish(WinterFixtureKingdom.class);
    }

    private static List<String> allPropertyKeys() {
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
}
