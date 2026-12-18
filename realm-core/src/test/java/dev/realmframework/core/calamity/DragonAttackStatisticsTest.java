package dev.realmframework.core.calamity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Statistical health of the seeded decision function. These are deterministic checks on fixed
 * inputs (no randomness), so they are fast and stable. They look for the weak-mixing failures the
 * unit determinism tests cannot see: clustered outcomes, correlated consecutive seeds, and
 * correlated near-identical signatures.
 */
class DragonAttackStatisticsTest {

    private static final String SIGNATURE =
            "dev.realmframework.fixtures.treasury.TreasuryFixtureGuild#lookup(java.lang.String)";
    private static final double P = 0.05;

    @Test
    void observedRateOverTenThousandCallsIsWithinBinomialBand() {
        int calls = 10_000;
        int hits = 0;
        for (int i = 0; i < calls; i++) {
            if (DragonAttack.fires(42L, SIGNATURE, i, P)) {
                hits++;
            }
        }
        assertWithinBinomialBand("sequential calls", hits, calls, P);
    }

    @Test
    void observedRateAcrossTenThousandSeedsIsWithinBinomialBand() {
        int seeds = 10_000;
        int hits = 0;
        for (long seed = 0; seed < seeds; seed++) {
            if (DragonAttack.fires(seed, SIGNATURE, 0L, P)) {
                hits++;
            }
        }
        assertWithinBinomialBand("first decision across seeds", hits, seeds, P);
    }

    @Test
    void consecutiveSeedsAreNotCorrelated() {
        // For two independent 5% sequences the expected Hamming distance is 2p(1-p) per call.
        int calls = 500;
        int pairs = 200;
        long total = 0;
        for (int k = 0; k < pairs; k++) {
            long a = 1_000L + k;
            int hamming = 0;
            for (int i = 0; i < calls; i++) {
                if (DragonAttack.fires(a, SIGNATURE, i, P)
                        != DragonAttack.fires(a + 1, SIGNATURE, i, P)) {
                    hamming++;
                }
            }
            total += hamming;
            assertTrue(hamming > 20,
                    "seed " + a + " and " + (a + 1) + " produced suspiciously similar sequences ("
                            + hamming + "/" + calls + " differing)");
        }
        double average = total / (double) pairs;
        double expected = calls * 2 * P * (1 - P); // 47.5
        double sd = Math.sqrt(calls * 2 * P * (1 - P)); // ~6.7 per pair
        assertTrue(Math.abs(average - expected) < 5 * sd,
                "average Hamming distance between seeds differing by 1 was " + average
                        + ", expected ~" + expected);
    }

    @Test
    void signaturesDifferingByOneCharacterAreNotCorrelated() {
        int calls = 5_000;
        String a = "dev.realmframework.fixtures.Guild#lookup(java.lang.String)";
        String b = "dev.realmframework.fixtures.Guild#lookuQ(java.lang.String)";
        int hamming = 0;
        for (int i = 0; i < calls; i++) {
            if (DragonAttack.fires(42L, a, i, P) != DragonAttack.fires(42L, b, i, P)) {
                hamming++;
            }
        }
        double expected = calls * 2 * P * (1 - P); // 475
        double sd = Math.sqrt(calls * 2 * P * (1 - P)); // ~20.7
        assertTrue(Math.abs(hamming - expected) < 5 * sd,
                "near-identical signatures produced Hamming distance " + hamming
                        + ", expected ~" + expected);
    }

    @Test
    void decisionsAreSpreadUniformlyAcrossTheCallIndex() {
        int calls = 10_000;
        int[] buckets = new int[10];
        for (int i = 0; i < calls; i++) {
            if (DragonAttack.fires(42L, SIGNATURE, i, P)) {
                buckets[i * 10 / calls]++;
            }
        }
        // Expected 50 per bucket, sd ~6.9; a wide [15, 90] band catches gross clustering only.
        for (int bucket = 0; bucket < buckets.length; bucket++) {
            assertTrue(buckets[bucket] >= 15 && buckets[bucket] <= 90,
                    "bucket " + bucket + " held " + buckets[bucket] + " hits, expected ~50 ("
                            + java.util.Arrays.toString(buckets) + ")");
        }
    }

    @Test
    void longestIdenticalRunIsNotPathologicallyLong() {
        int calls = 10_000;
        int longest = 0;
        int run = 0;
        boolean previous = false;
        for (int i = 0; i < calls; i++) {
            boolean current = DragonAttack.fires(42L, SIGNATURE, i, P);
            if (i > 0 && current == previous) {
                run++;
            } else {
                run = 1;
            }
            previous = current;
            longest = Math.max(longest, run);
        }
        // For a 5% process the expected longest all-false run over 10k calls is ~179; anything
        // beyond 400 would indicate clustering rather than chance.
        assertTrue(longest < 400, "longest identical run was " + longest + " over " + calls + " calls");
    }

    private static void assertWithinBinomialBand(String what, int hits, int trials, double p) {
        double mean = trials * p;
        double sd = Math.sqrt(trials * p * (1 - p));
        double low = mean - 5 * sd;
        double high = mean + 5 * sd;
        assertTrue(hits >= low && hits <= high,
                what + ": observed " + hits + "/" + trials + " = " + (hits / (double) trials)
                        + " is outside the 5-sigma binomial band [" + low + ", " + high + "]");
    }
}
