package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalamityRollTest {

    private static final String SIGNATURE = "dev.realmframework.fixtures.Guild#work(java.lang.String)";
    private static final int ITERATIONS = 200;

    @Test
    void sameSeedProducesTheSamePlagueAndPeasantSequences() {
        double[] plagueFirst = rolls(42L, Calamity.PLAGUE);
        double[] plagueSecond = rolls(42L, Calamity.PLAGUE);
        double[] peasantFirst = rolls(42L, Calamity.PEASANT_REBELLION);
        double[] peasantSecond = rolls(42L, Calamity.PEASANT_REBELLION);

        assertArrayEquals(plagueFirst, plagueSecond);
        assertArrayEquals(peasantFirst, peasantSecond);
    }

    @Test
    void differentSeedsAndMethodsProduceDifferentSequences() {
        assertFalse(Arrays.equals(rolls(42L, Calamity.PLAGUE), rolls(43L, Calamity.PLAGUE)));
        assertFalse(Arrays.equals(rolls(42L, Calamity.PEASANT_REBELLION),
                rolls(43L, Calamity.PEASANT_REBELLION)));
        assertFalse(Arrays.equals(rolls(42L, Calamity.PLAGUE),
                rolls(42L, Calamity.PLAGUE, "other#signature()")));
    }

    @Test
    void calamitiesProduceIndependentSequences() {
        double[] dragon = rolls(42L, Calamity.DRAGON_ATTACK);
        double[] plague = rolls(42L, Calamity.PLAGUE);
        double[] peasant = rolls(42L, Calamity.PEASANT_REBELLION);

        assertFalse(Arrays.equals(dragon, plague));
        assertFalse(Arrays.equals(dragon, peasant));
        assertFalse(Arrays.equals(plague, peasant));
    }

    @Test
    void dragonRollAndDecisionStayBitIdenticalToDragonAttack() {
        for (long i = 0; i < ITERATIONS; i++) {
            double expectedRoll = DragonAttack.roll(42L, SIGNATURE, i);
            assertEquals(expectedRoll, CalamityRoll.roll(42L, Calamity.DRAGON_ATTACK, SIGNATURE, i));
            assertEquals(DragonAttack.fires(42L, SIGNATURE, i, 0.5),
                    CalamityRoll.fires(42L, Calamity.DRAGON_ATTACK, SIGNATURE, i, 0.5));
        }
    }

    @Test
    void rollsStayInUnitIntervalAndProbabilityBoundsAreHonoured() {
        for (Calamity calamity : new Calamity[]{Calamity.PLAGUE, Calamity.PEASANT_REBELLION}) {
            for (long i = 0; i < ITERATIONS; i++) {
                double roll = CalamityRoll.roll(42L, calamity, SIGNATURE, i);
                assertTrue(roll >= 0.0 && roll < 1.0, "roll out of range: " + roll);
                assertFalse(CalamityRoll.fires(42L, calamity, SIGNATURE, i, 0.0));
                assertTrue(CalamityRoll.fires(42L, calamity, SIGNATURE, i, 1.0));
            }
        }
    }

    @Test
    void decisionsAtHalfProbabilityProduceHitsAndMisses() {
        for (Calamity calamity : new Calamity[]{Calamity.PLAGUE, Calamity.PEASANT_REBELLION}) {
            int hits = 0;
            for (long i = 0; i < ITERATIONS; i++) {
                CalamityRoll.Decision decision = CalamityRoll.decide(42L, calamity, SIGNATURE, i, 0.5);
                assertEquals(decision.roll() < 0.5, decision.fires());
                if (decision.fires()) {
                    hits++;
                }
            }
            assertTrue(hits > 0 && hits < ITERATIONS,
                    calamity + " should have both hits and misses at p=0.5, got " + hits);
        }
    }

    @Test
    void plagueAndPeasantHelpersDelegateToCalamityRoll() {
        for (long i = 0; i < 50; i++) {
            assertEquals(CalamityRoll.roll(7L, Calamity.PLAGUE, SIGNATURE, i),
                    Plague.decide(7L, SIGNATURE, i, 0.5).roll());
            assertEquals(CalamityRoll.roll(7L, Calamity.PEASANT_REBELLION, SIGNATURE, i),
                    PeasantRebellion.decide(7L, SIGNATURE, i, 0.5).roll());
            assertEquals(CalamityRoll.fires(7L, Calamity.PLAGUE, SIGNATURE, i, 0.5),
                    Plague.fires(7L, SIGNATURE, i, 0.5));
            assertEquals(CalamityRoll.fires(7L, Calamity.PEASANT_REBELLION, SIGNATURE, i, 0.5),
                    PeasantRebellion.fires(7L, SIGNATURE, i, 0.5));
        }
    }

    @Test
    void plagueEffectiveDelayScalesWithSeverityAndRespectsCap() {
        assertEquals(250L, Plague.effectiveDelayMillis(250L, 1.0, 5_000L));
        assertEquals(125L, Plague.effectiveDelayMillis(250L, 0.5, 5_000L));
        assertEquals(50L, Plague.effectiveDelayMillis(100L, 0.5, 5_000L));
        assertEquals(51L, Plague.effectiveDelayMillis(101L, 0.5, 5_000L), "fractional millis round");
        assertEquals(10L, Plague.effectiveDelayMillis(500L, 1.0, 10L), "capped by max delay");
        assertEquals(0L, Plague.effectiveDelayMillis(250L, 0.0, 5_000L), "severity 0 disables the delay");
        assertEquals(0L, Plague.effectiveDelayMillis(0L, 1.0, 5_000L), "zero base delay");
        assertEquals(0L, Plague.effectiveDelayMillis(250L, 1.0, 0L), "zero maximum delay");
    }

    @Test
    void nonDragonRollsDifferFromDragonForTheSameInputs() {
        assertNotEquals(DragonAttack.roll(42L, SIGNATURE, 0L),
                CalamityRoll.roll(42L, Calamity.PLAGUE, SIGNATURE, 0L));
        assertNotEquals(DragonAttack.roll(42L, SIGNATURE, 0L),
                CalamityRoll.roll(42L, Calamity.PEASANT_REBELLION, SIGNATURE, 0L));
    }

    private static double[] rolls(long seed, Calamity calamity) {
        return rolls(seed, calamity, SIGNATURE);
    }

    private static double[] rolls(long seed, Calamity calamity, String signature) {
        double[] values = new double[ITERATIONS];
        for (int i = 0; i < ITERATIONS; i++) {
            values[i] = CalamityRoll.roll(seed, calamity, signature, i);
        }
        return values;
    }
}
