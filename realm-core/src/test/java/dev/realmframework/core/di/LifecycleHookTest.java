package dev.realmframework.core.di;

import dev.realmframework.core.Banner;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.fixtures.m1lifecycle.abdicationfail.AbdicationFailKingdom;
import dev.realmframework.fixtures.m1lifecycle.besieged.BesiegedRiteGuild;
import dev.realmframework.fixtures.m1lifecycle.besieged.BesiegedRiteKingdom;
import dev.realmframework.fixtures.m1lifecycle.besiegednonpublichook.BesiegedNonPublicHookKingdom;
import dev.realmframework.fixtures.m1lifecycle.besiegednonpublichook.PackagePrivateHookGuild;
import dev.realmframework.fixtures.m1lifecycle.besiegedprivatehook.BesiegedPrivateHookKingdom;
import dev.realmframework.fixtures.m1lifecycle.besiegedprivatehook.PrivateHookGuild;
import dev.realmframework.fixtures.m1lifecycle.chain.LifecycleChainKingdom;
import dev.realmframework.fixtures.m1lifecycle.conflicting.BothRitesGuild;
import dev.realmframework.fixtures.m1lifecycle.conflicting.ConflictingHookKingdom;
import dev.realmframework.fixtures.m1lifecycle.coronationfail.AlphaStewardGuild;
import dev.realmframework.fixtures.m1lifecycle.coronationfail.CoronationFailKingdom;
import dev.realmframework.fixtures.m1lifecycle.coronationfail.ZetaFailingGuild;
import dev.realmframework.fixtures.m1lifecycle.crosskindabdication.BaseAbdicationGuild;
import dev.realmframework.fixtures.m1lifecycle.crosskindabdication.CrossKindAbdicationKingdom;
import dev.realmframework.fixtures.m1lifecycle.crosskindabdication.MismatchedAbdicationGuild;
import dev.realmframework.fixtures.m1lifecycle.crosskindcoronation.BaseCoronationGuild;
import dev.realmframework.fixtures.m1lifecycle.crosskindcoronation.CrossKindCoronationKingdom;
import dev.realmframework.fixtures.m1lifecycle.crosskindcoronation.MismatchedCoronationGuild;
import dev.realmframework.fixtures.m1lifecycle.duplicateabdication.DuplicateAbdicationKingdom;
import dev.realmframework.fixtures.m1lifecycle.duplicatecoronation.DuplicateCoronationKingdom;
import dev.realmframework.fixtures.m1lifecycle.invalidparams.InvalidParamsHookKingdom;
import dev.realmframework.fixtures.m1lifecycle.invalidreturn.InvalidReturnHookKingdom;
import dev.realmframework.fixtures.m1lifecycle.invalidstatic.InvalidStaticHookKingdom;
import dev.realmframework.fixtures.m1lifecycle.order.LifecycleOrderKingdom;
import dev.realmframework.fixtures.m1lifecycle.order.RiteGuild;
import dev.realmframework.fixtures.m1lifecycle.override.LifecycleOverrideKingdom;
import dev.realmframework.fixtures.m1lifecycle.override.OverriddenRiteGuild;
import dev.realmframework.fixtures.m1lifecycle.privatehooks.PrivateHooksKingdom;
import dev.realmframework.fixtures.m1lifecycle.prototypeabdication.PrototypeAbdicationKingdom;
import dev.realmframework.fixtures.m1lifecycle.unannotatedoverride.UnannotatedOverrideKingdom;
import dev.realmframework.fixtures.m1lifecycle.unannotatedoverride.UnannotatedRiteGuild;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M1 lifecycle hooks: ordering across a hierarchy and across singletons, prototype rules,
 * boot-failure diagnostics (REALM-DI-007/008) and close-time warnings (REALM-DI-009).
 */
class LifecycleHookTest {

    private String savedProbability;
    private String savedBanner;

    @BeforeEach
    void setUp() {
        savedProbability = System.getProperty(DragonAttack.PROBABILITY_PROPERTY);
        savedBanner = System.getProperty(Realm.BANNER_PROPERTY);
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        resetFixtures();
    }

    @AfterEach
    void tearDown() {
        resetFixtures();
        restoreProperty(DragonAttack.PROBABILITY_PROPERTY, savedProbability);
        restoreProperty(Realm.BANNER_PROPERTY, savedBanner);
    }

