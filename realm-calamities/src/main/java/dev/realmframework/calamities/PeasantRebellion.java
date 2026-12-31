package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;

/**
 * Deterministic peasant-rebellion decisions. The rebellion rolls against its effective
 * probability (base probability scaled by severity and clamped to {@code [0, 1]}); on a hit the
 * covered call fails with {@link dev.realmframework.core.PeasantRebellionException}.
 */
public final class PeasantRebellion {

    public static final String PROBABILITY_PROPERTY = "realm.calamities.peasant-rebellion.probability";
    public static final double DEFAULT_PROBABILITY = 0.05;

    private PeasantRebellion() {
    }

    /** Decides whether the peasants rise on a given call, using the effective probability. */
    public static CalamityRoll.Decision decide(long seed, String methodSignature, long callIndex,
                                               double effectiveProbability) {
        return CalamityRoll.decide(seed, Calamity.PEASANT_REBELLION, methodSignature, callIndex,
                effectiveProbability);
    }

    /** Decides whether the peasants rise on a given call. */
    public static boolean fires(long seed, String methodSignature, long callIndex,
                                double effectiveProbability) {
        return decide(seed, methodSignature, callIndex, effectiveProbability).fires();
    }
}
