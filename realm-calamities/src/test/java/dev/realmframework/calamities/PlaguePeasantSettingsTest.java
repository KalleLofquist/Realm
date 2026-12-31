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

class PlaguePeasantSettingsTest {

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
    void defaultsMatchTheDocumentedPlagueAndRebellionSettings() {
        CalamitySettings settings = CalamitySettings.resolve(edicts(""));

        assertEquals(0.05, settings.plagueProbability());
        assertEquals(250L, settings.plagueDelayMillis());
        assertEquals(0.05, settings.peasantRebellionProbability());
        assertEquals("realm.calamities.plague.probability", CalamitySettings.PLAGUE_PROBABILITY_PROPERTY);
        assertEquals("realm.calamities.plague.delay-millis", CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY);
        assertEquals("realm.calamities.peasant-rebellion.probability",
                CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY);
    }

    @Test
    void edictsSupplyPlagueAndPeasantSettings() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    plague:
                      probability: 0.2
                      delay-millis: 75
                      severity: 0.5
                    peasant-rebellion:
                      probability: 0.4
                      severity: 0.25
                """);

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertEquals(0.2, settings.plagueProbability());
        assertEquals(75L, settings.plagueDelayMillis());
        assertEquals(0.5, settings.severity(Calamity.PLAGUE));
        assertEquals(0.4, settings.peasantRebellionProbability());
        assertEquals(0.25, settings.severity(Calamity.PEASANT_REBELLION));
        assertEquals(0.05, settings.dragonProbability());
    }

    @Test
    void systemPropertiesTakePrecedenceOverEdictsForPlagueAndPeasant() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    plague:
                      probability: 0.2
                      delay-millis: 75
                      severity: 0.5
                    peasant-rebellion:
                      probability: 0.4
                      severity: 0.25
                """);
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "0.9");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "120");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "0.8");
        System.setProperty(CalamitySettings.severityProperty(Calamity.PLAGUE), "0.75");
        System.setProperty(CalamitySettings.severityProperty(Calamity.PEASANT_REBELLION), "0.6");

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertEquals(0.9, settings.plagueProbability());
        assertEquals(120L, settings.plagueDelayMillis());
        assertEquals(0.75, settings.severity(Calamity.PLAGUE));
        assertEquals(0.8, settings.peasantRebellionProbability());
        assertEquals(0.6, settings.severity(Calamity.PEASANT_REBELLION));
    }

    @Test
    void blankSystemPropertiesFallBackToEdictsThenDefaults() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    plague:
                      probability: 0.3
                    peasant-rebellion:
                      probability: 0.7
                """);
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "  ");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "\t");

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertEquals(0.3, settings.plagueProbability());
        assertEquals(250L, settings.plagueDelayMillis());
        assertEquals(0.7, settings.peasantRebellionProbability());
    }

    @Test
    void invalidPlagueAndPeasantSystemPropertiesFailWithCfg006() {
        assertInvalidSystemProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.5");
        assertInvalidSystemProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "-0.1");
        assertInvalidSystemProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "many");
        assertInvalidSystemProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "NaN");
        assertInvalidSystemProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "-1");
        assertInvalidSystemProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "abc");
        assertInvalidSystemProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "2.0");
        assertInvalidSystemProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "loud");
    }

    @Test
    void invalidPlagueAndPeasantEdictsFailWithCfg006() {
        assertInvalidEdict("""
                realm:
                  calamities:
                    plague:
                      probability: 1.1
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    plague:
                      delay-millis: -5
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    plague:
                      delay-millis: soon
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    peasant-rebellion:
                      probability: -0.2
                """);
    }

    @Test
    void dragonProbabilitySystemPropertyStillUsesCfg002() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "3.0");
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> CalamitySettings.resolve(edicts("")));
        assertEquals(DiagnosticCodes.CFG_INVALID_PROBABILITY, dispute.diagnostic().code());
    }

    @Test
    void plagueAndPeasantSettingsAreReadOnceAndImmutable() {
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "0.2");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "40");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "0.3");

        CalamitySettings settings = CalamitySettings.resolve(edicts(""));

        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "0.9");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "900");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "0.9");

        assertEquals(0.2, settings.plagueProbability());
        assertEquals(40L, settings.plagueDelayMillis());
        assertEquals(0.3, settings.peasantRebellionProbability());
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
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }
}
