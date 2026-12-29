package dev.realmframework.core;

import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.m1edicts.edicts.EdictsGuild;
import dev.realmframework.fixtures.m1edicts.edicts.EdictsKingdom;
import dev.realmframework.fixtures.m1edicts.invalidvalue.InvalidEdictKingdom;
import dev.realmframework.fixtures.m1edicts.missingrequired.MissingEdictKingdom;
import dev.realmframework.fixtures.m1edicts.prototype.PrototypeEdictsGuild;
import dev.realmframework.fixtures.m1edicts.prototype.PrototypeEdictsKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests for M1 YAML configuration ("Royal Edicts"): boot-time loading from the test
 * classpath resources, profile selection and merging, the framework-provided {@link Edicts} bean
 * and configuration diagnostics propagated from Guild constructors.
 */
class EdictsIntegrationTest {

    private String savedProfilesProperty;
    private String savedBannerProperty;

    @BeforeEach
    void setUp() {
        savedProfilesProperty = System.getProperty(Realm.PROFILES_PROPERTY);
        savedBannerProperty = System.getProperty(Realm.BANNER_PROPERTY);
        System.clearProperty(Realm.PROFILES_PROPERTY);
        System.clearProperty(Realm.BANNER_PROPERTY);
    }

    @AfterEach
    void tearDown() {
        restoreProperty(Realm.PROFILES_PROPERTY, savedProfilesProperty);
        restoreProperty(Realm.BANNER_PROPERTY, savedBannerProperty);
    }

    // ---------------------------------------------------------------- base document

