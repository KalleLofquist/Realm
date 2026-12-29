package dev.realmframework.core.di;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.Scope;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.m1scope.basic.ScopeBasicKingdom;
import dev.realmframework.fixtures.m1scope.basic.SoloPrototypeGuild;
import dev.realmframework.fixtures.m1scope.basic.SoloSingletonGuild;
import dev.realmframework.fixtures.m1scope.besieged.BesiegedPrototypeGuild;
import dev.realmframework.fixtures.m1scope.besieged.BesiegedPrototypeKingdom;
import dev.realmframework.fixtures.m1scope.concurrent.ConcurrentPrototypeGuild;
import dev.realmframework.fixtures.m1scope.concurrent.ConcurrentPrototypeKingdom;
import dev.realmframework.fixtures.m1scope.cycle.PrototypeCycleKingdom;
import dev.realmframework.fixtures.m1scope.duplicatenames.PrototypeDuplicateNamesKingdom;
import dev.realmframework.fixtures.m1scope.mixed.AlphaConsumerGuild;
import dev.realmframework.fixtures.m1scope.mixed.BetaPrototypeGuild;
import dev.realmframework.fixtures.m1scope.mixed.GammaConsumerGuild;
import dev.realmframework.fixtures.m1scope.mixed.ScopeMixedKingdom;
import dev.realmframework.fixtures.m1scope.prototypecalamity.FinalBesiegedPrototypeGuild;
import dev.realmframework.fixtures.m1scope.prototypecalamity.FinalBesiegedPrototypeKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M1 scopes: singletons are eager and cached; prototypes are lazy, fresh on every lookup and
 * injection (including proxy wrapping), excluded from {@code beans()} but counted in
 * {@code definitions()} and the banner.
 */
