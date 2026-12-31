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

class FamineSettingsTest {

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
    void defaultsMatchTheDocumentedFamineSettings() {
        CalamitySettings settings = CalamitySettings.resolve(edicts(""));

        assertEquals(4, settings.famineCapacity());
        assertEquals(8, settings.famineQueue());
        assertEquals(1_000L, settings.famineWaitMillis());
        assertEquals("realm.calamities.famine.capacity", CalamitySettings.FAMINE_CAPACITY_PROPERTY);
        assertEquals("realm.calamities.famine.queue", CalamitySettings.FAMINE_QUEUE_PROPERTY);
        assertEquals("realm.calamities.famine.wait-millis",
                CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY);
        assertEquals(1.0, settings.severity(Calamity.FAMINE));
        // Default severity 1.0 shrinks the default base capacity 4 to 1.
        assertEquals(1, settings.effectiveFamineCapacity());
    }

    @Test
    void edictsSupplyFamineSettingsAndSeverityShrinksCapacity() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    famine:
                      capacity: 6
                      queue: 2
                      wait-millis: 250
                      severity: 0.5
                """);

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertEquals(6, settings.famineCapacity());
        assertEquals(2, settings.famineQueue());
        assertEquals(250L, settings.famineWaitMillis());
        assertEquals(0.5, settings.severity(Calamity.FAMINE));
        // max(1, round(6 - 0.5 * 5)) = round(3.5) = 4
        assertEquals(4, settings.effectiveFamineCapacity());
    }

    @Test
    void systemPropertiesTakePrecedenceOverEdictsForFamine() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    famine:
                      capacity: 6
                      queue: 2
                      wait-millis: 250
                      severity: 0.5
                """);
        System.setProperty(CalamitySettings.FAMINE_CAPACITY_PROPERTY, "9");
        System.setProperty(CalamitySettings.FAMINE_QUEUE_PROPERTY, "0");
        System.setProperty(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY, "75");
        System.setProperty(CalamitySettings.severityProperty(Calamity.FAMINE), "1.0");

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertEquals(9, settings.famineCapacity());
        assertEquals(0, settings.famineQueue());
        assertEquals(75L, settings.famineWaitMillis());
        assertEquals(1.0, settings.severity(Calamity.FAMINE));
        assertEquals(1, settings.effectiveFamineCapacity());
    }

    @Test
    void blankSystemPropertiesFallBackToEdictsThenDefaults() {
        Edicts edicts = edicts("""
                realm:
                  calamities:
                    famine:
                      capacity: 7
                      queue: 3
                """);
        System.setProperty(CalamitySettings.FAMINE_CAPACITY_PROPERTY, "  ");
        System.setProperty(CalamitySettings.FAMINE_QUEUE_PROPERTY, "");
        System.setProperty(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY, "\t");

        CalamitySettings settings = CalamitySettings.resolve(edicts);

        assertEquals(7, settings.famineCapacity());
        assertEquals(3, settings.famineQueue());
        assertEquals(1_000L, settings.famineWaitMillis());
    }

    @Test
    void effectiveCapacityFollowsTheSeverityFormula() {
        assertEquals(0, Famine.effectiveCapacity(4, 0.0), "severity 0.0 disables Famine");
        assertEquals(1, Famine.effectiveCapacity(4, 1.0), "severity 1.0 shrinks base to 1");
        assertEquals(3, Famine.effectiveCapacity(4, 0.5), "round(4 - 1.5) = 3");
        assertEquals(3, Famine.effectiveCapacity(4, 0.25), "round(3.25) = 3");
        assertEquals(2, Famine.effectiveCapacity(4, 0.75), "round(1.75) = 2");
        assertEquals(1, Famine.effectiveCapacity(1, 1.0));
        assertEquals(1, Famine.effectiveCapacity(1, 0.5));
        assertEquals(6, Famine.effectiveCapacity(10, 0.5), "round(10 - 4.5) = 6");
        assertTrue(Famine.disabled(0.0));
        assertFalse(Famine.disabled(0.0001));
    }

    @Test
    void severityZeroMakesEffectiveFamineCapacityDisabled() {
        System.setProperty(CalamitySettings.severityProperty(Calamity.FAMINE), "0.0");
        CalamitySettings settings = CalamitySettings.resolve(edicts(""));
        assertEquals(4, settings.famineCapacity());
        assertEquals(0, settings.effectiveFamineCapacity());
    }

    @Test
    void invalidFamineSystemPropertiesFailWithCfg006() {
        assertInvalidSystemProperty(CalamitySettings.FAMINE_CAPACITY_PROPERTY, "0");
        assertInvalidSystemProperty(CalamitySettings.FAMINE_CAPACITY_PROPERTY, "-1");
        assertInvalidSystemProperty(CalamitySettings.FAMINE_CAPACITY_PROPERTY, "many");
        assertInvalidSystemProperty(CalamitySettings.FAMINE_QUEUE_PROPERTY, "-1");
        assertInvalidSystemProperty(CalamitySettings.FAMINE_QUEUE_PROPERTY, "some");
        assertInvalidSystemProperty(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY, "-1");
        assertInvalidSystemProperty(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY, "soon");
        assertInvalidSystemProperty(CalamitySettings.severityProperty(Calamity.FAMINE), "1.5");
    }

    @Test
    void invalidFamineEdictsFailWithCfg006() {
        assertInvalidEdict("""
                realm:
                  calamities:
                    famine:
                      capacity: 0
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    famine:
                      capacity: -2
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    famine:
                      queue: -1
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    famine:
                      wait-millis: -5
                """);
        assertInvalidEdict("""
                realm:
                  calamities:
                    famine:
                      wait-millis: patiently
                """);
    }

    @Test
    void famineSettingsAreReadOnceAndImmutable() {
        System.setProperty(CalamitySettings.FAMINE_CAPACITY_PROPERTY, "5");
        System.setProperty(CalamitySettings.FAMINE_QUEUE_PROPERTY, "2");
        System.setProperty(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY, "300");
        System.setProperty(CalamitySettings.severityProperty(Calamity.FAMINE), "0.5");

        CalamitySettings settings = CalamitySettings.resolve(edicts(""));

        System.setProperty(CalamitySettings.FAMINE_CAPACITY_PROPERTY, "9");
        System.setProperty(CalamitySettings.FAMINE_QUEUE_PROPERTY, "9");
        System.setProperty(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY, "900");
        System.setProperty(CalamitySettings.severityProperty(Calamity.FAMINE), "1.0");

        assertEquals(5, settings.famineCapacity());
        assertEquals(2, settings.famineQueue());
        assertEquals(300L, settings.famineWaitMillis());
        assertEquals(0.5, settings.severity(Calamity.FAMINE));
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
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }
}
