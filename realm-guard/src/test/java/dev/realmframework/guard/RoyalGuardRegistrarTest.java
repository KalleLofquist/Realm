package dev.realmframework.guard;

import dev.realmframework.core.Guild;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.Scope;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.Advisor;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RoyalGuardRegistrar}: discovery of {@code @RoyalGuard} methods on singleton Guilds,
 * deterministic ordering (order, then Guild class name, then method name and parameter signature),
 * hierarchy and override scanning, and validation failures with {@code REALM-GUARD-001}.
 */
class RoyalGuardRegistrarTest {

    private static final List<String> CALLS = new CopyOnWriteArrayList<>();

    @BeforeEach
    void clearCalls() {
        CALLS.clear();
    }

    // --- Ordering ---

    @Guild
    public static class AlphaGuardGuild {

        @RoyalGuard(order = 0)
        void alpha(GuardContext context) {
            CALLS.add("alpha:pre");
            GuardResponse response = context.proceed();
            CALLS.add("alpha:post:" + response.status());
            context.addHeader("X-Alpha", "checked");
        }
    }

    @Guild
    public static class BetaGuardGuild {

        @RoyalGuard(order = 0)
        void beta(GuardContext context) {
            CALLS.add("beta:pre");
            GuardResponse response = context.proceed();
            CALLS.add("beta:post:" + response.status());
        }
    }

    @Guild
    public static class GammaGuardGuild {

        @RoyalGuard(order = -1)
        void gamma(GuardContext context) {
            CALLS.add("gamma:pre");
            GuardResponse response = context.proceed();
            CALLS.add("gamma:post:" + response.status());
        }
    }

    @Guild
    public static class DeltaGuardGuild {

        @RoyalGuard(order = 7)
        void zeta(GuardContext context) {
            CALLS.add("delta:zeta:pre");
            context.proceed();
            CALLS.add("delta:zeta:post");
        }

        @RoyalGuard(order = 7)
        void alpha(GuardContext context) {
            CALLS.add("delta:alpha:pre");
            context.proceed();
            CALLS.add("delta:alpha:post");
        }
    }

    @Test
    void guardsRunInDeterministicOrderAroundTheDownstreamPipeline() {
        GuardRegistry registry = registry(DeltaGuardGuild.class, BetaGuardGuild.class,
                GammaGuardGuild.class, AlphaGuardGuild.class);

        assertEquals(5, registry.size());
        assertEquals(List.of(-1, 0, 0, 7, 7),
                registry.entries().stream().map(GuardRegistry.Entry::order).toList(),
                "guards sort by order ascending");
        assertEquals(List.of("GammaGuardGuild", "AlphaGuardGuild", "BetaGuardGuild",
                        "DeltaGuardGuild", "DeltaGuardGuild"),
                registry.entries().stream()
                        .map(entry -> entry.guildType().getSimpleName())
                        .toList(),
                "equal orders tie-break by Guild class name");
        assertEquals(List.of("alpha", "zeta"),
                registry.entries().subList(3, 5).stream()
                        .map(entry -> entry.method().getName())
                        .toList(),
                "methods of one Guild tie-break by method name");

        GuardResponse response = registry.execute(request(), () -> {
            CALLS.add("downstream");
            return new GuardResponse(200, Map.of("Content-Type", "application/json"),
                    "{}".getBytes(StandardCharsets.UTF_8));
        });

        assertEquals(200, response.status());
        assertEquals("{}", new String(response.body(), StandardCharsets.UTF_8));
        assertEquals("checked", response.header("X-Alpha"));
        assertEquals("application/json", response.header("Content-Type"));
        assertEquals(List.of(
                "gamma:pre",
                "alpha:pre",
                "beta:pre",
                "delta:alpha:pre",
                "delta:zeta:pre",
                "downstream",
                "delta:zeta:post",
                "delta:alpha:post",
                "beta:post:200",
                "alpha:post:200",
                "gamma:post:200"), CALLS,
                "guards nest around the downstream pipeline and post-process in reverse order");
    }

    @Guild
    public static class PlainGuild {
    }

    @Test
    void guildsWithoutGuardsProduceAnEmptyRegistry() {
        GuardRegistry registry = registry(PlainGuild.class);

        assertTrue(registry.isEmpty());
        assertEquals(0, registry.size());
        assertTrue(registry.entries().isEmpty());
    }