class ScopeTest {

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
        SoloPrototypeGuild.reset();
        BetaPrototypeGuild.reset();
        BesiegedPrototypeGuild.reset();
        ConcurrentPrototypeGuild.reset();
        FinalBesiegedPrototypeGuild.reset();
    }

    private static void restoreProperty(String key, String saved) {
        if (saved == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, saved);
        }
    }

    @Test
    void prototypeIsNotCreatedAtBootAndIsFreshOnEveryLookupWithCoronation() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(ScopeBasicKingdom.class)) {
            assertEquals(0, SoloPrototypeGuild.createdCount(), "prototype must not be created at boot");
            assertTrue(SoloPrototypeGuild.coronations().isEmpty(), "no prototype coronation at boot");

            SoloSingletonGuild singleton = handle.bean(SoloSingletonGuild.class);
            assertSame(singleton, handle.bean(SoloSingletonGuild.class), "singletons are cached");

            Container container = ((RealmRuntime) handle).container();
            SoloPrototypeGuild viaContainer = (SoloPrototypeGuild) container.get("soloPrototypeGuild");
            assertEquals(1, SoloPrototypeGuild.createdCount());
            assertEquals(1, viaContainer.id());

            SoloPrototypeGuild first = handle.bean(SoloPrototypeGuild.class);
            SoloPrototypeGuild second = handle.bean(SoloPrototypeGuild.class);
            SoloPrototypeGuild byName = (SoloPrototypeGuild) handle.bean("soloPrototypeGuild");
            assertEquals(4, SoloPrototypeGuild.createdCount(), "each lookup creates a fresh prototype");
            assertNotSame(first, second);
            assertNotSame(viaContainer, first);
            assertNotSame(second, byName);
            assertEquals(2, first.id());
            assertEquals(3, second.id());
            assertEquals(4, byName.id());

            assertEquals(List.of("crowned-1", "crowned-2", "crowned-3", "crowned-4"),
                    SoloPrototypeGuild.coronations(),
                    "coronation runs once per created prototype instance");
        }
    }

    @Test
    void prototypeIsExcludedFromBeansButIncludedInDefinitionsAndBannerSubjectCount() {
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.QUIET)
                    .establish(ScopeBasicKingdom.class)) {
                Container container = ((RealmRuntime) handle).container();
                List<Class<?>> beanTypes = container.beans().stream()
                        .map(Container.Bean::type)
                        .toList();
                assertEquals(List.of(SoloSingletonGuild.class), beanTypes,
                        "prototypes are excluded from beans()");

                assertEquals(2, container.definitions().size(),
                        "definitions() includes singletons and prototypes");
                Container.Definition prototype = definitionOf(container, SoloPrototypeGuild.class);
                assertEquals("soloPrototypeGuild", prototype.name());
                assertEquals(Scope.PROTOTYPE, prototype.scope());
                assertNull(prototype.qualifier());

                Container.Definition singleton = definitionOf(container, SoloSingletonGuild.class);
                assertEquals("soloSingletonGuild", singleton.name());
                assertEquals(Scope.SINGLETON, singleton.scope());

                assertEquals(0, SoloPrototypeGuild.createdCount(), "boot must not create the prototype");
            }
        } finally {
            System.setOut(original);
        }
        String output = buffer.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("[REALM] 2 subjects have been registered."),
                "banner subject count includes the prototype definition: " + output);
    }

    @Test
    void prototypeIsCreatedFreshForEveryConstructorInjection() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(ScopeMixedKingdom.class)) {
            assertEquals(2, BetaPrototypeGuild.createdCount(),
                    "each singleton injection creates its own prototype instance");

            AlphaConsumerGuild alpha = handle.bean(AlphaConsumerGuild.class);
            GammaConsumerGuild gamma = handle.bean(GammaConsumerGuild.class);
            assertNotSame(alpha.prototype(), gamma.prototype());
            assertEquals(1, alpha.prototype().id());
            assertEquals(2, gamma.prototype().id());

            BetaPrototypeGuild lookedUp = handle.bean(BetaPrototypeGuild.class);
            assertEquals(3, BetaPrototypeGuild.createdCount());
            assertNotSame(alpha.prototype(), lookedUp);
            assertNotSame(gamma.prototype(), lookedUp);

            Container container = ((RealmRuntime) handle).container();
            assertEquals(2, container.beans().size(), "only singletons appear in beans()");
            assertEquals(3, container.definitions().size(), "prototype appears in definitions()");
        }
    }

    @Test
    void besiegedPrototypeIsWrappedFreshOnEveryLookup() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(BesiegedPrototypeKingdom.class)) {
            Container container = ((RealmRuntime) handle).container();
            assertEquals(0, BesiegedPrototypeGuild.createdCount(), "prototype not created at boot");
            assertTrue(container.beans().isEmpty(), "no singletons in beans()");
            assertEquals(1, container.definitions().size());
            Container.Definition definition = container.definitions().get(0);
            assertEquals("siege", definition.name());
            assertEquals(Scope.PROTOTYPE, definition.scope());

            Object first = handle.bean("siege");
            Object second = handle.bean("siege");
            assertEquals(2, BesiegedPrototypeGuild.createdCount());
            assertNotSame(first, second);
            assertTrue(first instanceof BesiegedPrototypeGuild);
            assertNotEquals(BesiegedPrototypeGuild.class, first.getClass(),
                    "a besieged prototype is still proxied");
            assertNotEquals(BesiegedPrototypeGuild.class, second.getClass());
            assertEquals("hold-1", ((BesiegedPrototypeGuild) first).greet());
            assertEquals("hold-2", ((BesiegedPrototypeGuild) second).greet());

            Object byType = handle.bean(BesiegedPrototypeGuild.class);
            assertEquals(3, BesiegedPrototypeGuild.createdCount());
            assertNotSame(second, byType);
            assertNotEquals(BesiegedPrototypeGuild.class, byType.getClass());
        }
    }

    @Test
    void concurrentPrototypeLookupsReturnDistinctInstancesWithoutCircularDiagnostics() throws Exception {
        int threads = 8;
        int perThread = 200;
        int total = threads * perThread;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(ConcurrentPrototypeKingdom.class)) {
            CountDownLatch start = new CountDownLatch(1);
            Set<Integer> ids = ConcurrentHashMap.newKeySet();
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < perThread; i++) {
                        ConcurrentPrototypeGuild guild = handle.bean(ConcurrentPrototypeGuild.class);
                        ids.add(guild.id());
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }

            assertEquals(total, ConcurrentPrototypeGuild.createdCount(),
                    "exactly one prototype instance must be created per lookup");
            assertEquals(total, ids.size(),
                    "every concurrent lookup must return a distinct prototype instance");
            assertFalse(handle.diagnostics().recorded().stream()
                            .anyMatch(d -> d.code().equals(DiagnosticCodes.DI_CIRCULAR_DEPENDENCY)),
                    "concurrent prototype lookups must not produce a bogus REALM-DI-003");
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS),
                    "the lookup executor must shut down cleanly");
        }
    }

    @Test
    void prototypeSingletonCycleFailsBootWithRealmDi003() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(PrototypeCycleKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_CIRCULAR_DEPENDENCY, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-003"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("CycleSingletonGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("CyclePrototypeGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains(
                        "CycleSingletonGuild -> CyclePrototypeGuild -> CycleSingletonGuild"),
                diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
    }

    @Test
    void duplicatePrototypeBeanNamesFailBootWithRealmDi006() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(PrototypeDuplicateNamesKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_DUPLICATE_BEAN_NAME, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-006"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("'ephemeral'"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("EchoPrototypeGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("FoxtrotPrototypeGuild"), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertTrue(diagnostic.remedy().contains("ephemeral"), diagnostic.remedy());
    }

    @Test
    void besiegedFinalPrototypeEmitsRealmCal001OncePerTypeAcrossLookups() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(FinalBesiegedPrototypeKingdom.class)) {
            assertEquals(0, FinalBesiegedPrototypeGuild.createdCount(),
                    "prototype must not be created at boot");
            assertEquals(0, sealedWarnings(handle).size(),
                    "no REALM-CAL-001 at boot because the prototype is not created eagerly");

            FinalBesiegedPrototypeGuild first = handle.bean(FinalBesiegedPrototypeGuild.class);
            FinalBesiegedPrototypeGuild second = handle.bean(FinalBesiegedPrototypeGuild.class);
            FinalBesiegedPrototypeGuild third =
                    (FinalBesiegedPrototypeGuild) handle.bean("finalBesiegedPrototypeGuild");

            assertEquals(3, FinalBesiegedPrototypeGuild.createdCount());
            assertNotSame(first, second);
            assertNotSame(second, third);
            assertNotSame(first, third);
            assertEquals(FinalBesiegedPrototypeGuild.class, first.getClass(),
                    "a final Guild cannot be proxied and is returned unwrapped");
            assertEquals(FinalBesiegedPrototypeGuild.class, second.getClass());
            assertEquals(FinalBesiegedPrototypeGuild.class, third.getClass());
            assertEquals(1, first.id());
            assertEquals(2, second.id());
            assertEquals(3, third.id());

            List<RealmDiagnostic> warnings = sealedWarnings(handle);
            assertEquals(1, warnings.size(),
                    "REALM-CAL-001 must be emitted at most once per bean type across all lookups");
            RealmDiagnostic warning = warnings.get(0);
            assertEquals(Severity.WARN, warning.severity());
            assertTrue(warning.technical().contains("FinalBesiegedPrototypeGuild"), warning.technical());
            assertTrue(warning.technical().contains("final"), warning.technical());
            assertFalse(warning.medieval().isBlank());
            assertFalse(warning.remedy().isBlank());
        }
    }

    private static List<RealmDiagnostic> sealedWarnings(RealmHandle handle) {
        return handle.diagnostics().recorded().stream()
                .filter(d -> d.code().equals(DiagnosticCodes.CAL_SEALED_GUILD))
                .toList();
    }

    private static Container.Definition definitionOf(Container container, Class<?> type) {
        return container.definitions().stream()
                .filter(definition -> definition.type() == type)
                .findFirst()
                .orElseThrow(() -> new AssertionError("No definition for " + type.getName()));
    }
}
