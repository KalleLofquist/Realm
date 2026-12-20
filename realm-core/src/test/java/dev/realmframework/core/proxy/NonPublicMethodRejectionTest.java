package dev.realmframework.core.proxy;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.fixtures.nonpublic.packageprivate.PackagePrivateMethodGuild;
import dev.realmframework.fixtures.nonpublic.packageprivate.PackagePrivateMethodKingdom;
import dev.realmframework.fixtures.nonpublic.protectedmethod.ProtectedMethodGuild;
import dev.realmframework.fixtures.nonpublic.protectedmethod.ProtectedMethodKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Package-private and protected instance methods cannot be overridden by the subclass proxy and
 * would execute on the uninitialised proxy shell, so a besieged Guild declaring one is rejected
 * with REALM-CAL-001 and left unwrapped.
 */
class NonPublicMethodRejectionTest {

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
    void packagePrivateMethodEmitsRealmCal001AndLeavesGuildUnwrapped() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(PackagePrivateMethodKingdom.class)) {
            RealmDiagnostic diagnostic = sealedDiagnostic(handle);
            assertNotNull(diagnostic, "a package-private instance method must emit REALM-CAL-001");
            assertTrue(diagnostic.technical().contains("PackagePrivateMethodGuild#hidden()"),
                    diagnostic.technical());
            assertGeneralRemedy(diagnostic);

            PackagePrivateMethodGuild guild = handle.bean(PackagePrivateMethodGuild.class);
            assertEquals(PackagePrivateMethodGuild.class, guild.getClass(),
                    "Guild with a package-private method is left unwrapped");
            assertEquals("open", guild.open());
        }
    }

    @Test
    void protectedMethodEmitsRealmCal001AndLeavesGuildUnwrapped() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(ProtectedMethodKingdom.class)) {
            RealmDiagnostic diagnostic = sealedDiagnostic(handle);
            assertNotNull(diagnostic, "a protected instance method must emit REALM-CAL-001");
            assertTrue(diagnostic.technical().contains("ProtectedMethodGuild#guarded()"),
                    diagnostic.technical());
            assertGeneralRemedy(diagnostic);

            ProtectedMethodGuild guild = handle.bean(ProtectedMethodGuild.class);
            assertEquals(ProtectedMethodGuild.class, guild.getClass(),
                    "Guild with a protected method is left unwrapped");
            assertEquals("open", guild.open());
        }
    }

    private static RealmDiagnostic sealedDiagnostic(RealmHandle handle) {
        return handle.diagnostics().recorded().stream()
                .filter(d -> d.code().equals(DiagnosticCodes.CAL_SEALED_GUILD))
                .findFirst()
                .orElse(null);
    }

    private static void assertGeneralRemedy(RealmDiagnostic diagnostic) {
        String remedy = diagnostic.remedy();
        assertFalse(remedy.isBlank(), "remedy must not be blank");
        assertFalse(remedy.startsWith("Remove 'final' from the Guild class"),
                "remedy must not assume 'final' is the only sealed reason: " + remedy);
        assertTrue(remedy.contains("public"), remedy);
        assertTrue(remedy.contains("unannotated private helpers are allowed"), remedy);
    }
}
