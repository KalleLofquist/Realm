package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;

import java.util.Objects;

/**
 * Deterministic rolls for calamities other than the dragon. The roll is a pure function of the
 * seed, the calamity, the method signature and the per-method call index, using the same
 * FNV-1a + SplitMix64 style as {@link DragonAttack} with the calamity name mixed in so every
 * calamity produces an independent sequence. {@link Calamity#DRAGON_ATTACK} delegates to
 * {@link DragonAttack#roll} so the dragon math stays bit-identical.
 */
public final class CalamityRoll {

    private static final long FNV_OFFSET = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;
    private static final long GOLDEN_GAMMA = 0x9e3779b97f4a7c15L;

    private CalamityRoll() {
    }

    /** The deterministic roll and the resulting decision for a single call. */
    public record Decision(double roll, boolean fires) {
    }

    /**
     * The deterministic roll in {@code [0, 1)} for a given seed, calamity, method signature and
     * call index. Different calamities mix different inputs and therefore produce independent
     * sequences.
     */
    public static double roll(long seed, Calamity calamity, String methodSignature, long callIndex) {
        Objects.requireNonNull(calamity, "calamity");
        Objects.requireNonNull(methodSignature, "methodSignature");
        if (calamity == Calamity.DRAGON_ATTACK) {
            return DragonAttack.roll(seed, methodSignature, callIndex);
        }
        long mixed = mix64(seed
                ^ mix64(fnv1a64(calamity.name()))
                ^ mix64(fnv1a64(methodSignature))
                ^ mix64(callIndex * GOLDEN_GAMMA));
        // 53 high-quality bits mapped uniformly onto [0, 1).
        return (mixed >>> 11) * 0x1.0p-53;
    }

    /** Decides whether the calamity fires on a given call, exposing the roll for the ledger. */
    public static Decision decide(long seed, Calamity calamity, String methodSignature,
                                  long callIndex, double probability) {
        double roll = roll(seed, calamity, methodSignature, callIndex);
        boolean fires;
        if (probability <= 0.0) {
            fires = false;
        } else if (probability >= 1.0) {
            fires = true;
        } else {
            fires = roll < probability;
        }
        return new Decision(roll, fires);
    }

    /** Decides whether the calamity fires on a given call. */
    public static boolean fires(long seed, Calamity calamity, String methodSignature,
                                long callIndex, double probability) {
        return decide(seed, calamity, methodSignature, callIndex, probability).fires();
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