    // --- Hierarchy and override scanning ---

    abstract static class BaseGuardGuild {

        @RoyalGuard
        void inherited(GuardContext context) {
            CALLS.add("base:inherited");
            context.proceed();
        }
    }

    @Guild
    public static class InheritedGuardGuild extends BaseGuardGuild {
    }

    @Test
    void inheritedGuardMethodIsDiscoveredAndRunsOnce() {
        GuardRegistry registry = registry(InheritedGuardGuild.class);

        assertEquals(1, registry.size());
        assertEquals(InheritedGuardGuild.class, registry.entries().get(0).guildType());
        assertEquals(BaseGuardGuild.class, registry.entries().get(0).method().getDeclaringClass());

        registry.execute(request(), () -> new GuardResponse(200, Map.of(), new byte[0]));

        assertEquals(List.of("base:inherited"), CALLS);
    }

    abstract static class BaseOverrideGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            CALLS.add("base");
            context.proceed();
        }
    }

    @Guild
    public static class OverriddenGuardGuild extends BaseOverrideGuardGuild {

        @Override
        @RoyalGuard
        void guard(GuardContext context) {
            CALLS.add("derived");
            context.proceed();
        }
    }

    @Test
    void overriddenGuardRunsOnceUsingTheMostDerivedDeclaration() {
        GuardRegistry registry = registry(OverriddenGuardGuild.class);

        assertEquals(1, registry.size());
        assertEquals(OverriddenGuardGuild.class,
                registry.entries().get(0).method().getDeclaringClass());

        registry.execute(request(), () -> new GuardResponse(200, Map.of(), new byte[0]));

        assertEquals(List.of("derived"), CALLS);
    }

    abstract static class BasePrivateGuardGuild {

        @RoyalGuard
        private void hidden(GuardContext context) {
            CALLS.add("base:hidden");
            context.proceed();
        }
    }

    @Guild
    public static class PrivateGuardGuild extends BasePrivateGuardGuild {

        @RoyalGuard
        private void hidden(GuardContext context) {
            CALLS.add("derived:hidden");
            context.proceed();
        }
    }

    @Test
    void privateGuardsInSuperclassAndSubclassAreKeptAsSeparateEntries() {
        GuardRegistry registry = registry(PrivateGuardGuild.class);

        assertEquals(2, registry.size(), "private methods never override one another");

        registry.execute(request(), () -> new GuardResponse(200, Map.of(), new byte[0]));

        assertEquals(List.of("base:hidden", "derived:hidden"), CALLS);
    }

    abstract static class BasePackagePrivateGuardGuild {

        @RoyalGuard
        void gate(GuardContext context) {
            CALLS.add("base:gate");
            context.proceed();
        }
    }

    @Guild
    public static class PackagePrivateGuardGuild extends BasePackagePrivateGuardGuild {

        @Override
        @RoyalGuard
        void gate(GuardContext context) {
            CALLS.add("derived:gate");
            context.proceed();
        }
    }

    @Test
    void packagePrivateGuardOverrideInTheSamePackageRunsOnce() {
        GuardRegistry registry = registry(PackagePrivateGuardGuild.class);

        assertEquals(1, registry.size());
        assertEquals(PackagePrivateGuardGuild.class,
                registry.entries().get(0).method().getDeclaringClass());

        registry.execute(request(), () -> new GuardResponse(200, Map.of(), new byte[0]));

        assertEquals(List.of("derived:gate"), CALLS);
    }

    abstract static class BaseUnannotatedOverrideGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            CALLS.add("base:guard");
            context.proceed();
        }
    }

    @Guild
    public static class UnannotatedOverrideGuardGuild extends BaseUnannotatedOverrideGuardGuild {

        @Override
        void guard(GuardContext context) {
            CALLS.add("derived:unannotated");
            context.proceed();
        }
    }

    @Test
    void unannotatedOverrideKeepsTheSuperclassGuardEntryExactlyOnce() {
        GuardRegistry registry = registry(UnannotatedOverrideGuardGuild.class);

        assertEquals(1, registry.size(), "an unannotated override does not register a second guard");
        assertEquals(BaseUnannotatedOverrideGuardGuild.class,
                registry.entries().get(0).method().getDeclaringClass());

        registry.execute(request(), () -> new GuardResponse(200, Map.of(), new byte[0]));

        assertEquals(List.of("derived:unannotated"), CALLS,
                "the superclass guard method still dispatches virtually to the override");
    }

    // --- Validation (REALM-GUARD-001) ---

    @Guild
    public static class StaticGuardGuild {

        @RoyalGuard
        static void guard(GuardContext context) {
        }
    }

    @Guild
    public static class ZeroParamGuardGuild {

        @RoyalGuard
        void guard() {
        }
    }

    @Guild
    public static class TwoParamGuardGuild {

        @RoyalGuard
        void guard(GuardContext context, int extra) {
        }
    }

    @Guild
    public static class WrongParamGuardGuild {

        @RoyalGuard
        void guard(String notAContext) {
        }
    }

    @Guild
    public static class NonVoidGuardGuild {

        @RoyalGuard
        String guard(GuardContext context) {
            return "nope";
        }
    }

    @Guild(scope = Scope.PROTOTYPE)
    public static class PrototypeGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            context.proceed();
        }
    }

    @Test
    void staticGuardIsRejectedWithRealmGuard001() {
        assertGuardRejected(StaticGuardGuild.class, "it is static");
    }

    @Test
    void zeroParamGuardIsRejectedWithRealmGuard001() {
        assertGuardRejected(ZeroParamGuardGuild.class, "0 parameter(s)");
    }

    @Test
    void twoParamGuardIsRejectedWithRealmGuard001() {
        assertGuardRejected(TwoParamGuardGuild.class, "2 parameter(s)");
    }

    @Test
    void wrongParameterTypeGuardIsRejectedWithRealmGuard001() {
        assertGuardRejected(WrongParamGuardGuild.class, "GuardContext");
    }

    @Test
    void nonVoidGuardIsRejectedWithRealmGuard001() {
        assertGuardRejected(NonVoidGuardGuild.class, "returns java.lang.String");
    }

    @Test
    void prototypeGuildWithGuardIsRejectedWithRealmGuard001() {
        assertGuardRejected(PrototypeGuardGuild.class, "Prototype Guild");
    }

    private static void assertGuardRejected(Class<?> guildType, String expectedFragment) {
        Container container = container(guildType);
        try {
            RealmDispute dispute = assertThrows(RealmDispute.class,
                    () -> RoyalGuardRegistrar.register(container),
                    "guard validation should reject " + guildType.getSimpleName());
            RealmDiagnostic diagnostic = dispute.diagnostic();
            assertEquals(DiagnosticCodes.GUARD_INVALID, diagnostic.code());
            assertEquals("REALM-GUARD-001", diagnostic.code());
            assertEquals(Severity.ERROR, diagnostic.severity());
            assertTrue(diagnostic.technical().contains(guildType.getName()), diagnostic.technical());
            assertTrue(diagnostic.technical().contains(expectedFragment), diagnostic.technical());
            assertFalse(diagnostic.medieval().isBlank());
            assertFalse(diagnostic.remedy().isBlank());
            assertTrue(dispute.getMessage().contains("REALM-GUARD-001"), dispute.getMessage());
        } finally {
            container.close();
        }
    }

    // --- helpers ---

    private static GuardRegistry registry(Class<?>... guildTypes) {
        Container container = container(guildTypes);
        try {
            return RoyalGuardRegistrar.register(container);
        } finally {
            container.close();
        }
    }

    private static Container container(Class<?>... guildTypes) {
        Diagnostics diagnostics = new Diagnostics(new Advisor(),
                new PrintStream(OutputStream.nullOutputStream(), true, StandardCharsets.UTF_8));
        Container container = new Container(List.of(guildTypes), diagnostics,
                (beanClass, displayName) -> null);
        container.initialize();
        return container;
    }

    private static GuardRequest request() {
        return new GuardRequest("GET", "/guarded/item/hello", "limit=1",
                Map.of("X-Test", List.of("one")), "body".getBytes(StandardCharsets.UTF_8),
                "/guarded/item/{id}", "GET", null);
    }
}
