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

class CalamitySettingsTest {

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
    void defaultsMatchTheDocumentedRails() {
        CalamitySettings settings = CalamitySettings.resolve(edicts(""));

        assertTrue(settings.enabled());
        assertEquals(5_000L, settings.maxDelayMillis());
        assertEquals(10_000, settings.ledgerCapacity());
        assertEquals(0.05, settings.dragonProbability());
        for (Calamity calamity : Calamity.values()) {
            assertEquals(1.0, settings.severity(calamity), "default severity for " + calamity);
        }
    }

    @Test
    void kebabPropertyNamesMatchEveryCalamity() {
        assertEquals("realm.calamities.dragon-attack.severity",
                CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK));
        assertEquals("realm.calamities.plague.severity",
                CalamitySettings.severityProperty(Calamity.PLAGUE));
        assertEquals("realm.calamities.peasant-rebellion.severity",
                CalamitySettings.severityProperty(Calamity.PEASANT_REBELLION));
        assertEquals("realm.calamities.famine.severity",
                CalamitySettings.severityProperty(Calamity.FAMINE));
        assertEquals("realm.calamities.bandit-raid.severity",
                CalamitySettings.severityProperty(Calamity.BANDIT_RAID));
        assertEquals("realm.calamities.winter-is-coming.severity",
                CalamitySettings.severityProperty(Calamity.WINTER_IS_COMING));
        assertEquals("realm.calamities.kings-madness.severity",
                CalamitySettings.severityProperty(Calamity.KINGS_MADNESS));
    }

    @Test
    void edictsSupplyAllSettings() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    enabled: false
                    max-delay-millis: 250
                    ledger:
                      capacity: 50
                    dragon-attack:
                      probability: 0.25
                      severity: 0.5
                    plague:
                      severity: 0.0
                    winter-is-coming:
                      severity: 0.75
                """);

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertFalse(settings.enabled());
        assertEquals(250L, settings.maxDelayMillis());
        assertEquals(50, settings.ledgerCapacity());
        assertEquals(0.25, settings.dragonProbability());
        assertEquals(0.5, settings.severity(Calamity.DRAGON_ATTACK));
        assertEquals(0.0, settings.severity(Calamity.PLAGUE));
        assertEquals(0.75, settings.severity(Calamity.WINTER_IS_COMING));
        assertEquals(1.0, settings.severity(Calamity.FAMINE));
    }

    @Test
    void systemPropertiesTakePrecedenceOverEdicts() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    enabled: true
                    max-delay-millis: 100
                    ledger:
                      capacity: 50
                    dragon-attack:
                      probability: 0.25
                      severity: 0.5
                """);
        System.setProperty(CalamitySettings.ENABLED_PROPERTY, "false");
        System.setProperty(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "900");
        System.setProperty(CalamitySettings.LEDGER_CAPACITY_PROPERTY, "10");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.9");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "0.75");

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertFalse(settings.enabled());
        assertEquals(900L, settings.maxDelayMillis());
        assertEquals(10, settings.ledgerCapacity());
        assertEquals(0.9, settings.dragonProbability());
        assertEquals(0.75, settings.severity(Calamity.DRAGON_ATTACK));
    }

    @Test
    void blankSystemPropertyFallsBackToEdictsThenDefault() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    enabled: false
                    ledger:
                      capacity: 25
                    dragon-attack:
                      probability: 0.4
                      severity: 0.6
                """);
        System.setProperty(CalamitySettings.ENABLED_PROPERTY, "   ");
        System.setProperty(CalamitySettings.LEDGER_CAPACITY_PROPERTY, "");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, " ");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "\t");

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertFalse(settings.enabled());
        assertEquals(25, settings.ledgerCapacity());
        assertEquals(0.4, settings.dragonProbability());
        assertEquals(0.6, settings.severity(Calamity.DRAGON_ATTACK));
        assertEquals(5_000L, settings.maxDelayMillis(), "absent key falls back to the default");
    }

    @Test
    void invalidSystemPropertySettingsFailWithCfg006() {
        assertInvalidSystemProperty(CalamitySettings.ENABLED_PROPERTY, "maybe");
        assertInvalidSystemProperty(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "-1");
        assertInvalidSystemProperty(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "abc");
        assertInvalidSystemProperty(CalamitySettings.LEDGER_CAPACITY_PROPERTY, "0");
        assertInvalidSystemProperty(CalamitySettings.LEDGER_CAPACITY_PROPERTY, "-5");
        assertInvalidSystemProperty(CalamitySettings.LEDGER_CAPACITY_PROPERTY, "many");
        assertInvalidSystemProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "1.5");
        assertInvalidSystemProperty(CalamitySettings.severityProperty(Calamity.PLAGUE), "-0.1");
        assertInvalidSystemProperty(CalamitySettings.severityProperty(Calamity.FAMINE), "NaN");
        assertInvalidSystemProperty(CalamitySettings.severityProperty(Calamity.KINGS_MADNESS), "Infinity");
        assertInvalidSystemProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "loud");
    }

    @Test
    void invalidEdictSettingsFailWithCfg006() {
        assertInvalidEdict("""
                realm:
                  calamities:
                    enabled: maybe
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    max-delay-millis: -1
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    ledger:
                      capacity: 0
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    dragon-attack:
                      severity: 1.5
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    peasant-rebellion:
                      severity: -0.01
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    winter-is-coming:
                      severity: NaN
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    famine:
                      severity:
                        - 0.5
                """);
    }

    @Test
    void invalidEdictsDragonProbabilityUsesCfg006() {
        assertInvalidEdict("""
                realm:
                  calamities:
                    dragon-attack:
                      probability: 2.0
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    dragon-attack:
                      probability: not-a-number
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    dragon-attack:
                      probability: ""
                """);
    }

    @Test
    void invalidDragonProbabilitySystemPropertyKeepsCfg002() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "2.5");
        RealmDispute tooHigh = assertThrows(RealmDispute.class,
                () -> CalamitySettings.resolve(edicts("")));
        assertEquals(DiagnosticCodes.CFG_INVALID_PROBABILITY, tooHigh.diagnostic().code());
        assertTrue(tooHigh.getMessage().contains("REALM-CFG-002"));

        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "not-a-number");
        RealmDispute unparsable = assertThrows(RealmDispute.class,
                () -> CalamitySettings.resolve(edicts("")));
        assertEquals(DiagnosticCodes.CFG_INVALID_PROBABILITY, unparsable.diagnostic().code());
    }

    @Test
    void dragonProbabilityEdictIsUsedWhenSystemPropertyAbsent() {
        CalamitySettings settings = CalamitySettings.resolve(edicts("""
                realm:
                  calamities:
                    dragon-attack:
                      probability: 0.35
                """));
        assertEquals(0.35, settings.dragonProbability());
    }

    @Test
    void settingsAreReadOnceAndStayImmutable() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.2");
        System.setProperty(CalamitySettings.LEDGER_CAPACITY_PROPERTY, "7");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "0.4");

        CalamitySettings settings = CalamitySettings.resolve(edicts(""));

        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.9");
        System.setProperty(CalamitySettings.LEDGER_CAPACITY_PROPERTY, "99");
        System.setProperty(CalamitySettings.severityProperty(Calamity.DRAGON_ATTACK), "0.1");

        assertEquals(0.2, settings.dragonProbability());
        assertEquals(7, settings.ledgerCapacity());
        assertEquals(0.4, settings.severity(Calamity.DRAGON_ATTACK));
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
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }
}
