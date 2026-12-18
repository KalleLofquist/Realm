package dev.realmframework.core.calamity;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DragonAttackDeterminismTest {

    private static final String SIGNATURE = "dev.realmframework.fixtures.TreasuryGuild#lookup(java.lang.String)";
    private static final int ITERATIONS = 200;
    private static final double PROBABILITY = DragonAttack.DEFAULT_PROBABILITY;

    @AfterEach
    void restoreProperty() {
        System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
    }

    @Test
    void sameSeedProducesIdenticalDecisionSequence() {
        boolean[] first = sequence(42L, SIGNATURE, PROBABILITY);
        boolean[] second = sequence(42L, SIGNATURE, PROBABILITY);
        assertArrayEquals(first, second);
        // The default 5% probability should produce both hits and misses over 200 calls, making
        // this a meaningful comparison rather than two all-false arrays.
        assertTrue(countTrue(first) > 0, "expected at least one dragon hit in 200 calls at 5%");
        assertTrue(countTrue(first) < ITERATIONS, "expected at least one miss in 200 calls at 5%");
    }

    @Test
    void differentSeedsProduceDifferentDecisionSequences() {
        boolean[] first = sequence(42L, SIGNATURE, PROBABILITY);
        boolean[] second = sequence(43L, SIGNATURE, PROBABILITY);
        assertFalse(Arrays.equals(first, second),
                "different seeds must not produce the same 200-call decision sequence");
    }

    @Test
    void differentMethodsProduceDifferentDecisionSequences() {
        boolean[] first = sequence(42L, SIGNATURE, PROBABILITY);
        boolean[] second = sequence(42L, "dev.realmframework.fixtures.TreasuryGuild#transfer(Gold)", PROBABILITY);
        assertFalse(Arrays.equals(first, second));
    }

    @Test
    void probabilityZeroNeverFiresAndOneAlwaysFires() {
        for (long i = 0; i < 50; i++) {
            assertFalse(DragonAttack.fires(42L, SIGNATURE, i, 0.0));
            assertTrue(DragonAttack.fires(42L, SIGNATURE, i, 1.0));
        }
    }

    @Test
    void callIndexAdvancesTheSequence() {
        boolean[] first = sequence(42L, SIGNATURE, PROBABILITY);
        boolean[] second = new boolean[ITERATIONS];
        for (int i = 0; i < ITERATIONS; i++) {
            second[i] = DragonAttack.fires(42L, SIGNATURE, 10_000L + i, PROBABILITY);
        }
        assertFalse(Arrays.equals(first, second));
    }

    @Test
    void probabilityDefaultsToFivePercentAndCanBeOverridden() {
        assertEquals(0.05, DragonAttack.probabilityFromSystem());
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.25");
        assertEquals(0.25, DragonAttack.probabilityFromSystem());
    }

    @Test
    void invalidProbabilityFailsFastWithDiagnostic() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "2.5");
        RealmDispute dispute = assertThrows(RealmDispute.class, DragonAttack::probabilityFromSystem);
        assertEquals(DiagnosticCodes.CFG_INVALID_PROBABILITY, dispute.diagnostic().code());
        assertTrue(dispute.getMessage().contains("REALM-CFG-002"));

        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "not-a-number");
        RealmDispute unparsable = assertThrows(RealmDispute.class, DragonAttack::probabilityFromSystem);
        assertEquals(DiagnosticCodes.CFG_INVALID_PROBABILITY, unparsable.diagnostic().code());
    }

    private static boolean[] sequence(long seed, String signature, double probability) {
        boolean[] decisions = new boolean[ITERATIONS];
        for (int i = 0; i < ITERATIONS; i++) {
            decisions[i] = DragonAttack.fires(seed, signature, i, probability);
        }
        return decisions;
    }

    private static int countTrue(boolean[] values) {
        int count = 0;
        for (boolean value : values) {
            if (value) {
                count++;
            }
        }
        return count;
    }
}
