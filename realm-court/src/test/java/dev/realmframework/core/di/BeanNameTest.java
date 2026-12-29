package dev.realmframework.core.di;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.Scope;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.m1names.basic.BlankNamedGuild;
import dev.realmframework.fixtures.m1names.basic.NamesBasicKingdom;
import dev.realmframework.fixtures.m1names.basic.TreasuryGuild;
import dev.realmframework.fixtures.m1names.basic.VaultGuild;
import dev.realmframework.fixtures.m1names.duplicate.NamesDuplicateKingdom;
import dev.realmframework.fixtures.m1names.duplicatedefault.NamesDuplicateDefaultKingdom;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M1 bean names: default decapitalized names, trimmed explicit names, blank meaning default,
 * lookup by name via {@code handle.bean(String)} and {@code Container.get(String)}, unknown name
 * diagnostics and duplicate-name boot failures.
 */
class BeanNameTest {

    @Test
    void namedBeansAreReachableByDefaultTrimmedAndBlankNames() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(NamesBasicKingdom.class)) {
            Container container = ((RealmRuntime) handle).container();

            TreasuryGuild treasury = (TreasuryGuild) handle.bean("treasuryGuild");
            assertSame(handle.bean(TreasuryGuild.class), treasury, "default name lookup returns the singleton");
            assertSame(treasury, container.get("treasuryGuild"), "Container.get(String) returns the same singleton");
            assertSame(treasury, container.get(TreasuryGuild.class));

            VaultGuild vault = (VaultGuild) handle.bean("RoyalVault");
            assertSame(vault, handle.bean(VaultGuild.class),
                    "trimmed explicit name selects the Guild (case is preserved)");
            assertSame(vault, container.get("RoyalVault"));

            BlankNamedGuild blank = (BlankNamedGuild) handle.bean("blankNamedGuild");
            assertSame(blank, handle.bean(BlankNamedGuild.class), "blank explicit name falls back to the default");

            Map<String, String> nameByType = new LinkedHashMap<>();
            for (Container.Definition definition : container.definitions()) {
                nameByType.put(definition.type().getSimpleName(), definition.name());
                assertEquals(Scope.SINGLETON, definition.scope());
                assertNull(definition.qualifier());
            }
            assertEquals("treasuryGuild", nameByType.get("TreasuryGuild"));
            assertEquals("RoyalVault", nameByType.get("VaultGuild"));
            assertEquals("blankNamedGuild", nameByType.get("BlankNamedGuild"));
        }
    }

    @Test
    void unknownUntrimmedAndWrongCaseNamesFailWithRealmDi001() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(NamesBasicKingdom.class)) {
            for (String name : List.of("noSuchGuild", "  RoyalVault  ", "royalVault", "royalvault")) {
                RealmDispute dispute = assertThrows(RealmDispute.class, () -> handle.bean(name), name);
                RealmDiagnostic diagnostic = dispute.diagnostic();
                assertEquals(DiagnosticCodes.DI_MISSING_BEAN, diagnostic.code(), name);
                assertEquals(Severity.ERROR, diagnostic.severity(), name);
                assertTrue(dispute.getMessage().contains("REALM-DI-001"), dispute.getMessage());
                assertTrue(diagnostic.technical().contains(name), diagnostic.technical());
                assertFalse(diagnostic.medieval().isBlank());
                assertFalse(diagnostic.remedy().isBlank());
            }

            Container container = ((RealmRuntime) handle).container();
            RealmDispute direct = assertThrows(RealmDispute.class, () -> container.get("noSuchGuild"));
            assertEquals(DiagnosticCodes.DI_MISSING_BEAN, direct.diagnostic().code());
            assertTrue(direct.diagnostic().technical().contains("noSuchGuild"),
                    direct.diagnostic().technical());
        }
    }

    @Test
    void duplicateExplicitNamesFailBootWithRealmDi006() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(NamesDuplicateKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_DUPLICATE_BEAN_NAME, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-006"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("'shared'"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("FirstDupGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("SecondDupGuild"), diagnostic.technical());
        assertTrue(diagnostic.medieval().contains("shared"), diagnostic.medieval());
        assertTrue(diagnostic.remedy().contains("shared"), diagnostic.remedy());
    }

    @Test
    void defaultNameCollidingWithExplicitNameFailsBootWithRealmDi006() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(NamesDuplicateDefaultKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_DUPLICATE_BEAN_NAME, diagnostic.code());
        assertTrue(dispute.getMessage().contains("REALM-DI-006"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("'alphaGuild'"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("AlphaGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("ShadowGuild"), diagnostic.technical());
    }
}
