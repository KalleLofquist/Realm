package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;

/**
 * Deterministic plague decisions and delay scaling. The plague rolls against its effective
 * probability; on a hit it delays the covered call by the effective delay, which is the base
 * delay scaled by severity (rounded to whole milliseconds) and capped by the realm's maximum
 * delay.
 */
public final class Plague {

    public static final String PROBABILITY_PROPERTY = "realm.calamities.plague.probability";
    public static final String DELAY_MILLIS_PROPERTY = "realm.calamities.plague.delay-millis";
    public static final double DEFAULT_PROBABILITY = 0.05;
    public static final long DEFAULT_DELAY_MILLIS = 250L;

    private Plague() {
    }

    /** Decides whether the plague slows a given call, using the effective probability. */
    public static CalamityRoll.Decision decide(long seed, String methodSignature, long callIndex,
                                               double effectiveProbability) {
        return CalamityRoll.decide(seed, Calamity.PLAGUE, methodSignature, callIndex, effectiveProbability);
    }

    /** Decides whether the plague slows a given call. */
    public static boolean fires(long seed, String methodSignature, long callIndex,
                                double effectiveProbability) {
        return decide(seed, methodSignature, callIndex, effectiveProbability).fires();
    }

    /**
     * The effective delay in milliseconds: {@code round(baseDelayMillis * severity)}, clamped to
     * {@code [0, maxDelayMillis]}.
     */
    public static long effectiveDelayMillis(long baseDelayMillis, double severity, long maxDelayMillis) {
        if (baseDelayMillis <= 0L || severity <= 0.0 || maxDelayMillis <= 0L) {
            return 0L;
        }
        long scaled = Math.round(baseDelayMillis * severity);
        if (scaled < 0L) {
            return 0L;
        }
        return Math.min(scaled, maxDelayMillis);
    }
}
