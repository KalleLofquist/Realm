package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Deterministic bandit-raid decisions and edge selection. The raid rolls against its effective
 * probability ({@code base * severity}, clamped to {@code [0, 1]}) using the shared calamity roll;
 * when a raid strikes it deterministically selects one direct dependency edge of the consumer
 * Guild, sorted by class name.
 */
public final class BanditRaid {

    public static final String PROBABILITY_PROPERTY = "realm.calamities.bandit-raid.probability";
    public static final double DEFAULT_PROBABILITY = 0.05;

    private static final long FNV_OFFSET = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;
    private static final long GOLDEN_GAMMA = 0x9e3779b97f4a7c15L;
    private static final String EDGE_DOMAIN = "realm.calamities.bandit-raid.edge";

    private BanditRaid() {
    }

    /** The effective bandit-raid probability: {@code base * severity}, clamped to {@code [0, 1]}. */
    public static double effectiveProbability(double baseProbability, double severity) {
        double value = baseProbability * severity;
        if (!Double.isFinite(value) || value <= 0.0) {
            return 0.0;
        }
        if (value >= 1.0) {
            return 1.0;
        }
        return value;
    }

    /** Decides whether a bandit raid cuts an edge on a given caller call. */
    public static CalamityRoll.Decision decide(long seed, String methodSignature, long callIndex,
                                               double effectiveProbability) {
        return CalamityRoll.decide(seed, Calamity.BANDIT_RAID, methodSignature, callIndex,
                effectiveProbability);
    }

    /** Decides whether a bandit raid cuts an edge on a given caller call. */
    public static boolean fires(long seed, String methodSignature, long callIndex,
                                double effectiveProbability) {
        return decide(seed, methodSignature, callIndex, effectiveProbability).fires();
    }

    /**
     * Deterministically selects an edge index in {@code [0, edgeCount)}. The selection depends on
     * the seed, method signature and call index only, so it stays stable even when the effective
     * probability is {@code 1.0} (and is independent of the hit roll).
     */
    public static int selectEdgeIndex(long seed, String methodSignature, long callIndex, int edgeCount) {
        Objects.requireNonNull(methodSignature, "methodSignature");
        if (edgeCount < 1) {
            throw new IllegalArgumentException("edgeCount must be at least 1: " + edgeCount);
        }
        long mixed = mix64(seed
                ^ mix64(fnv1a64(EDGE_DOMAIN))
                ^ mix64(fnv1a64(methodSignature))
                ^ mix64((callIndex + 1L) * GOLDEN_GAMMA));
        return (int) Long.remainderUnsigned(mixed, edgeCount);
    }

    /**
     * Deterministically selects one dependency class from the consumer's direct dependencies,
     * ordered by class name. Returns {@code null} when there are no dependencies to cut.
     */
    public static Class<?> selectDependency(long seed, String methodSignature, long callIndex,
                                            Collection<Class<?>> dependencies) {
        if (dependencies == null || dependencies.isEmpty()) {
            return null;
        }
        List<Class<?>> sorted = dependencies.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(Class::getName))
                .toList();
        if (sorted.isEmpty()) {
            return null;
        }
        return sorted.get(selectEdgeIndex(seed, methodSignature, callIndex, sorted.size()));
    }

    private static long fnv1a64(String value) {
        long hash = FNV_OFFSET;
        for (int i = 0; i < value.length(); i++) {
            hash ^= value.charAt(i);
            hash *= FNV_PRIME;
        }
        return hash;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }
}
