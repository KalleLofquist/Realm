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
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class KingsMadnessChainTest {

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
    void kingsMadnessProbabilityDefaultIsOne() {
        CalamitySettings settings = CalamitySettings.resolve(edicts(""));
        assertEquals(1.0, settings.kingsMadnessProbability());
    }

    @Test
    void kingsMadnessProbabilityFromEdicts() {
        CalamitySettings settings = CalamitySettings.resolve(
                edicts("realm.calamities.kings-madness.probability: 0.5"));
        assertEquals(0.5, settings.kingsMadnessProbability());
    }

    @Test
    void kingsMadnessProbabilityFromSystemProperty() {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "0.25");
        CalamitySettings settings = CalamitySettings.resolve(edicts(""));
        assertEquals(0.25, settings.kingsMadnessProbability());
    }

    @Test
    void kingsMadnessProbabilityBelowZeroFailsBoot() {
        RealmDispute ex = assertThrows(RealmDispute.class, () ->
                CalamitySettings.resolve(
                        edicts("realm.calamities.kings-madness.probability: -0.1")));
        assertEquals(DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING, ex.diagnostic().code());
    }

    @Test
    void kingsMadnessProbabilityAboveOneFailsBoot() {
        RealmDispute ex = assertThrows(RealmDispute.class, () ->
                CalamitySettings.resolve(
                        edicts("realm.calamities.kings-madness.probability: 1.1")));
        assertEquals(DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING, ex.diagnostic().code());
    }

    @Test
    void kingsMadnessProbabilityAboveOneFromPropertyFailsBoot() {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "2.0");
        RealmDispute ex = assertThrows(RealmDispute.class, () ->
                CalamitySettings.resolve(edicts("")));
        assertEquals(DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING, ex.diagnostic().code());
    }

    // -------------------------------------------------------------------------
    // Global kill switch
    // -------------------------------------------------------------------------

    @Test
    void killSwitchDisablesChain() throws Throwable {
        System.setProperty(CalamitySettings.ENABLED_PROPERTY, "false");
        Clock fixed = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        CalamityEngine engine = new CalamityEngine(42L, fixed, edicts(""), new Diagnostics());
        Interception chain = engine.createChain(MadnessTarget.class, "Madness Target");
        // With kill switch, chain is terminal only — invoke returns without ledger entries.
        Method method = MadnessTarget.class.getMethod("work");
        chain.invoke(new Invocation(new MadnessTarget(), method, new Object[0]));
        assertTrue(engine.ledger().entries().isEmpty());
    }

    // -------------------------------------------------------------------------
    // NOT_TRIGGERED when probability 0
    // -------------------------------------------------------------------------

    @Test
    void probabilityZeroNeverTriggersAndRecordsNotTriggered() throws Throwable {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "0.0");
        // Set all other calamities to 0 so only Madness entries appear
        disableAllOtherCalamities();

        Clock fixed = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        CalamityEngine engine = new CalamityEngine(42L, fixed, edicts(""), new Diagnostics());
        Interception chain = engine.createChain(MadnessTarget.class, "Madness Target");
        Method method = MadnessTarget.class.getMethod("work");

        for (int i = 0; i < 5; i++) {
            chain.invoke(new Invocation(new MadnessTarget(), method, new Object[0]));
        }

        List<CalamityLedger.Entry> madnessEntries = madnessEntries(engine.ledger().entries());
        assertEquals(5, madnessEntries.size());
        madnessEntries.forEach(e ->
                assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, e.outcome(),
                        "all calls should be NOT_TRIGGERED at probability 0"));
    }

    // -------------------------------------------------------------------------
    // SELECTED when probability 1.0
    // -------------------------------------------------------------------------

    @Test
    void probabilityOneAlwaysSelectsACalamity() throws Throwable {
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "1.0");
        disableAllOtherCalamities();

        Clock fixed = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        CalamityEngine engine = new CalamityEngine(42L, fixed, edicts(""), new Diagnostics());
        Interception chain = engine.createChain(MadnessTarget.class, "Madness Target");
        Method method = MadnessTarget.class.getMethod("work");

        for (int i = 0; i < 6; i++) {
            chain.invoke(new Invocation(new MadnessTarget(), method, new Object[0]));
        }

        List<CalamityLedger.Entry> madnessEntries = madnessEntries(engine.ledger().entries());
        assertEquals(6, madnessEntries.size());
        madnessEntries.forEach(e ->
                assertEquals(CalamityLedger.Outcome.SELECTED, e.outcome(),
                        "all calls should be SELECTED at probability 1.0"));
    }

    // -------------------------------------------------------------------------
    // Deterministic selection: same seed/signature/index → same calamity
    // -------------------------------------------------------------------------

    @Test
    void selectionIsDeterministic() {
        long seed = 12345L;
        String sig = "work()";
        // Same inputs must produce the same calamity.
        Calamity first = KingsMadness.select(seed, sig, 0);
        for (int i = 0; i < 10; i++) {
            assertEquals(first, KingsMadness.select(seed, sig, 0));
        }
    }

    @Test
    void differentCallIndicesCanSelectAllSixCalamities() {
        // Run enough calls to verify all 6 calamities appear in the selection pool.
        long seed = 999L;
        String sig = "doWork()void";
        Set<Calamity> seen = EnumSet.noneOf(Calamity.class);
        for (int i = 0; i < 1000; i++) {
            seen.add(KingsMadness.select(seed, sig, i));
        }
        assertEquals(6, seen.size(), "all six non-King's-Madness calamities should be selectable");
        assertFalse(seen.contains(Calamity.KINGS_MADNESS), "King's Madness must not select itself");
    }

    @Test
    void selectableCalamitiesDoesNotContainKingsMadness() {
        assertFalse(KingsMadness.SELECTABLE_CALAMITIES.contains(Calamity.KINGS_MADNESS));
        assertEquals(6, KingsMadness.SELECTABLE_CALAMITIES.size());
    }

    // -------------------------------------------------------------------------
    // Delegation: selected calamity records its own entry
    // -------------------------------------------------------------------------

    @Test
    void selectedCalamityAlsoRecordsLedgerEntry() throws Throwable {
        // Madness probability 1.0, dragon probability 1.0 (severity 1.0), all others disabled.
        System.setProperty(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY, "1.0");
        disableAllOtherCalamities();
        // But keep dragon probability 1.0
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.0");

        Clock fixed = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        CalamityEngine engine = new CalamityEngine(42L, fixed, edicts(""), new Diagnostics());
        Interception chain = engine.createChain(MadnessTarget.class, "Madness Target");
        Method method = MadnessTarget.class.getMethod("work");

        // Run enough calls so King's Madness selects DRAGON_ATTACK at least once.
        // With seed=42, run 6 calls (all 6 calamities will be selected with probability 1.0).
        int dragonSelected = 0;
        for (int i = 0; i < 6; i++) {
            Calamity selected = KingsMadness.select(42L, DragonAttack.signatureOf(method), i);
            if (selected == Calamity.DRAGON_ATTACK) {
                dragonSelected++;
                // This call should throw DragonAttackException.
                assertThrows(dev.realmframework.core.DragonAttackException.class,
                        () -> chain.invoke(new Invocation(new MadnessTarget(), method, new Object[0])));
                // Ledger should have SELECTED + TRIGGERED entries.
                List<CalamityLedger.Entry> entries = engine.ledger().entries();
                boolean hasSelected = entries.stream().anyMatch(e ->
                        e.calamity() == Calamity.KINGS_MADNESS && e.outcome() == CalamityLedger.Outcome.SELECTED);
                boolean hasTriggered = entries.stream().anyMatch(e ->
                        e.calamity() == Calamity.DRAGON_ATTACK && e.outcome() == CalamityLedger.Outcome.TRIGGERED);
                assertTrue(hasSelected, "SELECTED entry must exist in ledger");
                assertTrue(hasTriggered, "TRIGGERED dragon entry must exist in ledger");
            } else {
                try {
                    chain.invoke(new Invocation(new MadnessTarget(), method, new Object[0]));
                } catch (Exception ignored) {
                    // Other calamities may also throw; that's fine.
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static List<CalamityLedger.Entry> madnessEntries(List<CalamityLedger.Entry> all) {
        return all.stream().filter(e -> e.calamity() == Calamity.KINGS_MADNESS).toList();
    }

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

    private static Edicts edicts(String yaml) {
        byte[] bytes = yaml.getBytes(StandardCharsets.UTF_8);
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
        keys.add(CalamitySettings.KINGS_MADNESS_PROBABILITY_PROPERTY);
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }

    @UnderSiege(calamities = {
            Calamity.KINGS_MADNESS, Calamity.DRAGON_ATTACK, Calamity.PLAGUE,
            Calamity.PEASANT_REBELLION, Calamity.FAMINE, Calamity.BANDIT_RAID,
            Calamity.WINTER_IS_COMING
    })
    public static class MadnessTarget {
        public String work() {
            return "done";
        }
    }
}
