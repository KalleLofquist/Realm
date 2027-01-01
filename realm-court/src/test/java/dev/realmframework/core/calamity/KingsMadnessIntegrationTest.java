package dev.realmframework.core.calamity;

import dev.realmframework.calamities.CalamitySettings;
import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.calamities.KingsMadness;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.FamineException;
import dev.realmframework.core.PeasantRebellionException;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.fixtures.m4madness.MadnessFixtureGuild;
import dev.realmframework.fixtures.m4madness.MadnessFixtureKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for the King's Madness calamity via a live realm.
 */
class KingsMadnessIntegrationTest {

    private static final long SEED = 42L;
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
    // Madness probability 0: not triggered, normal chain runs
    // -------------------------------------------------------------------------

    @Test
    void madnessProbabilityZeroNeverTriggersAndNormalChainRuns() {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "0.0");
        disableAllOtherCalamities();

        try (RealmHandle handle = boot()) {
            MadnessFixtureGuild guild = handle.bean(MadnessFixtureGuild.class);
            for (int i = 0; i < 5; i++) {
                assertEquals("done:x", guild.invoke("x"));
            }
            List<CalamityLedger.Entry> madnessEntries = handle.ledger().entries().stream()
                    .filter(e -> e.calamity() == Calamity.KINGS_MADNESS).toList();
            assertEquals(5, madnessEntries.size());
            madnessEntries.forEach(e -> assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, e.outcome()));
        }
    }

    // -------------------------------------------------------------------------
    // Madness selects Dragon: HTTP 503 DragonAttackException
    // -------------------------------------------------------------------------

    @Test
    void madnessDelegatingToDragonThrowsDragonAttackException() throws NoSuchMethodException {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "1.0");
        disableAllOtherCalamities();
        // Keep dragon probability 1.0 (severity 1.0) so it fires when selected.
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.0");

        Method method = MadnessFixtureGuild.class.getMethod("invoke", String.class);
        String sig = DragonAttack.signatureOf(method);

        try (RealmHandle handle = boot()) {
            MadnessFixtureGuild guild = handle.bean(MadnessFixtureGuild.class);

            // Find first call index where King's Madness selects DRAGON_ATTACK.
            int dragonCallIndex = -1;
            for (int i = 0; i < 20; i++) {
                if (KingsMadness.select(SEED, sig, i) == Calamity.DRAGON_ATTACK) {
                    dragonCallIndex = i;
                    break;
                }
            }
            assertTrue(dragonCallIndex >= 0, "Dragon must be selected within 20 calls");

            // Advance to that call index (skipping calls that select other calamities).
            for (int i = 0; i < dragonCallIndex; i++) {
                // These calls may throw other exceptions (e.g. PeasantRebellion) — skip them.
                try {
                    guild.invoke("x");
                } catch (Exception ignored) {
                }
            }

            // The dragonCallIndex-th call should throw DragonAttackException.
            assertThrows(DragonAttackException.class, () -> guild.invoke("x"),
                    "dragon selected by madness must throw DragonAttackException");

            // Ledger should have SELECTED + TRIGGERED entries.
            List<CalamityLedger.Entry> all = handle.ledger().entries();
            assertTrue(all.stream().anyMatch(e ->
                    e.calamity() == Calamity.KINGS_MADNESS && e.outcome() == CalamityLedger.Outcome.SELECTED),
                    "SELECTED entry must be in ledger");
            assertTrue(all.stream().anyMatch(e ->
                    e.calamity() == Calamity.DRAGON_ATTACK && e.outcome() == CalamityLedger.Outcome.TRIGGERED),
                    "TRIGGERED dragon entry must be in ledger");
        }
    }

    // -------------------------------------------------------------------------
    // Madness selects Peasant: PeasantRebellionException
    // -------------------------------------------------------------------------

    @Test
    void madnessDelegatingToPeasantThrowsPeasantRebellionException() throws NoSuchMethodException {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "1.0");
        disableAllOtherCalamities();
        // Enable peasant probability 1.0
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.PEASANT_REBELLION), "1.0");

        Method method = MadnessFixtureGuild.class.getMethod("invoke", String.class);
        String sig = DragonAttack.signatureOf(method);

        try (RealmHandle handle = boot()) {
            MadnessFixtureGuild guild = handle.bean(MadnessFixtureGuild.class);

            int peasantCallIndex = -1;
            for (int i = 0; i < 20; i++) {
                if (KingsMadness.select(SEED, sig, i) == Calamity.PEASANT_REBELLION) {
                    peasantCallIndex = i;
                    break;
                }
            }
            assertTrue(peasantCallIndex >= 0, "Peasant must be selected within 20 calls");

            for (int i = 0; i < peasantCallIndex; i++) {
                try { guild.invoke("x"); } catch (Exception ignored) {}
            }

            assertThrows(PeasantRebellionException.class, () -> guild.invoke("x"),
                    "peasant rebellion selected by madness must throw PeasantRebellionException");
        }
    }

    // -------------------------------------------------------------------------
    // Madness selects Famine: ADMITTED (capacity 10, single caller)
    // -------------------------------------------------------------------------

    @Test
    void madnessDelegatingToFamineAdmitsSingleCaller() throws NoSuchMethodException {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "1.0");
        disableAllOtherCalamities();
        // Large famine capacity so single caller is always admitted.
        System.setProperty(CalamitySettings.FAMINE_CAPACITY_PROPERTY, "10");
        System.setProperty(CalamitySettings.severityProperty(Calamity.FAMINE), "1.0");

        Method method = MadnessFixtureGuild.class.getMethod("invoke", String.class);
        String sig = DragonAttack.signatureOf(method);

        try (RealmHandle handle = boot()) {
            MadnessFixtureGuild guild = handle.bean(MadnessFixtureGuild.class);

            int famineCallIndex = -1;
            for (int i = 0; i < 20; i++) {
                if (KingsMadness.select(SEED, sig, i) == Calamity.FAMINE) {
                    famineCallIndex = i;
                    break;
                }
            }
            assertTrue(famineCallIndex >= 0, "Famine must be selected within 20 calls");

            for (int i = 0; i < famineCallIndex; i++) {
                try { guild.invoke("x"); } catch (Exception ignored) {}
            }

            // Single caller → ADMITTED, no exception
            assertDoesNotThrow(() -> guild.invoke("x"),
                    "famine selected by madness with capacity 10 must admit single caller");

            List<CalamityLedger.Entry> famineEntries = handle.ledger().entries().stream()
                    .filter(e -> e.calamity() == Calamity.FAMINE).toList();
            assertTrue(famineEntries.stream().anyMatch(
                    e -> e.outcome() == CalamityLedger.Outcome.ADMITTED),
                    "Famine ADMITTED entry must be in ledger");
        }
    }

    // -------------------------------------------------------------------------
    // Madness selects BANDIT_RAID with no edges: NOT_TRIGGERED
    // -------------------------------------------------------------------------

    @Test
    void madnessDelegatingToBanditRaidWithNoEdgesDoesNotCrash() throws NoSuchMethodException {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "1.0");
        disableAllOtherCalamities();
        // Bandit probability 1.0 but MadnessFixtureGuild has no @Guild dependencies.
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "1.0");

        Method method = MadnessFixtureGuild.class.getMethod("invoke", String.class);
        String sig = DragonAttack.signatureOf(method);

        try (RealmHandle handle = boot()) {
            MadnessFixtureGuild guild = handle.bean(MadnessFixtureGuild.class);

            int banditCallIndex = -1;
            for (int i = 0; i < 20; i++) {
                if (KingsMadness.select(SEED, sig, i) == Calamity.BANDIT_RAID) {
                    banditCallIndex = i;
                    break;
                }
            }
            assertTrue(banditCallIndex >= 0, "Bandit must be selected within 20 calls");

            for (int i = 0; i < banditCallIndex; i++) {
                try { guild.invoke("x"); } catch (Exception ignored) {}
            }

            // No edges → no crash, call succeeds (or throws from some other reason via madness).
            // The bandit outgoing interceptor records NOT_TRIGGERED (no edge cut).
            assertDoesNotThrow(() -> guild.invoke("x"),
                    "bandit raid with no edges must not crash");

            // The bandit delegate records NOT_TRIGGERED (fires=true but no deps).
            List<CalamityLedger.Entry> banditEntries = handle.ledger().entries().stream()
                    .filter(e -> e.calamity() == Calamity.BANDIT_RAID).toList();
            assertTrue(banditEntries.stream().anyMatch(
                    e -> e.outcome() == CalamityLedger.Outcome.NOT_TRIGGERED),
                    "Bandit RAID with no edges must record NOT_TRIGGERED");
        }
    }

    // -------------------------------------------------------------------------
    // Ledger: SELECTED + downstream entry visible
    // -------------------------------------------------------------------------

    @Test
    void ledgerContainsSelectedEntryFollowedByDownstreamEntry() throws NoSuchMethodException {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "1.0");
        disableAllOtherCalamities();

        try (RealmHandle handle = boot()) {
            MadnessFixtureGuild guild = handle.bean(MadnessFixtureGuild.class);
            try { guild.invoke("x"); } catch (Exception ignored) {}

            List<CalamityLedger.Entry> all = handle.ledger().entries();
            // At least one SELECTED entry.
            assertTrue(all.stream().anyMatch(e ->
                    e.calamity() == Calamity.KINGS_MADNESS && e.outcome() == CalamityLedger.Outcome.SELECTED),
                    "SELECTED ledger entry required");
            // At least two entries total (SELECTED + selected calamity's own entry).
            assertTrue(all.size() >= 2, "At least 2 ledger entries expected; got " + all.size());
        }
    }

    // -------------------------------------------------------------------------
    // Madness selects Plague: DELAYED ledger entry
    // -------------------------------------------------------------------------

    @Test
    void madnessDelegatingToPlagueDelaysCallAndRecordsDelayedEntry() throws NoSuchMethodException {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "1.0");
        disableAllOtherCalamities();
        // Enable plague probability 1.0, zero delay (fast test)
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "0");
        System.setProperty(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.PLAGUE), "1.0");

        Method method = MadnessFixtureGuild.class.getMethod("invoke", String.class);
        String sig = DragonAttack.signatureOf(method);

        try (RealmHandle handle = boot()) {
            MadnessFixtureGuild guild = handle.bean(MadnessFixtureGuild.class);

            int plagueCallIndex = -1;
            for (int i = 0; i < 20; i++) {
                if (KingsMadness.select(SEED, sig, i) == Calamity.PLAGUE) {
                    plagueCallIndex = i;
                    break;
                }
            }
            assertTrue(plagueCallIndex >= 0, "Plague must be selectable by King's Madness within 20 calls");

            for (int i = 0; i < plagueCallIndex; i++) {
                try { guild.invoke("x"); } catch (Exception ignored) {}
            }

            // Plague at probability 1.0 must trigger (DELAYED), call succeeds (no exception)
            assertDoesNotThrow(() -> guild.invoke("x"),
                    "plague selected by madness must delay (not throw) the call");

            List<CalamityLedger.Entry> plagueEntries = handle.ledger().entries().stream()
                    .filter(e -> e.calamity() == Calamity.PLAGUE).toList();
            assertTrue(plagueEntries.stream().anyMatch(
                    e -> e.outcome() == CalamityLedger.Outcome.DELAYED),
                    "Plague DELAYED entry must be in ledger when selected by King's Madness; entries: "
                            + plagueEntries);
        }
    }

    // -------------------------------------------------------------------------
    // Madness selects Winter: RAMPED ledger entry
    // -------------------------------------------------------------------------

    @Test
    void madnessDelegatingToWinterRecordsRampedEntry() throws NoSuchMethodException {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "1.0");
        disableAllOtherCalamities();
        // Enable Winter with full ramp (at boot rampFactor=0, delay=0)
        System.setProperty(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY, "1000");
        System.setProperty(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY, "0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "1.0");

        Method method = MadnessFixtureGuild.class.getMethod("invoke", String.class);
        String sig = DragonAttack.signatureOf(method);

        try (RealmHandle handle = boot()) {
            MadnessFixtureGuild guild = handle.bean(MadnessFixtureGuild.class);

            int winterCallIndex = -1;
            for (int i = 0; i < 20; i++) {
                if (KingsMadness.select(SEED, sig, i) == Calamity.WINTER_IS_COMING) {
                    winterCallIndex = i;
                    break;
                }
            }
            assertTrue(winterCallIndex >= 0, "Winter must be selectable by King's Madness within 20 calls");

            for (int i = 0; i < winterCallIndex; i++) {
                try { guild.invoke("x"); } catch (Exception ignored) {}
            }

            // Winter never throws, so call must succeed
            assertDoesNotThrow(() -> guild.invoke("x"),
                    "winter selected by madness must not throw");

            List<CalamityLedger.Entry> winterEntries = handle.ledger().entries().stream()
                    .filter(e -> e.calamity() == Calamity.WINTER_IS_COMING).toList();
            assertTrue(winterEntries.stream().anyMatch(
                    e -> e.outcome() == CalamityLedger.Outcome.RAMPED),
                    "Winter RAMPED entry must be in ledger when selected by King's Madness; entries: "
                            + winterEntries);
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private void disableAllOtherCalamities() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "0.0");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "0.0");
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "0.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING), "0.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.FAMINE), "0.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "0.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.PLAGUE), "0.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.PEASANT_REBELLION), "0.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "0.0");
    }

    private static RealmHandle boot() {
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        return Realm.builder()
                .seed(SEED)
                .port(0)
                .banner(Banner.OFF)
                .profiles()
                .clock(clock)
                .establish(MadnessFixtureKingdom.class);
    }

    private static List<String> allPropertyKeys() {
        List<String> keys = new ArrayList<>();
        keys.add(CalamitySettings.ENABLED_PROPERTY);
        keys.add(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY);
        keys.add(CalamitySettings.LEDGER_CAPACITY_PROPERTY);
        keys.add(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.WINTER_RAMP_MILLIS_PROPERTY);
        keys.add(CalamitySettings.WINTER_DELAY_MILLIS_PROPERTY);
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY);
        keys.add(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.FAMINE_CAPACITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }
}
