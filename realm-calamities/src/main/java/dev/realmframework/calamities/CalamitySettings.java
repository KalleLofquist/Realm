package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Calamity settings resolved once per realm at boot. Every setting uses the same precedence:
 * a non-blank system property first, then the matching {@link Edicts} key, then the default.
 * Invalid values fail boot with diagnostic {@code REALM-CFG-006}; the dragon probability system
 * property keeps its historical {@code REALM-CFG-002} diagnostic.
 */
public final class CalamitySettings {

    public static final String ENABLED_PROPERTY = "realm.calamities.enabled";
    public static final String MAX_DELAY_MILLIS_PROPERTY = "realm.calamities.max-delay-millis";
    public static final String LEDGER_CAPACITY_PROPERTY = "realm.calamities.ledger.capacity";
    public static final String PLAGUE_PROBABILITY_PROPERTY = Plague.PROBABILITY_PROPERTY;
    public static final String PLAGUE_DELAY_MILLIS_PROPERTY = Plague.DELAY_MILLIS_PROPERTY;
    public static final String PEASANT_REBELLION_PROBABILITY_PROPERTY = PeasantRebellion.PROBABILITY_PROPERTY;
    public static final String FAMINE_CAPACITY_PROPERTY = Famine.CAPACITY_PROPERTY;
    public static final String FAMINE_QUEUE_PROPERTY = Famine.QUEUE_PROPERTY;
    public static final String FAMINE_WAIT_MILLIS_PROPERTY = Famine.WAIT_MILLIS_PROPERTY;
    public static final String BANDIT_RAID_PROBABILITY_PROPERTY = BanditRaid.PROBABILITY_PROPERTY;
    public static final String WINTER_RAMP_MILLIS_PROPERTY = "realm.calamities.winter-is-coming.ramp-millis";
    public static final String WINTER_DELAY_MILLIS_PROPERTY = "realm.calamities.winter-is-coming.delay-millis";
    public static final String KINGS_MADNESS_PROBABILITY_PROPERTY = KingsMadness.PROBABILITY_PROPERTY;
    public static final String SEVERITY_SUFFIX = ".severity";

    public static final boolean DEFAULT_ENABLED = true;
    public static final long DEFAULT_MAX_DELAY_MILLIS = 5_000L;
    public static final int DEFAULT_LEDGER_CAPACITY = BoundedCalamityLedger.DEFAULT_CAPACITY;
    public static final double DEFAULT_SEVERITY = 1.0;
    public static final double DEFAULT_PLAGUE_PROBABILITY = Plague.DEFAULT_PROBABILITY;
    public static final long DEFAULT_PLAGUE_DELAY_MILLIS = Plague.DEFAULT_DELAY_MILLIS;
    public static final double DEFAULT_PEASANT_REBELLION_PROBABILITY = PeasantRebellion.DEFAULT_PROBABILITY;
    public static final int DEFAULT_FAMINE_CAPACITY = Famine.DEFAULT_CAPACITY;
    public static final int DEFAULT_FAMINE_QUEUE = Famine.DEFAULT_QUEUE;
    public static final long DEFAULT_FAMINE_WAIT_MILLIS = Famine.DEFAULT_WAIT_MILLIS;
    public static final double DEFAULT_BANDIT_RAID_PROBABILITY = BanditRaid.DEFAULT_PROBABILITY;
    public static final long DEFAULT_WINTER_RAMP_MILLIS = 60_000L;
    public static final long DEFAULT_WINTER_DELAY_MILLIS = 250L;
    public static final double DEFAULT_KINGS_MADNESS_PROBABILITY = KingsMadness.DEFAULT_PROBABILITY;

    private final boolean enabled;
    private final long maxDelayMillis;
    private final int ledgerCapacity;
    private final double dragonProbability;
    private final double plagueProbability;
    private final long plagueDelayMillis;
    private final double peasantRebellionProbability;
    private final int famineCapacity;
    private final int famineQueue;
    private final long famineWaitMillis;
    private final double banditRaidProbability;
    private final long winterRampMillis;
    private final long winterDelayMillis;
    private final double kingsMadnessProbability;
    private final Map<Calamity, Double> severities;

