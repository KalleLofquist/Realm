package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.config.EdictsLoader;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BanditSettingsTest {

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
    void defaultsMatchTheDocumentedBanditSettings() {
        CalamitySettings settings = CalamitySettings.resolve(edicts(""));

        assertEquals("realm.calamities.bandit-raid.probability",
                CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY);
        assertEquals("realm.calamities.bandit-raid.probability", BanditRaid.PROBABILITY_PROPERTY);
        assertEquals(0.05, BanditRaid.DEFAULT_PROBABILITY);
        assertEquals(0.05, settings.banditRaidProbability());
        assertEquals(1.0, settings.severity(Calamity.BANDIT_RAID));
        assertEquals(0.05, BanditRaid.effectiveProbability(settings.banditRaidProbability(),
                settings.severity(Calamity.BANDIT_RAID)));
    }

    @Test
    void edictsSupplyBanditProbabilityAndSeverityScalesTheEffectiveProbability() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    bandit-raid:
                      probability: 0.4
                      severity: 0.5
                """);

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertEquals(0.4, settings.banditRaidProbability());
        assertEquals(0.5, settings.severity(Calamity.BANDIT_RAID));
        assertEquals(0.2, BanditRaid.effectiveProbability(settings.banditRaidProbability(),
                settings.severity(Calamity.BANDIT_RAID)));
    }

    @Test
    void systemPropertiesTakePrecedenceOverEdictsForBanditRaid() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    bandit-raid:
                      probability: 0.4
                      severity: 0.5
                """);
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "0.9");
        System.setProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "0.25");

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertEquals(0.9, settings.banditRaidProbability());
        assertEquals(0.25, settings.severity(Calamity.BANDIT_RAID));
    }

    @Test
    void blankSystemPropertiesFallBackToEdictsThenDefaults() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    bandit-raid:
                      probability: 0.3
                """);
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "  ");
        System.setProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "\t");

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertEquals(0.3, settings.banditRaidProbability());
        assertEquals(1.0, settings.severity(Calamity.BANDIT_RAID));
    }

    @Test
    void effectiveProbabilityIsBaseTimesSeverityClampedToUnitInterval() {
        assertEquals(0.0, BanditRaid.effectiveProbability(0.0, 1.0));
        assertEquals(0.0, BanditRaid.effectiveProbability(1.0, 0.0));
        assertEquals(0.05, BanditRaid.effectiveProbability(0.05, 1.0));
        assertEquals(0.25, BanditRaid.effectiveProbability(0.5, 0.5));
        assertEquals(0.9, BanditRaid.effectiveProbability(0.9, 1.0));
        assertEquals(1.0, BanditRaid.effectiveProbability(2.0, 1.0));
        assertEquals(1.0, BanditRaid.effectiveProbability(1.0, 2.0));
        assertEquals(0.0, BanditRaid.effectiveProbability(Double.NaN, 1.0));
    }

    @Test
    void invalidBanditSystemPropertiesFailWithCfg006() {
        assertInvalidSystemProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "-0.1");
        assertInvalidSystemProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.1");
        assertInvalidSystemProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "NaN");
        assertInvalidSystemProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "Infinity");
        assertInvalidSystemProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "often");
        assertInvalidSystemProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "1.5");
        assertInvalidSystemProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "-0.01");
    }

    @Test
    void invalidBanditEdictsFailWithCfg006() {
        assertInvalidEdict("""
                realm:
                  calamities:
                    bandit-raid:
                      probability: 1.5
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    bandit-raid:
                      probability: -1
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    bandit-raid:
                      probability: quietly
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    bandit-raid:
                      probability:
                        - 0.5
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    bandit-raid:
                      severity: 2.0
                """);
    }

    @Test
    void banditSettingsAreReadOnceAndImmutable() {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "0.2");
        System.setProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "0.75");

        CalamitySettings settings = CalamitySettings.resolve(edicts(""));

        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "0.9");
        System.setProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "0.1");

        assertEquals(0.2, settings.banditRaidProbability());
        assertEquals(0.75, settings.severity(Calamity.BANDIT_RAID));
    }

    private static void assertInvalidSystemProperty(String key, String value) {
        System.setProperty(key, value);
        try {
            RealmDispute dispute = assertThrows(RealmDispute.class,
                    () -> CalamitySettings.resolve(edicts("")));
            assertCfg006(dispute, key);
        } finally {
            System.clearProperty(key);
        }
    }

    private static void assertInvalidEdict(String yaml) {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> CalamitySettings.resolve(edicts(yaml)));
        assertCfg006(dispute, null);
    }

    private static void assertCfg006(RealmDispute dispute, String expectedKey) {
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertFalse(diagnostic.technical().isBlank(), "technical must not be blank");
        assertFalse(diagnostic.medieval().isBlank(), "medieval must not be blank");
        assertFalse(diagnostic.remedy().isBlank(), "remedy must not be blank");
        if (expectedKey != null) {
            assertTrue(diagnostic.technical().contains(expectedKey),
                    "technical should name the key: " + diagnostic.technical());
        }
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
        keys.add(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY);
        keys.add(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.FAMINE_CAPACITY_PROPERTY);
        keys.add(CalamitySettings.FAMINE_QUEUE_PROPERTY);
        keys.add(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY);
        keys.add(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY);
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }
}
