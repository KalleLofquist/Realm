package dev.realmframework.guilds;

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
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link TownCrier} and {@link TownCrierRegistrar}: synchronous and asynchronous delivery,
 * listener matching, deterministic ordering, method discovery across hierarchies, validation with
 * {@code REALM-EVT-001}, async failure reporting with {@code REALM-EVT-002} and close semantics.
 */
class TownCrierTest {

    private static final List<String> EVENTS = new CopyOnWriteArrayList<>();

    @BeforeEach
    void resetEvents() {
        EVENTS.clear();
    }

    interface RealmEvent {
    }

    record GoldEvent(int amount) implements RealmEvent {
    }

    record SiegeEvent(String enemy) implements RealmEvent {
    }

    // --- Delivery and matching ---

    @Guild
    public static class GoldListenerGuild {

        private int heard;

        @OnProclamation
        void hear(GoldEvent event) {
            heard++;
            EVENTS.add("gold:" + event.amount());
        }

        int heard() {
            return heard;
        }
    }

    @Guild
    public static class InterfaceListenerGuild {

        @OnProclamation
        void hear(RealmEvent event) {
            EVENTS.add("interface:" + event.getClass().getSimpleName());
        }
    }

    @Guild
    public static class SiegeListenerGuild {

        @OnProclamation
        void hear(SiegeEvent event) {
            EVENTS.add("siege:" + event.enemy());
        }
    }

