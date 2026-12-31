package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Static helpers and constants for the King's Madness calamity.
 *
 * <p>When the King's Madness strikes, one of the other six calamities is selected deterministically
 * and its interceptor is invoked as though it were the only active calamity. Selection is based on
 * a fresh deterministic roll using {@link CalamityRoll} with the string key
 * {@code "KINGS_MADNESS_SELECT"} mixed into the hash chain.
 */
public final class KingsMadness {

    public static final String PROBABILITY_PROPERTY = "realm.calamities.kings-madness.probability";
    public static final double DEFAULT_PROBABILITY = 1.0;

    /**
     * The six calamities that the King can invoke, sorted by name for deterministic index mapping.
     * King's Madness never selects itself.
     */
    static final List<Calamity> SELECTABLE_CALAMITIES;

    static {
        List<Calamity> all = Arrays.stream(Calamity.values())
                .filter(c -> c != Calamity.KINGS_MADNESS)
                .sorted((a, b) -> a.name().compareTo(b.name()))
                .toList();
        SELECTABLE_CALAMITIES = Collections.unmodifiableList(all);
    }

    private static final String SELECT_KEY = "KINGS_MADNESS_SELECT";

    private KingsMadness() {
    }

    /**
     * Deterministically selects one of the other six calamities for a given seed, method signature
     * and call index. The same (seed, signature, callIndex) triple always produces the same result.
     */
    public static Calamity select(long seed, String methodSignature, long callIndex) {
        // Build a combined input hash by mixing in the selection key so this roll is independent
        // from the per-calamity trigger rolls.
        double roll = CalamityRoll.roll(seed, Calamity.KINGS_MADNESS,
                SELECT_KEY + "|" + methodSignature, callIndex);
        int index = (int) (roll * SELECTABLE_CALAMITIES.size());
        // Clamp to valid range (roll is [0,1) so this should not overflow, but be defensive).
        if (index >= SELECTABLE_CALAMITIES.size()) {
            index = SELECTABLE_CALAMITIES.size() - 1;
        }
        return SELECTABLE_CALAMITIES.get(index);
    }
}
