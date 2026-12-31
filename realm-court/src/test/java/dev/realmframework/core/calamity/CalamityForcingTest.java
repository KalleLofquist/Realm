package dev.realmframework.core.calamity;

import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.Banner;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.fixtures.proxy.ProxyFixtureKingdom;
import dev.realmframework.fixtures.proxy.SpyGuild;
import dev.realmframework.fixtures.treasury.TreasuryFixtureGuild;
import dev.realmframework.fixtures.treasury.TreasuryFixtureKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Realm-level forcing and determinism: proves the interceptor (not just the pure decision
 * function) is deterministic, that forcing works end to end, and that undeclared/other calamities
 * stay inert.
 */
class CalamityForcingTest {

    @AfterEach
    void restoreProperty() {
        System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
    }

    @Test
    void probabilityOneMakesEveryCoveredCallFail() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = boot(TreasuryFixtureKingdom.class)) {
            TreasuryFixtureGuild guild = handle.bean(TreasuryFixtureGuild.class);
            for (int i = 0; i < 25; i++) {
                DragonAttackException e = assertThrows(DragonAttackException.class,
                        () -> guild.lookup("king"), "call " + i + " must be hit at probability 1.0");
                assertEquals("REALM-CAL-002", e.diagnostic().code());
            }
        }
    }

    @Test
    void probabilityZeroNeverFails() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = boot(TreasuryFixtureKingdom.class)) {
            TreasuryFixtureGuild guild = handle.bean(TreasuryFixtureGuild.class);
            for (int i = 0; i < 1_000; i++) {
                assertEquals("king", guild.lookup("king").holder(), "call " + i + " must not fail");
            }
        }
    }

    @Test
    void sameSeedProducesTheSameFailureIndicesAcrossSeparateBoots() {
        List<Integer> first = failureIndices(42L, 300);
        List<Integer> second = failureIndices(42L, 300);
        assertEquals(first, second, "two boots with seed 42 must fail on the same call indices");
        assertFalse(first.isEmpty(), "expected some dragon hits at 5% over 300 calls");
        assertTrue(first.size() < 300, "expected some misses at 5% over 300 calls");
    }

    @Test
    void differentSeedsProduceDifferentFailureIndices() {
        assertNotEquals(failureIndices(42L, 300), failureIndices(43L, 300));
    }

    @Test
    void dragonDoesNotFireWhenOnlyPlagueIsDeclared() {
        // SpyGuild declares only PLAGUE. It is proxied, but DRAGON_ATTACK is not declared, so even
        // probability 1.0 must leave it untouched (the plague may merely delay it).
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = boot(ProxyFixtureKingdom.class)) {
            SpyGuild guild = handle.bean(SpyGuild.class);
            assertNotEquals(SpyGuild.class, guild.getClass(), "PLAGUE-declaring Guild is still proxied");
            for (int i = 0; i < 50; i++) {
                assertEquals("Hello, Realm!", guild.greet("Realm"));
            }
        }
    }

    private static List<Integer> failureIndices(long seed, int calls) {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.05");
        List<Integer> failures = new ArrayList<>();
        try (RealmHandle handle = Realm.builder().seed(seed).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            TreasuryFixtureGuild guild = handle.bean(TreasuryFixtureGuild.class);
            for (int i = 0; i < calls; i++) {
                try {
                    guild.lookup("king");
                } catch (DragonAttackException e) {
                    failures.add(i);
                }
            }
        }
        return failures;
    }

    private static RealmHandle boot(Class<?> kingdom) {
        return Realm.builder().seed(42).port(0).banner(Banner.OFF).establish(kingdom);
    }
}