    private static void resetFixtures() {
        LifecycleOrderKingdom.reset();
        LifecycleChainKingdom.reset();
        CoronationFailKingdom.reset();
        AbdicationFailKingdom.reset();
        BesiegedRiteKingdom.reset();
        LifecycleOverrideKingdom.reset();
        UnannotatedOverrideKingdom.reset();
        PrivateHooksKingdom.reset();
        BesiegedNonPublicHookKingdom.reset();
        BesiegedPrivateHookKingdom.reset();
    }

    private static void restoreProperty(String key, String saved) {
        if (saved == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, saved);
        }
    }

    @Test
    void coronationAndAbdicationRunInHierarchyOrderOncePerSingleton() {
        RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(LifecycleOrderKingdom.class);
        try {
            assertEquals(List.of("base-coronation", "guild-coronation(tally)"),
                    List.copyOf(LifecycleOrderKingdom.EVENTS),
                    "superclass coronation runs first, and injection happens before coronation");

            handle.bean(RiteGuild.class);
            handle.bean(RiteGuild.class);
            assertEquals(List.of("base-coronation", "guild-coronation(tally)"),
                    List.copyOf(LifecycleOrderKingdom.EVENTS),
                    "coronation runs once, not on every lookup");
        } finally {
            handle.close();
        }

        List<String> full = List.of("base-coronation", "guild-coronation(tally)",
                "guild-abdication", "base-abdication");
        assertEquals(full, List.copyOf(LifecycleOrderKingdom.EVENTS),
                "subclass abdication runs before superclass abdication");

        handle.close();
        handle.close();
        assertEquals(full, List.copyOf(LifecycleOrderKingdom.EVENTS),
                "close() is idempotent: hooks run exactly once");
    }

    @Test
    void abdicationsRunInReverseCreationOrderAcrossDependentSingletons() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(LifecycleChainKingdom.class)) {
            assertTrue(LifecycleChainKingdom.ABDICATIONS.isEmpty(),
                    "nothing is abdicated while the realm lives");
        }
        assertEquals(List.of("zulu", "first", "second", "third"),
                List.copyOf(LifecycleChainKingdom.ABDICATIONS),
                "FirstGuild depends on SecondGuild depends on ThirdGuild (created third, second, "
                        + "first) and ZuluGuild is an independent singleton created last; reverse "
                        + "creation order abdicates ZuluGuild first, then first, second, third");
    }

    @Test
    void throwingCoronationFailsBootWithRealmDi008AbdicatesSingletonsAndEmitsDiagnostic() {
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        RealmDispute dispute;
        try {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            dispute = assertThrows(RealmDispute.class,
                    () -> Realm.builder().banner(Banner.OFF).establish(CoronationFailKingdom.class));
        } finally {
            System.setOut(original);
        }
        String output = buffer.toString(StandardCharsets.UTF_8);

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_CORONATION_FAILED, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-008"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("ZetaFailingGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("coronation-boom"), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());

        Throwable cause = dispute.getCause();
        assertNotNull(cause, "the underlying coronation failure must be preserved as the cause");
        assertTrue(cause instanceof IllegalStateException, String.valueOf(cause));
        assertEquals("coronation-boom", cause.getMessage());

        // ZetaFailingGuild's constructor depends on AlphaStewardGuild, so this assertion proves
        // the failing Guild's dependency singleton is abdicated when boot fails.
        Class<?>[] zetaParameters = ZetaFailingGuild.class.getDeclaredConstructors()[0].getParameterTypes();
        assertEquals(1, zetaParameters.length, "fixture guard: ZetaFailingGuild takes one dependency");
        assertEquals(AlphaStewardGuild.class, zetaParameters[0],
                "fixture guard: ZetaFailingGuild must depend on AlphaStewardGuild");
        assertEquals(List.of("alpha-away"), List.copyOf(CoronationFailKingdom.ABDICATIONS),
                "the dependency singleton of the failing Guild must be abdicated when boot fails");
        assertTrue(output.contains("REALM-DI-008"),
                "the boot failure must emit the diagnostic: " + output);
    }

    @Test
    void throwingAbdicationEmitsWarnDi009RunsRemainingHooksAndCloseNeverThrows() {
        RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(AbdicationFailKingdom.class);
        handle.close(); // must not throw even though BetaFailingGuild.abdicate() throws

        assertEquals(List.of("gamma", "beta-start", "alpha"),
                List.copyOf(AbdicationFailKingdom.ABDICATIONS),
                "abdications run in reverse creation order and a failing hook must not stop the rest");

        List<RealmDiagnostic> warnings = handle.diagnostics().recorded().stream()
                .filter(diagnostic -> diagnostic.code().equals(DiagnosticCodes.DI_ABDICATION_FAILED))
                .toList();
        assertEquals(1, warnings.size(), "exactly one REALM-DI-009 warning for one failing hook");
        RealmDiagnostic warning = warnings.get(0);
        assertEquals(Severity.WARN, warning.severity());
        assertTrue(warning.technical().contains("BetaFailingGuild"), warning.technical());
        assertTrue(warning.technical().contains("@OnAbdication"), warning.technical());
        assertTrue(warning.technical().contains("abdication-boom"), warning.technical());
        assertFalse(warning.medieval().isBlank());
        assertFalse(warning.remedy().isBlank());

        handle.close();
        assertEquals(List.of("gamma", "beta-start", "alpha"),
                List.copyOf(AbdicationFailKingdom.ABDICATIONS),
                "a second close() must not re-run hooks");
        long warningCount = handle.diagnostics().recorded().stream()
                .filter(diagnostic -> diagnostic.code().equals(DiagnosticCodes.DI_ABDICATION_FAILED))
                .count();
        assertEquals(1, warningCount, "a second close() must not emit another warning");
    }

    @Test
    void besiegedGuildHooksRunOnTheRealInstanceAndCloseIsNotIntercepted() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(BesiegedRiteKingdom.class);
        BesiegedRiteGuild exposed;
        try {
            assertEquals(List.of("crowned"), List.copyOf(BesiegedRiteKingdom.EVENTS),
                    "coronation runs during boot without triggering a calamity");
            Object crowned = BesiegedRiteKingdom.coronationInstance;
            assertNotNull(crowned);
            assertEquals(BesiegedRiteGuild.class, crowned.getClass(),
                    "coronation runs on the real unproxied instance");

            exposed = handle.bean(BesiegedRiteGuild.class);
            assertNotEquals(BesiegedRiteGuild.class, exposed.getClass(),
                    "the besieged Guild must be proxied");
            assertNotSame(exposed, crowned);
            assertThrows(DragonAttackException.class, () -> exposed.salute(),
                    "at probability 1.0 the proxy must intercept calls");
        } finally {
            handle.close();
        }

        assertEquals(List.of("crowned", "departing"), List.copyOf(BesiegedRiteKingdom.EVENTS));
        Object abdicated = BesiegedRiteKingdom.abdicationInstance;
        assertNotNull(abdicated);
        assertEquals(BesiegedRiteGuild.class, abdicated.getClass(),
                "abdication runs on the real instance, not through a proxy");
        assertNotSame(exposed, abdicated);
        assertTrue(handle.diagnostics().recorded().stream()
                        .noneMatch(diagnostic -> diagnostic.code()
                                .equals(DiagnosticCodes.DI_ABDICATION_FAILED)),
                "abdication must not be intercepted by the calamity");
    }

    @Test
    void prototypeGuildWithOnAbdicationFailsBootWithRealmDi007() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(PrototypeAbdicationKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_INVALID_LIFECYCLE_HOOK, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-007"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("Prototype Guild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("TemporaryGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("@OnAbdication"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("farewell"), diagnostic.technical());
        assertTrue(diagnostic.remedy().contains("Scope.SINGLETON"), diagnostic.remedy());
    }

    @Test
    void staticHookFailsBootWithRealmDi007() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(InvalidStaticHookKingdom.class));
        assertInvalidHook(dispute, "StaticHookGuild", "@OnCoronation", "static");
    }

    @Test
    void hookWithParametersFailsBootWithRealmDi007() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(InvalidParamsHookKingdom.class));
        assertInvalidHook(dispute, "ParamsHookGuild", "@OnCoronation", "parameter");
    }

    @Test
    void nonVoidHookFailsBootWithRealmDi007() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(InvalidReturnHookKingdom.class));
        assertInvalidHook(dispute, "NonVoidHookGuild", "@OnCoronation", "returns");
    }

    @Test
    void duplicateCoronationInOneClassFailsBootWithRealmDi007() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(DuplicateCoronationKingdom.class));
        assertInvalidHook(dispute, "TwoCoronationsGuild", "@OnCoronation", "more than one");
    }

    @Test
    void duplicateAbdicationInOneClassFailsBootWithRealmDi007() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(DuplicateAbdicationKingdom.class));
        assertInvalidHook(dispute, "TwoAbdicationsGuild", "@OnAbdication", "more than one");
    }

    @Test
    void overriddenAnnotatedHooksRunOnceOnSubclassInstance() {
        RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(LifecycleOverrideKingdom.class);
        try {
            assertEquals(List.of("sub-coronation"), List.copyOf(LifecycleOverrideKingdom.EVENTS),
                    "both base and subclass annotate the overridden hook; only the most-derived "
                            + "annotated declaration runs once");
            OverriddenRiteGuild guild = handle.bean(OverriddenRiteGuild.class);
            assertSame(guild, LifecycleOverrideKingdom.coronationInstance,
                    "coronation runs on the subclass instance");
            assertEquals(OverriddenRiteGuild.class, LifecycleOverrideKingdom.coronationInstance.getClass());
        } finally {
            handle.close();
        }
        assertEquals(List.of("sub-coronation", "sub-abdication"),
                List.copyOf(LifecycleOverrideKingdom.EVENTS),
                "subclass abdication runs once; the overridden base annotation does not run again");
        assertEquals(OverriddenRiteGuild.class, LifecycleOverrideKingdom.abdicationInstance.getClass(),
                "abdication runs on the subclass instance");
    }

    @Test
    void unannotatedOverrideOfAnnotatedSuperclassHookRunsOnceViaVirtualDispatch() {
        RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(UnannotatedOverrideKingdom.class);
        try {
            assertEquals(List.of("sub-coronation"), List.copyOf(UnannotatedOverrideKingdom.EVENTS),
                    "the annotated superclass hook dispatches virtually to the subclass override once");
            UnannotatedRiteGuild guild = handle.bean(UnannotatedRiteGuild.class);
            assertSame(guild, UnannotatedOverrideKingdom.coronationInstance);
            assertEquals(UnannotatedRiteGuild.class, UnannotatedOverrideKingdom.coronationInstance.getClass());
        } finally {
            handle.close();
        }
        assertEquals(List.of("sub-coronation", "sub-abdication"),
                List.copyOf(UnannotatedOverrideKingdom.EVENTS),
                "the unannotated override runs once for each hook via virtual dispatch");
        assertEquals(UnannotatedRiteGuild.class, UnannotatedOverrideKingdom.abdicationInstance.getClass());
    }

    @Test
    void privateSuperclassAndSubclassHooksWithSameSignatureAreDistinct() {
        RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(PrivateHooksKingdom.class);
        try {
            assertEquals(List.of("base-coronation", "sub-coronation"),
                    List.copyOf(PrivateHooksKingdom.EVENTS),
                    "private methods do not override; both superclass and subclass hooks run once");
        } finally {
            handle.close();
        }
        assertEquals(List.of("base-coronation", "sub-coronation", "sub-abdication", "base-abdication"),
                List.copyOf(PrivateHooksKingdom.EVENTS),
                "subclass abdication runs before superclass abdication, each private hook once");
    }

    @Test
    void subclassOverridingCoronationHookWithAbdicationFailsBootWithRealmDi007() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(CrossKindCoronationKingdom.class));
        assertHookKindMismatch(dispute, MismatchedCoronationGuild.class, BaseCoronationGuild.class,
                MismatchedCoronationGuild.class, "@OnCoronation", "@OnAbdication");
    }

    @Test
    void subclassOverridingAbdicationHookWithCoronationFailsBootWithRealmDi007() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(CrossKindAbdicationKingdom.class));
        assertHookKindMismatch(dispute, MismatchedAbdicationGuild.class, BaseAbdicationGuild.class,
                MismatchedAbdicationGuild.class, "@OnAbdication", "@OnCoronation");
    }

    @Test
    void methodWithBothCoronationAndAbdicationFailsBootWithRealmDi007() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(ConflictingHookKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_INVALID_LIFECYCLE_HOOK, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-007"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("@OnCoronation"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("@OnAbdication"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains(BothRitesGuild.class.getName() + "#both()"),
                diagnostic.technical());
        assertTrue(diagnostic.technical().contains(BothRitesGuild.class.getName()), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
    }

    @Test
    void besiegedGuildWithPackagePrivateHooksEmitsOneCal001StaysUnwrappedAndRunsHooks() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(BesiegedNonPublicHookKingdom.class);
        PackagePrivateHookGuild exposed;
        try {
            List<RealmDiagnostic> sealedWarnings = handle.diagnostics().recorded().stream()
                    .filter(d -> d.code().equals(DiagnosticCodes.CAL_SEALED_GUILD))
                    .toList();
            assertEquals(1, sealedWarnings.size(),
                    "exactly one REALM-CAL-001 warning for the non-public hook method");
            RealmDiagnostic warning = sealedWarnings.get(0);
            assertEquals(Severity.WARN, warning.severity());
            assertTrue(warning.technical().contains("PackagePrivateHookGuild#"), warning.technical());
            assertTrue(warning.technical().contains("not public"), warning.technical());
            assertFalse(warning.medieval().isBlank());
            assertFalse(warning.remedy().isBlank());

            assertEquals(List.of("crowned"), List.copyOf(BesiegedNonPublicHookKingdom.EVENTS),
                    "coronation still runs on the real instance");
            assertEquals(PackagePrivateHookGuild.class,
                    BesiegedNonPublicHookKingdom.coronationInstance.getClass());

            exposed = handle.bean(PackagePrivateHookGuild.class);
            assertEquals(PackagePrivateHookGuild.class, exposed.getClass(),
                    "a Guild with a package-private hook is left unwrapped");
            assertEquals("hail", exposed.salute(),
                    "at probability 1.0 an unwrapped Guild is not struck by a dragon");
            assertSame(exposed, BesiegedNonPublicHookKingdom.coronationInstance);
        } finally {
            handle.close();
        }

        assertEquals(List.of("crowned", "departed"), List.copyOf(BesiegedNonPublicHookKingdom.EVENTS));
        assertEquals(PackagePrivateHookGuild.class,
                BesiegedNonPublicHookKingdom.abdicationInstance.getClass(),
                "abdication still runs on the real instance");
        assertSame(exposed, BesiegedNonPublicHookKingdom.abdicationInstance);
    }

    @Test
    void besiegedGuildWithPrivateHooksStaysProxyableAndRunsHooksOnRealInstance() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(BesiegedPrivateHookKingdom.class);
        PrivateHookGuild exposed;
        try {
            assertTrue(handle.diagnostics().recorded().stream()
                            .noneMatch(d -> d.code().equals(DiagnosticCodes.CAL_SEALED_GUILD)),
                    "private lifecycle hooks must not make a besieged Guild non-proxyable");
            assertEquals(List.of("crowned"), List.copyOf(BesiegedPrivateHookKingdom.EVENTS));
            assertEquals(PrivateHookGuild.class,
                    BesiegedPrivateHookKingdom.coronationInstance.getClass(),
                    "coronation runs on the real unproxied instance");

            exposed = handle.bean(PrivateHookGuild.class);
            assertNotEquals(PrivateHookGuild.class, exposed.getClass(),
                    "a besieged Guild with private hooks is still proxied");
            assertNotSame(exposed, BesiegedPrivateHookKingdom.coronationInstance);
            assertThrows(DragonAttackException.class, () -> exposed.salute(),
                    "at probability 1.0 the proxy must intercept calls");
        } finally {
            handle.close();
        }

        assertEquals(List.of("crowned", "departed"), List.copyOf(BesiegedPrivateHookKingdom.EVENTS));
        assertEquals(PrivateHookGuild.class,
                BesiegedPrivateHookKingdom.abdicationInstance.getClass(),
                "abdication runs on the real unproxied instance, not through the proxy");
        assertNotSame(exposed, BesiegedPrivateHookKingdom.abdicationInstance);
    }

    private static void assertHookKindMismatch(RealmDispute dispute, Class<?> guildType,
                                               Class<?> superClass, Class<?> subclass,
                                               String superAnnotation, String overridingAnnotation) {
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_INVALID_LIFECYCLE_HOOK, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-007"), dispute.getMessage());
        String technical = diagnostic.technical();
        assertTrue(technical.contains(guildType.getName()), technical);
        assertTrue(technical.contains(superClass.getName() + "#rite()"), technical);
        assertTrue(technical.contains(subclass.getName() + "#rite()"), technical);
        assertTrue(technical.contains(superAnnotation), technical);
        assertTrue(technical.contains(overridingAnnotation), technical);
        assertTrue(technical.contains("same annotation kind"), technical);
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
        assertTrue(diagnostic.remedy().contains(superAnnotation), diagnostic.remedy());
    }

    private static void assertInvalidHook(RealmDispute dispute, String guildSimpleName,
                                          String annotationName, String technicalFragment) {
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_INVALID_LIFECYCLE_HOOK, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-007"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains(annotationName), diagnostic.technical());
        assertTrue(diagnostic.technical().contains(guildSimpleName), diagnostic.technical());
        assertTrue(diagnostic.technical().contains(technicalFragment), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
    }
}
