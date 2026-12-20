package dev.realmframework.core.proxy;

import dev.realmframework.core.Banner;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.fixtures.contract.ContractGuild;
import dev.realmframework.fixtures.contract.ContractKingdom;
import dev.realmframework.fixtures.finalhelper.FinalHelperGuild;
import dev.realmframework.fixtures.finalhelper.FinalHelperKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for two proxy-seam correctness requirements.
 *
 * <p>Requirement 1: when a Guild overrides {@code toString}/{@code hashCode}/{@code equals}, those
 * methods must still bypass the interception chain (detected by name+signature, not by declaring
 * class).
 *
 * <p>Requirement 2: a Guild with a {@code final} method cannot be safely proxied because the
 * final method would execute on the uninitialised proxy shell. Such Guilds are rejected with
 * REALM-CAL-001, leaving them unwrapped and functional.
 */
class ProxyContractDefectTest {

    @AfterEach
    void restoreProperty() {
        System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
    }

    @Test
    void objectContractMethodsMustBypassTheChainEvenWhenOverridden() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(ContractKingdom.class)) {
            ContractGuild guild = handle.bean(ContractGuild.class);
            assertNotEquals(ContractGuild.class, guild.getClass(), "the Guild must be proxied");

            // The dragon is genuinely live on bespoke methods:
            assertThrows(DragonAttackException.class, guild::ping);

            // ...but the Object contract must never be intercepted.
            assertDoesNotThrow(guild::toString,
                    "overridden toString() must bypass the calamity chain");
            assertDoesNotThrow(guild::hashCode,
                    "overridden hashCode() must bypass the calamity chain");
            assertDoesNotThrow(() -> guild.equals(guild),
                    "overridden equals() must bypass the calamity chain");
        }
    }

    @Test
    void finalNonBesiegedMethodMustObserveTheRealInstanceState() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(FinalHelperKingdom.class)) {
            FinalHelperGuild guild = handle.bean(FinalHelperGuild.class);
            // A Guild with a final non-overridable method cannot be safely proxied: the container
            // emits REALM-CAL-001 and leaves the guild unwrapped.
            assertEquals(FinalHelperGuild.class, guild.getClass(),
                    "Guild with a final method must be left unwrapped");
            assertTrue(handle.diagnostics().recorded().stream()
                            .anyMatch(d -> d.code().equals(dev.realmframework.core.diagnostics.DiagnosticCodes.CAL_SEALED_GUILD)),
                    "a Guild with a final method must produce REALM-CAL-001");
            assertEquals("guarded", guild.besieged());
            assertEquals(7, guild.helper(),
                    "the real (unwrapped) instance must return the correct field value");
        }
    }
}
