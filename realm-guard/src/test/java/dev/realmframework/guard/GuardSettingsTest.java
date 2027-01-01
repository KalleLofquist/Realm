package dev.realmframework.guard;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.config.EdictsLoader;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link GuardSettings} resolution from the Royal Edicts: defaults, explicit booleans, the
 * documented keys and {@code REALM-CFG-005} for values that cannot be converted to a boolean.
 */
class GuardSettingsTest {

    @Test
    void defaultsEnableBothBuiltInEndpoints() {
        GuardSettings settings = GuardSettings.resolve(edicts(""));

        assertTrue(settings.healthEnabled());
        assertTrue(settings.metricsEnabled());
        assertTrue(GuardSettings.defaults().healthEnabled());
        assertTrue(GuardSettings.defaults().metricsEnabled());
        assertFalse(GuardSettings.disabled().healthEnabled());
        assertFalse(GuardSettings.disabled().metricsEnabled());
    }

    @Test
    void edictsCanDisableHealthAndMetricsIndependently() {
        GuardSettings healthOff = GuardSettings.resolve(edicts("""
                realm:
                  guard:
                    health:
                      enabled: false
                """));
        assertFalse(healthOff.healthEnabled());
        assertTrue(healthOff.metricsEnabled());

        GuardSettings metricsOff = GuardSettings.resolve(edicts("""
                realm:
                  guard:
                    metrics:
                      enabled: false
                """));
        assertTrue(metricsOff.healthEnabled());
        assertFalse(metricsOff.metricsEnabled());

        GuardSettings bothOff = GuardSettings.resolve(edicts("""
                realm:
                  guard:
                    health:
                      enabled: false
                    metrics:
                      enabled: false
                """));
        assertFalse(bothOff.healthEnabled());
        assertFalse(bothOff.metricsEnabled());
    }

    @Test
    void explicitTrueValuesAreAccepted() {
        GuardSettings settings = GuardSettings.resolve(edicts("""
                realm:
                  guard:
                    health:
                      enabled: true
                    metrics:
                      enabled: "true"
                """));

        assertTrue(settings.healthEnabled());
        assertTrue(settings.metricsEnabled());
    }

    @Test
    void nullValuesMeanMissingAndTakeTheDefault() {
        GuardSettings settings = GuardSettings.resolve(edicts("""
                realm:
                  guard:
                    health:
                      enabled:
                    metrics:
                      enabled:
                """));

        assertTrue(settings.healthEnabled());
        assertTrue(settings.metricsEnabled());
    }

    @Test
    void knownEdictKeysAreDocumentedConstants() {
        assertEquals("realm.guard.health.enabled", GuardSettings.HEALTH_ENABLED_KEY);
        assertEquals("realm.guard.metrics.enabled", GuardSettings.METRICS_ENABLED_KEY);
    }

    @Test
    void invalidHealthEnabledValueFailsWithCfg005() {
        assertInvalid("""
                realm:
                  guard:
                    health:
                      enabled: maybe
                """, GuardSettings.HEALTH_ENABLED_KEY);
        assertInvalid("""
                realm:
                  guard:
                    health:
                      enabled: ""
                """, GuardSettings.HEALTH_ENABLED_KEY);
    }

    @Test
    void invalidMetricsEnabledValueFailsWithCfg005() {
        assertInvalid("""
                realm:
                  guard:
                    metrics:
                      enabled: sometimes
                """, GuardSettings.METRICS_ENABLED_KEY);
        assertInvalid("""
                realm:
                  guard:
                    metrics:
                      enabled:
                        - true
                """, GuardSettings.METRICS_ENABLED_KEY);
    }

    private static void assertInvalid(String yaml, String expectedKey) {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> GuardSettings.resolve(edicts(yaml)));
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.CFG_INVALID_VALUE, diagnostic.code());
        assertEquals("REALM-CFG-005", diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(diagnostic.technical().contains(expectedKey),
                "technical should name the offending key: " + diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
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
}