    private CalamitySettings(boolean enabled, long maxDelayMillis, int ledgerCapacity,
                             double dragonProbability, double plagueProbability,
                             long plagueDelayMillis, double peasantRebellionProbability,
                             int famineCapacity, int famineQueue, long famineWaitMillis,
                             double banditRaidProbability, long winterRampMillis, long winterDelayMillis,
                             double kingsMadnessProbability,
                             Map<Calamity, Double> severities) {
        this.enabled = enabled;
        this.maxDelayMillis = maxDelayMillis;
        this.ledgerCapacity = ledgerCapacity;
        this.dragonProbability = dragonProbability;
        this.plagueProbability = plagueProbability;
        this.plagueDelayMillis = plagueDelayMillis;
        this.peasantRebellionProbability = peasantRebellionProbability;
        this.famineCapacity = famineCapacity;
        this.famineQueue = famineQueue;
        this.famineWaitMillis = famineWaitMillis;
        this.banditRaidProbability = banditRaidProbability;
        this.winterRampMillis = winterRampMillis;
        this.winterDelayMillis = winterDelayMillis;
        this.kingsMadnessProbability = kingsMadnessProbability;
        this.severities = Collections.unmodifiableMap(severities);
    }

    /** Resolves every calamity setting from system properties, edicts and defaults. */
    public static CalamitySettings resolve(Edicts edicts) {
        Objects.requireNonNull(edicts, "edicts");
        boolean enabled = resolveBoolean(ENABLED_PROPERTY, edicts, DEFAULT_ENABLED);
        long maxDelayMillis = resolveLong(MAX_DELAY_MILLIS_PROPERTY, edicts,
                DEFAULT_MAX_DELAY_MILLIS, 0L);
        int ledgerCapacity = resolveInt(LEDGER_CAPACITY_PROPERTY, edicts,
                DEFAULT_LEDGER_CAPACITY, 1);
        double dragonProbability = resolveDragonProbability(edicts);
        double plagueProbability = resolveProbability(PLAGUE_PROBABILITY_PROPERTY, edicts,
                DEFAULT_PLAGUE_PROBABILITY);
        long plagueDelayMillis = resolveLong(PLAGUE_DELAY_MILLIS_PROPERTY, edicts,
                DEFAULT_PLAGUE_DELAY_MILLIS, 0L);
        double peasantRebellionProbability = resolveProbability(PEASANT_REBELLION_PROBABILITY_PROPERTY,
                edicts, DEFAULT_PEASANT_REBELLION_PROBABILITY);
        int famineCapacity = resolveInt(FAMINE_CAPACITY_PROPERTY, edicts, DEFAULT_FAMINE_CAPACITY, 1);
        int famineQueue = resolveInt(FAMINE_QUEUE_PROPERTY, edicts, DEFAULT_FAMINE_QUEUE, 0);
        long famineWaitMillis = resolveLong(FAMINE_WAIT_MILLIS_PROPERTY, edicts,
                DEFAULT_FAMINE_WAIT_MILLIS, 0L);
        double banditRaidProbability = resolveProbability(BANDIT_RAID_PROBABILITY_PROPERTY, edicts,
                DEFAULT_BANDIT_RAID_PROBABILITY);
        long winterRampMillis = resolveLong(WINTER_RAMP_MILLIS_PROPERTY, edicts,
                DEFAULT_WINTER_RAMP_MILLIS, 1L);
        long winterDelayMillis = resolveLong(WINTER_DELAY_MILLIS_PROPERTY, edicts,
                DEFAULT_WINTER_DELAY_MILLIS, 0L);
        double kingsMadnessProbability = resolveProbability(KINGS_MADNESS_PROBABILITY_PROPERTY,
                edicts, DEFAULT_KINGS_MADNESS_PROBABILITY);
        Map<Calamity, Double> resolvedSeverities = new EnumMap<>(Calamity.class);
        for (Calamity calamity : Calamity.values()) {
            resolvedSeverities.put(calamity, resolveSeverity(severityProperty(calamity), edicts));
        }
        return new CalamitySettings(enabled, maxDelayMillis, ledgerCapacity, dragonProbability,
                plagueProbability, plagueDelayMillis, peasantRebellionProbability,
                famineCapacity, famineQueue, famineWaitMillis, banditRaidProbability,
                winterRampMillis, winterDelayMillis, kingsMadnessProbability, resolvedSeverities);
    }