    @Test
    void proclaimDeliversToMatchingListenersIncludingSupertypeParameters() {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics,
                GoldListenerGuild.class, InterfaceListenerGuild.class, SiegeListenerGuild.class);
        TownCrier crier = new TownCrier(diagnostics);
        try {
            TownCrierRegistrar.register(container, crier);
            GoldListenerGuild gold = container.get(GoldListenerGuild.class);

            crier.proclaim(new GoldEvent(10));

            assertEquals(1, gold.heard());
            assertEquals(List.of("gold:10", "interface:GoldEvent"), EVENTS,
                    "the matching listener and the supertype listener hear the event in class-name order");

            EVENTS.clear();
            crier.proclaim(new SiegeEvent("dragons"));

            assertEquals(List.of("interface:SiegeEvent", "siege:dragons"), EVENTS,
                    "only listeners accepting the event type hear it");
            assertEquals(1, gold.heard(), "a non-matching listener must not be called");
        } finally {
            crier.close();
            container.close();
        }
    }

    // --- Deterministic ordering ---

    @Guild
    public static class AlphaOrderGuild {

        @OnProclamation
        void zeta(GoldEvent event) {
            EVENTS.add("alpha#zeta");
        }

        @OnProclamation
        void alpha(GoldEvent event) {
            EVENTS.add("alpha#alpha");
        }
    }

    @Guild
    public static class BetaOrderGuild {

        @OnProclamation
        void alpha(GoldEvent event) {
            EVENTS.add("beta#alpha");
        }
    }

    @Test
    void listenersAreNotifiedInDeterministicBeanClassNameThenMethodNameOrder() {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics, BetaOrderGuild.class, AlphaOrderGuild.class);
        TownCrier crier = new TownCrier(diagnostics);
        try {
            TownCrierRegistrar.register(container, crier);

            crier.proclaim(new GoldEvent(1));

            assertEquals(List.of("alpha#alpha", "alpha#zeta", "beta#alpha"), EVENTS,
                    "listeners must be sorted by bean class name, then method name");
        } finally {
            crier.close();
            container.close();
        }
    }

    // --- Discovery across hierarchies and visibilities ---

    @Guild
    public static class PrivateListenerGuild {

        private int heard;

        @OnProclamation
        private void hear(GoldEvent event) {
            heard++;
        }

        int heard() {
            return heard;
        }
    }

    abstract static class BaseInheritedListenerGuild {

        int heard;

        @OnProclamation
        void hear(GoldEvent event) {
            heard++;
        }
    }

    @Guild
    public static class InheritedListenerGuild extends BaseInheritedListenerGuild {
    }

    abstract static class BaseOverriddenListenerGuild {

        int baseHeard;
        int derivedHeard;

        @OnProclamation
        void hear(GoldEvent event) {
            baseHeard++;
            EVENTS.add("base");
        }
    }

    @Guild
    public static class OverriddenListenerGuild extends BaseOverriddenListenerGuild {

        @Override
        @OnProclamation
        void hear(GoldEvent event) {
            derivedHeard++;
            EVENTS.add("derived");
        }
    }

    @Test
    void privateListenerMethodIsDiscoveredAndInvoked() {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics, PrivateListenerGuild.class);
        TownCrier crier = new TownCrier(diagnostics);
        try {
            TownCrierRegistrar.register(container, crier);

            crier.proclaim(new GoldEvent(2));

            assertEquals(1, container.get(PrivateListenerGuild.class).heard());
        } finally {
            crier.close();
            container.close();
        }
    }

    @Test
    void inheritedListenerMethodIsDiscoveredAndInvoked() {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics, InheritedListenerGuild.class);
        TownCrier crier = new TownCrier(diagnostics);
        try {
            TownCrierRegistrar.register(container, crier);

            crier.proclaim(new GoldEvent(3));

            assertEquals(1, container.get(InheritedListenerGuild.class).heard);
        } finally {
            crier.close();
            container.close();
        }
    }

    @Test
    void overriddenAnnotatedListenerRunsOnceUsingTheMostDerivedMethod() {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics, OverriddenListenerGuild.class);
        TownCrier crier = new TownCrier(diagnostics);
        try {
            TownCrierRegistrar.register(container, crier);

            crier.proclaim(new GoldEvent(4));

            OverriddenListenerGuild guild = container.get(OverriddenListenerGuild.class);
            assertEquals(1, guild.derivedHeard);
            assertEquals(0, guild.baseHeard);
            assertEquals(List.of("derived"), EVENTS,
                    "the overridden listener must be registered once and run the subclass method");
        } finally {
            crier.close();
            container.close();
        }
    }

    // --- Validation (REALM-EVT-001) ---

    @Guild
    public static class StaticListenerGuild {

        @OnProclamation
        static void hear(GoldEvent event) {
        }
    }

    @Guild
    public static class ZeroParamListenerGuild {

        @OnProclamation
        void hear() {
        }
    }

    @Guild
    public static class TwoParamListenerGuild {

        @OnProclamation
        void hear(GoldEvent event, int extra) {
        }
    }

    @Guild
    public static class NonVoidListenerGuild {

        @OnProclamation
        String hear(GoldEvent event) {
            return "nope";
        }
    }

    @Guild
    public static class PrimitiveListenerGuild {

        @OnProclamation
        void hear(int event) {
        }
    }

    @Guild(scope = Scope.PROTOTYPE)
    public static class PrototypeListenerGuild {

        @OnProclamation
        void hear(GoldEvent event) {
        }
    }

    @Test
    void staticListenerIsRejectedWithRealmEvt001() {
        assertListenerRejected(StaticListenerGuild.class);
    }

    @Test
    void zeroParamListenerIsRejectedWithRealmEvt001() {
        assertListenerRejected(ZeroParamListenerGuild.class);
    }

    @Test
    void twoParamListenerIsRejectedWithRealmEvt001() {
        assertListenerRejected(TwoParamListenerGuild.class);
    }

    @Test
    void nonVoidListenerIsRejectedWithRealmEvt001() {
        assertListenerRejected(NonVoidListenerGuild.class);
    }

    @Test
    void primitiveListenerParameterIsRejectedWithRealmEvt001() {
        assertListenerRejected(PrimitiveListenerGuild.class);
    }

    @Test
    void prototypeListenerIsRejectedWithRealmEvt001() {
        assertListenerRejected(PrototypeListenerGuild.class);
    }

    private static void assertListenerRejected(Class<?> guildType) {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics, guildType);
        TownCrier crier = new TownCrier(diagnostics);
        try {
            RealmDispute dispute = assertThrows(RealmDispute.class,
                    () -> TownCrierRegistrar.register(container, crier),
                    "listener validation should reject " + guildType.getSimpleName());
            assertEquals(DiagnosticCodes.EVT_INVALID_LISTENER, dispute.diagnostic().code());
            assertEquals("REALM-EVT-001", dispute.diagnostic().code());
            assertEquals(Severity.ERROR, dispute.diagnostic().severity());
        } finally {
            crier.close();
            container.close();
        }
    }

    // --- Synchronous failure ---

    @Guild
    public static class AlphaThrowingListenerGuild {

        @OnProclamation
        void hear(GoldEvent event) {
            throw new IllegalStateException("sync-boom");
        }
    }

    @Guild
    public static class BetaAfterThrowListenerGuild {

        private int heard;

        @OnProclamation
        void hear(GoldEvent event) {
            heard++;
        }

        int heard() {
            return heard;
        }
    }

    @Test
    void synchronousFailurePropagatesAndStopsDelivery() {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics,
                AlphaThrowingListenerGuild.class, BetaAfterThrowListenerGuild.class);
        TownCrier crier = new TownCrier(diagnostics);
        try {
            TownCrierRegistrar.register(container, crier);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> crier.proclaim(new GoldEvent(5)));

            assertEquals("sync-boom", thrown.getMessage());
            assertEquals(0, container.get(BetaAfterThrowListenerGuild.class).heard(),
                    "listeners after a failing listener must not be called synchronously");
        } finally {
            crier.close();
            container.close();
        }
    }

    // --- Asynchronous delivery ---

    @Guild
    public static class AlphaAsyncOkGuild {

        @OnProclamation
        void hear(GoldEvent event) {
            EVENTS.add("alpha-async");
        }
    }

    @Guild
    public static class BetaAsyncOkGuild {

        @OnProclamation
        void hear(GoldEvent event) {
            EVENTS.add("beta-async");
        }
    }

    @Test
    void proclaimAsyncCompletesAfterDeliveringToAllMatchingListeners() throws Exception {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics, AlphaAsyncOkGuild.class, BetaAsyncOkGuild.class);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        TownCrier crier = new TownCrier(diagnostics, executor);
        try {
            TownCrierRegistrar.register(container, crier);

            CompletableFuture<Void> future = crier.proclaimAsync(new GoldEvent(6));
            assertNotNull(future);
            future.get(5, TimeUnit.SECONDS);

            assertTrue(future.isDone());
            assertEquals(List.of("alpha-async", "beta-async"), EVENTS);
        } finally {
            crier.close();
            container.close();
        }
    }

    @Guild
    public static class AlphaAsyncFailGuild {

        @OnProclamation
        void hear(GoldEvent event) {
            throw new IllegalStateException("async-first");
        }
    }

    @Guild
    public static class BetaAsyncFailGuild {

        @OnProclamation
        void hear(GoldEvent event) {
            throw new IllegalArgumentException("async-second");
        }
    }

    @Guild
    public static class GammaAsyncOkGuild {

        private int heard;

        @OnProclamation
        void hear(GoldEvent event) {
            heard++;
        }

        int heard() {
            return heard;
        }
    }

    @Test
    void asyncFailureCompletesExceptionallyReportsWarningsAndAttemptsAllListeners() throws Exception {
        Diagnostics diagnostics = newDiagnostics();
        Container container = container(diagnostics,
                AlphaAsyncFailGuild.class, BetaAsyncFailGuild.class, GammaAsyncOkGuild.class);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        TownCrier crier = new TownCrier(diagnostics, executor);
        try {
            TownCrierRegistrar.register(container, crier);

            CompletableFuture<Void> future = crier.proclaimAsync(new GoldEvent(7));
            ExecutionException execution = assertThrows(ExecutionException.class,
                    () -> future.get(5, TimeUnit.SECONDS));

            Throwable cause = execution.getCause();
            if (cause instanceof CompletionException completion && completion.getCause() != null) {
                cause = completion.getCause();
            }
            assertInstanceOf(IllegalStateException.class, cause,
                    "the future must fail with the first failing listener's exception");
            assertEquals("async-first", cause.getMessage());

            assertEquals(1, container.get(GammaAsyncOkGuild.class).heard(),
                    "every matching listener must still be attempted after failures");

            List<RealmDiagnostic> warnings = diagnostics.recorded().stream()
                    .filter(diagnostic -> diagnostic.code().equals(DiagnosticCodes.EVT_LISTENER_FAILED))
                    .toList();
            assertEquals(2, warnings.size(), "each async failure must record a REALM-EVT-002 warning");
            assertTrue(warnings.stream().allMatch(diagnostic -> diagnostic.severity() == Severity.WARN));
        } finally {
            crier.close();
            container.close();
        }
    }

    // --- Close semantics ---

    @Test
    void closeIsIdempotentAndRejectsFurtherProclamations() {
        Diagnostics diagnostics = newDiagnostics();
        TownCrier crier = new TownCrier(diagnostics);

        crier.close();
        crier.close();

        assertThrows(IllegalStateException.class, () -> crier.proclaim(new GoldEvent(8)));
        assertThrows(IllegalStateException.class, () -> crier.proclaimAsync(new GoldEvent(8)));
    }

    private static Diagnostics newDiagnostics() {
        return new Diagnostics(new Advisor(), new PrintStream(OutputStream.nullOutputStream()));
    }

    private static Container container(Diagnostics diagnostics, Class<?>... guildTypes) {
        Container container = new Container(List.of(guildTypes), diagnostics,
                (beanClass, displayName) -> null);
        container.initialize();
        return container;
    }
}
