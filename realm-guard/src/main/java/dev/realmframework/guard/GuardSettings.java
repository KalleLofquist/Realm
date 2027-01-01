package dev.realmframework.guard;

import dev.realmframework.core.config.Edicts;

import java.util.Objects;

/**
 * Boot-time Royal Guard settings resolved once from the Royal Edicts.
 *
 * <p>The two known keys are:
 * <ul>
 *   <li>{@value #HEALTH_ENABLED_KEY} — enables the built-in {@code GET /realm/health} endpoint
 *       (default {@code true}).</li>
 *   <li>{@value #METRICS_ENABLED_KEY} — enables the built-in {@code GET /realm/metrics} endpoint
 *       (default {@code true}).</li>
 * </ul>
 *
 * <p>Missing keys take their default; an unconvertible value fails boot with
 * {@code REALM-CFG-005}. Settings are immutable and read once at boot.
 */
public record GuardSettings(boolean healthEnabled, boolean metricsEnabled) {

    /** Edict key enabling the built-in health endpoint. */
    public static final String HEALTH_ENABLED_KEY = "realm.guard.health.enabled";

    /** Edict key enabling the built-in metrics endpoint. */
    public static final String METRICS_ENABLED_KEY = "realm.guard.metrics.enabled";

    /** Settings with both built-in endpoints enabled (the boot default). */
    public static GuardSettings defaults() {
        return new GuardSettings(true, true);
    }

    /** Settings with both built-in endpoints disabled. */
    public static GuardSettings disabled() {
        return new GuardSettings(false, false);
    }

    /**
     * Resolves the guard settings from {@code edicts}, applying the documented defaults.
     *
     * @throws dev.realmframework.core.RealmDispute {@code REALM-CFG-005} when a configured
     *                                              value is not a boolean
     */
    public static GuardSettings resolve(Edicts edicts) {
        Objects.requireNonNull(edicts, "edicts");
        return new GuardSettings(
                edicts.getBoolean(HEALTH_ENABLED_KEY, true),
                edicts.getBoolean(METRICS_ENABLED_KEY, true));
    }
}