    /** The property/edict key for a calamity's severity, for example {@code realm.calamities.plague.severity}. */
    public static String severityProperty(Calamity calamity) {
        Objects.requireNonNull(calamity, "calamity");
        return "realm.calamities." + calamity.name().toLowerCase(Locale.ROOT).replace('_', '-')
                + SEVERITY_SUFFIX;
    }

    public boolean enabled() {
        return enabled;
    }

    public long maxDelayMillis() {
        return maxDelayMillis;
    }

    public int ledgerCapacity() {
        return ledgerCapacity;
    }

    public double dragonProbability() {
        return dragonProbability;
    }

    /** Per-call plague probability before severity scaling, in {@code [0.0, 1.0]}. */
    public double plagueProbability() {
        return plagueProbability;
    }

    /** Base plague delay in milliseconds before severity scaling and the maximum-delay cap. */
    public long plagueDelayMillis() {
        return plagueDelayMillis;
    }

    /** Per-call peasant-rebellion probability before severity scaling, in {@code [0.0, 1.0]}. */
    public double peasantRebellionProbability() {
        return peasantRebellionProbability;
    }

    /** Base concurrent capacity of Famine before severity scaling, at least 1. */
    public int famineCapacity() {
        return famineCapacity;
    }

    /**
     * Maximum number of callers waiting for a Famine slot before further callers are refused.
     * Zero means no queue: a call arriving while all slots are busy is refused immediately.
     */
    public int famineQueue() {
        return famineQueue;
    }

    /** Maximum time in milliseconds a caller waits for a Famine slot before being refused. */
    public long famineWaitMillis() {
        return famineWaitMillis;
    }

    /** Per-call bandit-raid probability before severity scaling, in {@code [0.0, 1.0]}. */
    public double banditRaidProbability() {
        return banditRaidProbability;
    }

    /** Ramp duration in milliseconds; the winter effect reaches full severity at this age. Must be > 0. */
    public long winterRampMillis() {
        return winterRampMillis;
    }

    /** Base delay in milliseconds added per covered call at full winter severity (before ramp scaling). */
    public long winterDelayMillis() {
        return winterDelayMillis;
    }

    /** Per-call King's Madness probability before severity scaling, in {@code [0.0, 1.0]}. */
    public double kingsMadnessProbability() {
        return kingsMadnessProbability;
    }

    /**
     * Effective Famine capacity after severity scaling, or {@code 0} when severity {@code 0.0}
     * disables Famine entirely. See {@link Famine#effectiveCapacity(int, double)}.
     */
    public int effectiveFamineCapacity() {
        return Famine.effectiveCapacity(famineCapacity, severity(Calamity.FAMINE));
    }

    /** The severity configured for the given calamity, in {@code [0.0, 1.0]}. */
    public double severity(Calamity calamity) {
        Objects.requireNonNull(calamity, "calamity");
        Double value = severities.get(calamity);
        return value == null ? DEFAULT_SEVERITY : value;
    }

    // -------------------------------------------------------------------------
    // Resolution helpers
    // -------------------------------------------------------------------------

    private record RawValue(String key, String raw, boolean fromProperty) {
    }

    private static RawValue rawValue(String key, Edicts edicts) {
        String property = System.getProperty(key);
        if (property != null && !property.isBlank()) {
            return new RawValue(key, property, true);
        }
        if (edicts.has(key)) {
            String raw;
            try {
                raw = edicts.get(key);
            } catch (RealmDispute e) {
                throw invalidSetting(key, "(a list)", false, "a single scalar value", e);
            }
            return new RawValue(key, raw, false);
        }
        return null;
    }

    private static boolean resolveBoolean(String key, Edicts edicts, boolean fallback) {
        RawValue value = rawValue(key, edicts);
        if (value == null) {
            return fallback;
        }
        String trimmed = value.raw().trim();
        if (trimmed.equalsIgnoreCase("true")) {
            return true;
        }
        if (trimmed.equalsIgnoreCase("false")) {
            return false;
        }
        throw invalidSetting(value, "a boolean (true or false)");
    }

