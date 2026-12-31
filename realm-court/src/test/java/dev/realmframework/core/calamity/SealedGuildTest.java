package dev.realmframework.core.calamity;

import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.fixtures.finalguild.FinalGuildKingdom;
import dev.realmframework.fixtures.finalguild.SealedGuild;
import dev.realmframework.fixtures.finalmethod.FinalMethodGuild;
import dev.realmframework.fixtures.finalmethod.FinalMethodKingdom;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SealedGuildTest {

    private static final String SEALED_PHRASE =
            "This Guild is sealed by royal decree and cannot be observed by the King's spies...";

    @Test
    void finalGuildEmitsRealmCal001AndStartupStillSucceeds() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(FinalGuildKingdom.class)) {
            List<RealmDiagnostic> diagnostics = handle.diagnostics().recorded();
            RealmDiagnostic sealed = diagnostics.stream()
                    .filter(d -> d.code().equals(DiagnosticCodes.CAL_SEALED_GUILD))
                    .findFirst()
                    .orElse(null);

            assertNotNull(sealed, "a final Guild must produce REALM-CAL-001");
            assertEquals(Severity.WARN, sealed.severity());
            assertTrue(sealed.medieval().contains(SEALED_PHRASE), sealed.medieval());
            assertTrue(sealed.technical().contains("final"), sealed.technical());
            assertFalse(sealed.remedy().isBlank());

            SealedGuild guild = handle.bean(SealedGuild.class);
            assertEquals(SealedGuild.class, guild.getClass(), "final Guild is left unwrapped");
            assertEquals("sealed", guild.declare(), "the Guild still works, just unobserved");
        } finally {
            System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
        }
    }

    @Test
    void finalBesiegedMethodEmitsRealmCal001WithoutFailingStartup() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(FinalMethodKingdom.class)) {
            RealmDiagnostic sealed = handle.diagnostics().recorded().stream()
                    .filter(d -> d.code().equals(DiagnosticCodes.CAL_SEALED_GUILD))
                    .findFirst()
                    .orElse(null);

            assertNotNull(sealed, "a final @UnderSiege method must produce REALM-CAL-001");
            assertTrue(sealed.medieval().contains(SEALED_PHRASE), sealed.medieval());
            assertTrue(sealed.technical().contains("sealedMethod"), sealed.technical());

            FinalMethodGuild guild = handle.bean(FinalMethodGuild.class);
            assertEquals(FinalMethodGuild.class, guild.getClass(), "Guild with final besieged method is left unwrapped");
            assertEquals("sealed", guild.sealedMethod());
            assertEquals("open", guild.openMethod());
        } finally {
            System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
        }
    }
}