    @Test
    void bootWithExplicitlyNoProfilesReadsBaseEdicts() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).profiles()
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);

            assertEquals("base", guild.provider());
            assertEquals(12, guild.guards());
            assertEquals(9000000000L, guild.levies());
            assertEquals(2.5, guild.tribute());
            assertTrue(guild.open());
            assertEquals(List.of("gold", "silver"), guild.coins());
            assertEquals(List.of(), guild.emptyList());
            assertEquals("deep-value", guild.nestedDeepKey());

            assertTrue(guild.has("edicts.removed"));
            assertTrue(guild.has("edicts.removedInProfile"));
            assertTrue(guild.has("edicts.removedTree.alpha"));
            assertTrue(guild.has("edicts.removedTree.beta"));
            assertFalse(guild.has("no.such.key"));
            assertFalse(guild.has("edicts.nested"));

            assertEquals(List.of(), guild.profiles());
        }
    }

    @Test
    void bootWithoutExplicitProfilesUsesBaseWhenNoPropertyIsSet() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);

            assertEquals("base", guild.provider());
            assertEquals(List.of(), guild.profiles());
        }
    }

    @Test
    void edictsBeanIsTheProvidedSingletonAndNotADefinition() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).profiles()
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);
            Edicts provided = handle.bean(Edicts.class);

            assertNotNull(provided);
            assertSame(provided, guild.edicts(), "the injected Edicts is the provided instance");
            assertSame(provided, handle.bean(Edicts.class), "lookups return the same singleton");

            Container container = ((RealmRuntime) handle).container();
            assertSame(provided, container.get(Edicts.class));

            assertTrue(container.beanTypes().stream().noneMatch(type -> type == Edicts.class),
                    "provided beans are not scanned bean types: " + container.beanTypes());
            assertTrue(container.definitions().stream().noneMatch(d -> d.type() == Edicts.class),
                    "provided beans are not definitions: " + container.definitions());
            assertEquals(List.of(EdictsGuild.class),
                    container.definitions().stream().map(Container.Definition::type).toList());
            assertEquals(List.of(EdictsGuild.class),
                    container.beans().stream().map(Container.Bean::type).toList(),
                    "provided beans are not in beans()");
        }
    }

    @Test
    void edictsIsNotCountedInTheBannerSubjectCount() {
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            try (RealmHandle handle = Realm.builder().banner(Banner.QUIET).profiles()
                    .establish(EdictsKingdom.class)) {
                assertNotNull(handle.bean(Edicts.class));
            }
        } finally {
            System.setOut(original);
        }
        String captured = buffer.toString(StandardCharsets.UTF_8);

        assertTrue(captured.contains("[REALM] 1 subject has been registered."), captured);
        assertFalse(captured.contains("2 subjects"), captured);
    }

    // ---------------------------------------------------------------- profiles

    @Test
    void devProfileOverridesBaseAndRemovesNullLeavesAndSubtrees() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).profiles("dev")
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);

            assertEquals("dev", guild.provider());
            assertEquals("dev-only", guild.edicts().get("edicts.devOnly"));
            assertEquals(List.of("copper"), guild.coins());
            assertEquals(List.of("dev"), guild.profiles());

            assertFalse(guild.has("edicts.removedInProfile"));
            assertFalse(guild.has("edicts.removedTree"));
            assertFalse(guild.has("edicts.removedTree.alpha"));
            assertFalse(guild.has("edicts.removedTree.beta"));

            assertTrue(guild.has("edicts.removed"), "unrelated base keys survive");
            assertTrue(guild.open(), "untouched base values survive");
            assertEquals(12, guild.guards());
        }
    }

    @Test
    void devAndProdProfilesMergeInDeclarationOrder() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).profiles("dev", "prod")
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);

            assertEquals("prod", guild.provider());
            assertFalse(guild.open());
            assertEquals("prod-only", guild.edicts().get("edicts.prodOnly"));
            assertEquals("dev-only", guild.edicts().get("edicts.devOnly"),
                    "values from the earlier profile survive");
            assertEquals("restored", guild.edicts().get("edicts.removedInProfile"),
                    "the later profile restores a key the earlier one removed");
            assertEquals(List.of("copper"), guild.coins());
            assertEquals(List.of("dev", "prod"), guild.profiles());
        }
    }

    @Test
    void builderTrimsProfileNames() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).profiles("  dev  ")
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);

            assertEquals(List.of("dev"), guild.profiles());
            assertEquals("dev", guild.provider());
        }
    }

    @Test
    void systemPropertySelectsActiveProfiles() {
        System.setProperty(Realm.PROFILES_PROPERTY, "prod");
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);

            assertEquals("prod", guild.provider());
            assertFalse(guild.open());
            assertEquals("prod-only", guild.edicts().get("edicts.prodOnly"));
            assertEquals(List.of("prod"), guild.profiles());
        }
    }

    @Test
    void commaSeparatedSystemPropertyIsTrimmedAndDeduplicated() {
        System.setProperty(Realm.PROFILES_PROPERTY, " dev , prod , dev ");
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);

            assertEquals(List.of("dev", "prod"), guild.profiles());
            assertEquals("prod", guild.provider());
            assertEquals("dev-only", guild.edicts().get("edicts.devOnly"));
        }
    }

    @Test
    void explicitBuilderProfilesOverrideTheSystemProperty() {
        System.setProperty(Realm.PROFILES_PROPERTY, "prod");
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).profiles("dev")
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);

            assertEquals(List.of("dev"), guild.profiles());
            assertEquals("dev", guild.provider());
        }
    }

    @Test
    void explicitEmptyBuilderProfilesOverrideTheSystemProperty() {
        System.setProperty(Realm.PROFILES_PROPERTY, "prod");
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).profiles()
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);

            assertEquals(List.of(), guild.profiles());
            assertEquals("base", guild.provider());
            assertTrue(guild.open());
        }
    }

    @Test
    void emptyProfileLoadsAsAnEmptyOverlayAndKeepsBaseValues() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).profiles("empty")
                .establish(EdictsKingdom.class)) {
            EdictsGuild guild = handle.bean(EdictsGuild.class);

            assertEquals("base", guild.provider());
            assertEquals(12, guild.guards());
            assertTrue(guild.has("edicts.removedTree.alpha"));
            assertEquals(List.of("empty"), guild.profiles());
        }
    }

    @Test
    void prototypeGuildInjectsTheProvidedEdictsAndIsExcludedFromBeans() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).profiles()
                .establish(PrototypeEdictsKingdom.class)) {
            PrototypeEdictsGuild first = handle.bean(PrototypeEdictsGuild.class);
            PrototypeEdictsGuild second = handle.bean(PrototypeEdictsGuild.class);

            assertNotSame(first, second, "prototype lookups create fresh instances");
            assertEquals("base", first.provider());
            assertEquals(12, first.guards());
            assertEquals("base", second.provider());
            assertEquals(12, second.guards());
            assertSame(first.edicts(), second.edicts(),
                    "every prototype instance receives the same provided Edicts");
            assertSame(handle.bean(Edicts.class), first.edicts());

            Container container = ((RealmRuntime) handle).container();
            assertSame(first.edicts(), container.get(Edicts.class));
            assertTrue(container.beans().isEmpty(), "prototype beans are excluded from beans()");
            assertTrue(container.beans().stream().noneMatch(bean -> bean.type() == Edicts.class));
            assertEquals(1, container.definitions().size(),
                    "the prototype is included in definitions()");
            assertEquals(PrototypeEdictsGuild.class, container.definitions().get(0).type());
            assertTrue(container.beanTypes().stream().noneMatch(type -> type == Edicts.class));
            assertTrue(container.definitions().stream()
                    .noneMatch(definition -> definition.type() == Edicts.class));
        }
    }

    // ---------------------------------------------------------------- boot-time CFG-003 failures

    @Test
    void brokenProfileResourcesFailBootWithCfg003() {
        Map<String, String> profileToResource = Map.of(
                "broken", "realm-broken.yml",
                "listroot", "realm-listroot.yml",
                "dup", "realm-dup.yml",
                "badshape", "realm-badshape.yml",
                "badkey", "realm-badkey.yml",
                "collision", "realm-collision.yml",
                "cycle", "realm-cycle.yml",
                "missing", "realm-missing.yml");

        for (Map.Entry<String, String> entry : profileToResource.entrySet()) {
            RealmDispute dispute = assertBootFailure(
                    () -> Realm.builder().banner(Banner.OFF).profiles(entry.getKey())
                            .establish(EdictsKingdom.class),
                    DiagnosticCodes.CFG_INVALID_CONFIG);
            assertTrue(dispute.diagnostic().technical().contains(entry.getValue()),
                    "profile '" + entry.getKey() + "' technical should mention "
                            + entry.getValue() + ": " + dispute.diagnostic().technical());
        }
    }

    @Test
    void invalidProfileNamesFailBootWithCfg003() {
        for (String name : List.of("bad name", "../etc", "a/b", ".", "..", "", "   ")) {
            RealmDispute dispute = assertBootFailure(
                    () -> Realm.builder().banner(Banner.OFF).profiles(name)
                            .establish(EdictsKingdom.class),
                    DiagnosticCodes.CFG_INVALID_CONFIG);
            assertFalse(dispute.diagnostic().technical().isBlank(),
                    "invalid profile failure must explain itself");
        }
    }

    @Test
    void invalidProfileNameFromSystemPropertyFailsBootWithCfg003() {
        System.setProperty(Realm.PROFILES_PROPERTY, "bad name");

        RealmDispute dispute = assertBootFailure(
                () -> Realm.builder().banner(Banner.OFF).establish(EdictsKingdom.class),
                DiagnosticCodes.CFG_INVALID_CONFIG);

        assertTrue(dispute.diagnostic().technical().contains("bad name"),
                dispute.diagnostic().technical());
    }

    @Test
    void builderRejectsNullProfileArguments() {
        assertThrows(NullPointerException.class, () -> Realm.builder().profiles((String[]) null));
        assertThrows(NullPointerException.class, () -> Realm.builder().profiles("dev", null));
    }

    // ---------------------------------------------------------------- constructor-thrown config failures

    @Test
    void missingRequiredEdictInGuildConstructorFailsBootWithCfg004() {
        RealmDispute dispute = assertBootFailure(
                () -> Realm.builder().banner(Banner.OFF).establish(MissingEdictKingdom.class),
                DiagnosticCodes.CFG_MISSING_KEY);

        assertTrue(dispute.diagnostic().technical().contains("no.such.key"),
                dispute.diagnostic().technical());
    }

    @Test
    void invalidEdictValueInGuildConstructorFailsBootWithCfg005() {
        RealmDispute dispute = assertBootFailure(
                () -> Realm.builder().banner(Banner.OFF).establish(InvalidEdictKingdom.class),
                DiagnosticCodes.CFG_INVALID_VALUE);

        assertTrue(dispute.diagnostic().technical().contains("edicts.provider"),
                dispute.diagnostic().technical());
        assertTrue(dispute.diagnostic().technical().contains("base"),
                dispute.diagnostic().technical());
    }

    // ---------------------------------------------------------------- constants

    @Test
    void realmAliasesTheEdictsConstants() {
        assertEquals(Edicts.PROFILES_PROPERTY, Realm.PROFILES_PROPERTY);
        assertEquals(Edicts.PROFILES_ENV, Realm.PROFILES_ENV);
        assertEquals("realm.profiles.active", Realm.PROFILES_PROPERTY);
        assertEquals("REALM_PROFILES_ACTIVE", Realm.PROFILES_ENV);
    }

    // ---------------------------------------------------------------- helpers

    private static RealmDispute assertBootFailure(Executable boot, String expectedCode) {
        RealmDispute dispute = assertThrows(RealmDispute.class, boot);
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(expectedCode, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertFalse(diagnostic.technical().isBlank(), "technical must not be blank");
        assertFalse(diagnostic.medieval().isBlank(), "medieval must not be blank");
        assertFalse(diagnostic.remedy().isBlank(), "remedy must not be blank");
        return dispute;
    }

    private static void restoreProperty(String key, String saved) {
        if (saved == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, saved);
        }
    }
}
