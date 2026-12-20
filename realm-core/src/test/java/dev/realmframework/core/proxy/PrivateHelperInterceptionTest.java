package dev.realmframework.core.proxy;

import dev.realmframework.core.Banner;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.fixtures.privatehelper.besieged.PrivateBesiegedMethodGuild;
import dev.realmframework.fixtures.privatehelper.besieged.PrivateBesiegedMethodKingdom;
import dev.realmframework.fixtures.privatehelper.helper.PrivateHelperGuild;
import dev.realmframework.fixtures.privatehelper.helper.PrivateHelperKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unannotated {@code private} helper methods on a besieged Guild are safe: they run on the real
 * target instance when reached through an intercepted public entry point. A {@code private}
 * {@code @UnderSiege} method still cannot be observed and yields REALM-CAL-001.
 */
class PrivateHelperInterceptionTest {

    private String savedProbability;

    @BeforeEach
    void saveProbability() {
        savedProbability = System.getProperty(DragonAttack.PROBABILITY_PROPERTY);
    }

    @AfterEach
    void restoreProbability() {
        if (savedProbability == null) {
            System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
        } else {
            System.setProperty(DragonAttack.PROBABILITY_PROPERTY, savedProbability);
        }
    }

    @Test
    void unannotatedPrivateHelperIsAllowedAndProxied() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(PrivateHelperKingdom.class)) {
            PrivateHelperGuild guild = handle.bean(PrivateHelperGuild.class);
            assertNotEquals(PrivateHelperGuild.class, guild.getClass(), "the Guild must be proxied");
            assertFalse(handle.diagnostics().recorded().stream()
                            .anyMatch(d -> d.code().equals(DiagnosticCodes.CAL_SEALED_GUILD)),
                    "an unannotated private helper must not emit REALM-CAL-001");
            assertEquals(7, guild.guarded(), "the private helper must observe the real instance state");
        }
    }

    @Test
    void classLevelBesiegedEntryPointStillTriggersDragon() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(PrivateHelperKingdom.class)) {
            PrivateHelperGuild guild = handle.bean(PrivateHelperGuild.class);
            assertThrows(DragonAttackException.class, guild::guarded);
        }
    }

    @Test
    void privateBesiegedMethodEmitsRealmCal001AndLeavesGuildUnwrapped() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(PrivateBesiegedMethodKingdom.class)) {
            assertTrue(handle.diagnostics().recorded().stream()
                            .anyMatch(d -> d.code().equals(DiagnosticCodes.CAL_SEALED_GUILD)
                                    && d.technical().contains("hidden")
                                    && d.technical().contains("private")),
                    "a private @UnderSiege method must emit REALM-CAL-001 naming the method");
            PrivateBesiegedMethodGuild guild = handle.bean(PrivateBesiegedMethodGuild.class);
            assertEquals(PrivateBesiegedMethodGuild.class, guild.getClass(),
                    "Guild with a private besieged method is left unwrapped");
            assertEquals("open", guild.open());
        }
    }
}
