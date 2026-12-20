package dev.realmframework.core;

import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.fixtures.treasury.TreasuryFixtureGuild;
import dev.realmframework.fixtures.treasury.TreasuryFixtureKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Documents how the M0 calamity configuration is isolated between realms. The probability is read
 * from a JVM-wide system property once, at boot, and captured into each interceptor; it is not
 * re-read per request. That makes sequentially booted realms independent, but it also means two
 * boots cannot be configured independently without mutating global state between them, and
 * concurrent boots race on the property. This is why the suite runs with
 * {@code maxParallelForks = 1} and tests restore the property in {@code @AfterEach}.
 */
class RealmIsolationTest {

    @AfterEach
    void restoreProperty() {
        System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
    }

    @Test
    void eachRealmCapturesTheProbabilityAtBoot() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle calm = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
            try (RealmHandle storm = Realm.builder().seed(42).banner(Banner.OFF)
                    .establish(TreasuryFixtureKingdom.class)) {
                TreasuryFixtureGuild calmGuild = calm.bean(TreasuryFixtureGuild.class);
                TreasuryFixtureGuild stormGuild = storm.bean(TreasuryFixtureGuild.class);

                assertEquals("king", calmGuild.lookup("king").holder(),
                        "the calm realm captured probability 0.0 at boot");
                assertThrows(DragonAttackException.class, () -> stormGuild.lookup("king"),
                        "the storm realm captured probability 1.0 at boot");
            }
        }
    }

    @Test
    void changingThePropertyAfterBootDoesNotAffectARunningRealm() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            TreasuryFixtureGuild guild = handle.bean(TreasuryFixtureGuild.class);
            System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
            for (int i = 0; i < 100; i++) {
                assertEquals("king", guild.lookup("king").holder(),
                        "a running realm must not re-read the global property");
            }
        }
    }
}
