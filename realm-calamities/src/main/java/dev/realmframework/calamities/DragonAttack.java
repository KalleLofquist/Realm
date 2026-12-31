package dev.realmframework.calamities;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Deterministic dragon-attack decisions. A decision is a pure function of the seed, the method
 * signature, the per-method call index and the configured probability.
 *
 * <p>For sequential calls the decision sequence for a given seed and method is deterministic.
 * Call indices are handed out atomically per method signature, so with N concurrent calls the
 * indices 0..N-1 are each used exactly once and the multiset (and count) of decisions for those
 * N calls is deterministic; which concurrent request receives which index follows thread
 * scheduling.
 */
public final class DragonAttack {

    public static final String PROBABILITY_PROPERTY = "realm.calamities.dragon-attack.probability";
    public static final double DEFAULT_PROBABILITY = 0.05;

    private static final long FNV_OFFSET = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;
    private static final long GOLDEN_GAMMA = 0x9e3779b97f4a7c15L;

    private DragonAttack() {
    }

    /** Reads the per-call probability from the system property, failing fast when invalid. */
    public static double probabilityFromSystem() {
        String raw = System.getProperty(PROBABILITY_PROPERTY);
        if (raw == null || raw.isBlank()) {
            return DEFAULT_PROBABILITY;
        }
        double value;
        try {
            value = Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            throw invalidProbability(raw);
        }
        if (Double.isNaN(value) || value < 0.0 || value > 1.0) {
            throw invalidProbability(raw);
        }
        return value;
    }

    /** The deterministic roll and the resulting decision for a single call. */
    public record Decision(double roll, boolean fires) {
    }

    /**
     * The deterministic roll in {@code [0, 1)} for a given seed, method signature and call index.
     * Both {@link #fires} and {@link #decide} are built from these same roll bits.
     */
    public static double roll(long seed, String methodSignature, long callIndex) {
        long mixed = mix64(seed ^ mix64(fnv1a64(methodSignature)) ^ mix64(callIndex * GOLDEN_GAMMA));
        // 53 high-quality bits mapped uniformly onto [0, 1).
        return (mixed >>> 11) * 0x1.0p-53;
    }

    /** Decides whether the dragon strikes on a given call, exposing the roll for the ledger. */
    public static Decision decide(long seed, String methodSignature, long callIndex, double probability) {
        double roll = roll(seed, methodSignature, callIndex);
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

    /** Decides whether the dragon strikes on a given call. */
    public static boolean fires(long seed, String methodSignature, long callIndex, double probability) {
        return decide(seed, methodSignature, callIndex, probability).fires();
    }

    /** Stable method signature used as part of the deterministic decision input. */
    public static String signatureOf(Method method) {
        return method.getDeclaringClass().getName() + "#" + method.getName() + "("
                + Arrays.stream(method.getParameterTypes())
                .map(Class::getName)
                .collect(Collectors.joining(","))
                + ")";
    }

    private static RealmDispute invalidProbability(String raw) {
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.CFG_INVALID_PROBABILITY,
                Severity.ERROR,
                "Invalid value '" + raw + "' for system property " + PROBABILITY_PROPERTY
                        + "; expected a number between 0.0 and 1.0.",
                "The dragon keepers cannot read the omens: the dragon probability must be a fraction between 0 and 1.",
                "Set " + PROBABILITY_PROPERTY + " to a value such as 0.05 (5%), or remove it to use the default."));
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