    private static long resolveLong(String key, Edicts edicts, long fallback, long minimum) {
        RawValue value = rawValue(key, edicts);
        if (value == null) {
            return fallback;
        }
        String trimmed = value.raw().trim();
        if (trimmed.isEmpty()) {
            throw invalidSetting(value, "an integer >= " + minimum);
        }
        try {
            long parsed = Long.parseLong(trimmed);
            if (parsed < minimum) {
                throw invalidSetting(value, "an integer >= " + minimum);
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw invalidSetting(value, "an integer >= " + minimum, e);
        }
    }

    private static int resolveInt(String key, Edicts edicts, int fallback, int minimum) {
        RawValue value = rawValue(key, edicts);
        if (value == null) {
            return fallback;
        }
        String trimmed = value.raw().trim();
        if (trimmed.isEmpty()) {
            throw invalidSetting(value, "an integer >= " + minimum);
        }
        try {
            int parsed = Integer.parseInt(trimmed);
            if (parsed < minimum) {
                throw invalidSetting(value, "an integer >= " + minimum);
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw invalidSetting(value, "an integer >= " + minimum, e);
        }
    }

    private static double resolveProbability(String key, Edicts edicts, double fallback) {
        RawValue value = rawValue(key, edicts);
        if (value == null) {
            return fallback;
        }
        double parsed = parseProbabilityLike(value, "a number between 0.0 and 1.0");
        if (parsed < 0.0 || parsed > 1.0) {
            throw invalidSetting(value, "a number between 0.0 and 1.0");
        }
        return parsed;
    }

    private static double resolveSeverity(String key, Edicts edicts) {
        RawValue value = rawValue(key, edicts);
        if (value == null) {
            return DEFAULT_SEVERITY;
        }
        double parsed = parseProbabilityLike(value, "a finite number between 0.0 and 1.0");
        if (parsed < 0.0 || parsed > 1.0) {
            throw invalidSetting(value, "a finite number between 0.0 and 1.0");
        }
        return parsed;
    }

    private static double resolveDragonProbability(Edicts edicts) {
        String key = DragonAttack.PROBABILITY_PROPERTY;
        String property = System.getProperty(key);
        if (property != null && !property.isBlank()) {
            // Preserve the historical REALM-CFG-002 diagnostic for the system property.
            return DragonAttack.probabilityFromSystem();
        }
        if (edicts.has(key)) {
            String raw;
            try {
                raw = edicts.get(key);
            } catch (RealmDispute e) {
                throw invalidSetting(key, "(a list)", false, "a number between 0.0 and 1.0", e);
            }
            RawValue value = new RawValue(key, raw, false);
            double parsed = parseProbabilityLike(value, "a number between 0.0 and 1.0");
            if (parsed < 0.0 || parsed > 1.0) {
                throw invalidSetting(value, "a number between 0.0 and 1.0");
            }
            return parsed;
        }
        return DragonAttack.DEFAULT_PROBABILITY;
    }

    private static double parseProbabilityLike(RawValue value, String expected) {
        String trimmed = value.raw().trim();
        if (trimmed.isEmpty()) {
            throw invalidSetting(value, expected);
        }
        double parsed;
        try {
            parsed = Double.parseDouble(trimmed);
        } catch (NumberFormatException e) {
            throw invalidSetting(value, expected, e);
        }
        if (!Double.isFinite(parsed)) {
            throw invalidSetting(value, expected);
        }
        return parsed;
    }

    private static RealmDispute invalidSetting(RawValue value, String expected) {
        return invalidSetting(value.key(), value.raw(), value.fromProperty(), expected, null);
    }

    private static RealmDispute invalidSetting(RawValue value, String expected, Throwable cause) {
        return invalidSetting(value.key(), value.raw(), value.fromProperty(), expected, cause);
    }

    private static RealmDispute invalidSetting(String key, String raw, boolean fromProperty,
                                               String expected, Throwable cause) {
        String source = (fromProperty ? "system property " : "edict ") + key;
        RealmDiagnostic diagnostic = new RealmDiagnostic(
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING,
                Severity.ERROR,
                "Invalid value '" + raw + "' for " + source + "; expected " + expected + ".",
                "The chaos of the realm cannot be bound: the setting '" + key + "' speaks '" + raw
                        + "', which the King cannot weigh.",
                "Set " + source + " to " + expected + ", or remove it to use the default.");
        return cause == null ? new RealmDispute(diagnostic) : new RealmDispute(diagnostic, cause);
    }
}
