package dev.realmframework.guard;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpRoyalDispute;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.Advisor;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link GuardRegistry} execution semantics and the {@link GuardRequest} / {@link GuardResponse}
 * snapshots: short-circuiting with {@code abort} or {@link HttpRoyalDispute}, guard misconfiguration
 * and unexpected failures mapped to {@code REALM-HTTP-004} diagnostics, calamity priority over a
 * guard dispute thrown after {@code proceed()}, and defensive copies on the snapshot types.
 */
class GuardRegistryTest {

    // --- Short-circuiting guards ---

    @Guild
    public static class AbortGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            context.abort(403, "REALM-GATE-001", "The gate is barred by the Royal Guard.");
        }
    }

    @Guild
    public static class DisputeGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            throw new HttpRoyalDispute(409, "REALM-GATE-002",
                    "The Royal Guard declares the petition in conflict.");
        }
    }

    @Test
    void abortShortCircuitsWithAnHttpRoyalDisputeAndNeverRunsDownstream() {
        GuardRegistry registry = registry(AbortGuardGuild.class);
        AtomicBoolean downstreamRan = new AtomicBoolean();

        HttpRoyalDispute dispute = assertThrows(HttpRoyalDispute.class,
                () -> registry.execute(request(), () -> {
                    downstreamRan.set(true);
                    return new GuardResponse(200, Map.of(), new byte[0]);
                }));

        assertEquals(403, dispute.statusCode());
        assertEquals("REALM-GATE-001", dispute.code());
        assertEquals("The gate is barred by the Royal Guard.", dispute.getMessage());
        assertFalse(downstreamRan.get(), "abort must short-circuit before the pipeline runs");
    }

    @Test
    void throwingHttpRoyalDisputeShortCircuitsAndNeverRunsDownstream() {
        GuardRegistry registry = registry(DisputeGuardGuild.class);
        AtomicBoolean downstreamRan = new AtomicBoolean();

        HttpRoyalDispute dispute = assertThrows(HttpRoyalDispute.class,
                () -> registry.execute(request(), () -> {
                    downstreamRan.set(true);
                    return new GuardResponse(200, Map.of(), new byte[0]);
                }));

        assertEquals(409, dispute.statusCode());
        assertEquals("REALM-GATE-002", dispute.code());
        assertEquals("The Royal Guard declares the petition in conflict.", dispute.getMessage());
        assertFalse(downstreamRan.get());
    }

    // --- Guard failures (REALM-HTTP-004 diagnostics) ---

    @Guild
    public static class IdleGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            // Neither proceed() nor abort(): a guard misconfiguration.
        }
    }

    @Guild
    public static class ExplodingGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            throw new IllegalStateException("secret-guard-detail");
        }
    }

    @Guild
    public static class DoubleProceedGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            context.proceed();
            context.proceed();
        }
    }

    @Test
    void guardReturningWithoutProceedOrAbortIsAnHttpInternalErrorDiagnostic() {
        GuardRegistry registry = registry(IdleGuardGuild.class);
        AtomicBoolean downstreamRan = new AtomicBoolean();

        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> registry.execute(request(), () -> {
                    downstreamRan.set(true);
                    return new GuardResponse(200, Map.of(), new byte[0]);
                }));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.HTTP_INTERNAL_ERROR, diagnostic.code());
        assertEquals("REALM-HTTP-004", diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(diagnostic.technical().contains("IdleGuardGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("returned without calling context.proceed()"),
                diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
        assertFalse(downstreamRan.get(), "an idle guard never runs the pipeline");
    }

    @Test
    void guardThrowingAnUnexpectedExceptionIsAnHttpInternalErrorDiagnosticWithCause() {
        GuardRegistry registry = registry(ExplodingGuardGuild.class);

        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> registry.execute(request(),
                        () -> new GuardResponse(200, Map.of(), new byte[0])));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals("REALM-HTTP-004", diagnostic.code());
        assertTrue(diagnostic.technical().contains("ExplodingGuardGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("secret-guard-detail"), diagnostic.technical());
        assertFalse(diagnostic.medieval().contains("secret-guard-detail"),
                "the client-facing rendering must not leak the exception message");
        assertInstanceOf(IllegalStateException.class, dispute.getCause());
        assertFalse(diagnostic.remedy().isBlank());
    }

    @Test
    void callingProceedTwiceIsAnHttpInternalErrorDiagnostic() {
        GuardRegistry registry = registry(DoubleProceedGuardGuild.class);

        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> registry.execute(request(),
                        () -> new GuardResponse(200, Map.of(), new byte[0])));

        assertEquals("REALM-HTTP-004", dispute.diagnostic().code());
        assertTrue(dispute.diagnostic().technical().contains("DoubleProceedGuardGuild"),
                dispute.diagnostic().technical());
        assertInstanceOf(IllegalStateException.class, dispute.getCause());
    }

    @Guild
    public static class FabricatingGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            // Tries to hand back a response it never obtained from proceed().
            context.setResponse(new GuardResponse(200, Map.of(), new byte[0]));
        }
    }

    @Test
    void guardReplacingTheResponseWithoutProceedingIsAnHttpInternalErrorDiagnostic() {
        GuardRegistry registry = registry(FabricatingGuardGuild.class);
        AtomicBoolean downstreamRan = new AtomicBoolean();

        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> registry.execute(request(), () -> {
                    downstreamRan.set(true);
                    return new GuardResponse(200, Map.of(), new byte[0]);
                }));

        assertEquals("REALM-HTTP-004", dispute.diagnostic().code());
        assertTrue(dispute.diagnostic().technical().contains("FabricatingGuardGuild"),
                dispute.diagnostic().technical());
        assertInstanceOf(IllegalStateException.class, dispute.getCause());
        assertFalse(downstreamRan.get(), "a guard that never proceeded never runs the pipeline");
    }

    @Guild
    public static class RealmDisputeGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.GUARD_INVALID,
                    Severity.ERROR,
                    "A guard raised its own dispute.",
                    "The guard raised a dispute.",
                    "Handle the dispute."));
        }
    }

    @Test
    void realmDisputeThrownByAGuardPropagatesUnchanged() {
        GuardRegistry registry = registry(RealmDisputeGuardGuild.class);

        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> registry.execute(request(),
                        () -> new GuardResponse(200, Map.of(), new byte[0])));

        assertEquals(DiagnosticCodes.GUARD_INVALID, dispute.diagnostic().code());
        assertTrue(dispute.diagnostic().technical().contains("A guard raised its own dispute."));
    }

    // --- Post-processing and calamity precedence ---

    @Guild
    public static class PostProcessGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            GuardResponse response = context.proceed();
            context.setResponse(response.withHeader("X-Guard", "seen"));
        }
    }

    @Test
    void guardCanPostProcessTheDownstreamResponseWithNewHeaders() {
        GuardRegistry registry = registry(PostProcessGuardGuild.class);
        GuardResponse original = new GuardResponse(200, Map.of("Content-Type", "application/json"),
                "{}".getBytes(StandardCharsets.UTF_8));

        GuardResponse response = registry.execute(request(), () -> original);

        assertEquals(200, response.status());
        assertEquals("seen", response.header("X-Guard"));
        assertEquals("application/json", response.header("Content-Type"));
        assertEquals("{}", new String(response.body(), StandardCharsets.UTF_8));
        assertFalse(original.hasHeader("X-Guard"), "the downstream response must not be mutated");
    }

    @Guild
    public static class CalamityMaskGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            context.proceed();
            throw new HttpRoyalDispute(409, "REALM-GATE-003", "Too late, the guard disputes the decree.");
        }
    }

    @Test
    void calamityResponseWinsOverAHttpRoyalDisputeThrownAfterProceed() {
        GuardRegistry registry = registry(CalamityMaskGuardGuild.class);
        GuardResponse calamity = new GuardResponse(503,
                Map.of("X-Realm-Calamity", "DRAGON_ATTACK", "Content-Type", "application/json"),
                "{\"code\":\"REALM-CAL-002\",\"message\":\"A dragon has descended.\"}"
                        .getBytes(StandardCharsets.UTF_8));

        GuardResponse response = registry.execute(request(), () -> calamity);

        assertEquals(503, response.status());
        assertEquals("DRAGON_ATTACK", response.header("X-Realm-Calamity"));
        assertTrue(new String(response.body(), StandardCharsets.UTF_8).contains("REALM-CAL-002"));
    }

    @Guild
    public static class LateDisputeGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            context.proceed();
            throw new HttpRoyalDispute(409, "REALM-GATE-004", "Too late, the guard disputes the decree.");
        }
    }

    @Test
    void guardDisputeAfterProceedReplacesANonCalamityResponse() {
        GuardRegistry registry = registry(LateDisputeGuardGuild.class);

        HttpRoyalDispute dispute = assertThrows(HttpRoyalDispute.class,
                () -> registry.execute(request(),
                        () -> new GuardResponse(200, Map.of("Content-Type", "application/json"),
                                "{}".getBytes(StandardCharsets.UTF_8))));

        assertEquals(409, dispute.statusCode());
        assertEquals("REALM-GATE-004", dispute.code());
        assertEquals("Too late, the guard disputes the decree.", dispute.getMessage());
    }

    @Guild
    public static class ExplodingAfterProceedGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            context.proceed();
            throw new IllegalStateException("guard-exploded-secret");
        }
    }

    @Guild
    public static class DisputingAfterProceedGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            context.proceed();
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.GUARD_INVALID,
                    Severity.ERROR,
                    "Guard dispute after proceed: guard-raise-secret.",
                    "The guard raised a dispute of its own.",
                    "Handle the dispute."));
        }
    }

    @Guild
    public static class ErrorAfterProceedGuardGuild {

        @RoyalGuard
        void guard(GuardContext context) {
            context.proceed();
            throw new AssertionError("guard-error-secret");
        }
    }

    @Test
    void unexpectedGuardExceptionAfterProceedDoesNotMaskACalamityResponse() {
        GuardRegistry registry = registry(ExplodingAfterProceedGuardGuild.class);
        List<RealmDiagnostic> suppressed = new ArrayList<>();

        GuardResponse response = registry.execute(request(), GuardRegistryTest::calamityResponse,
                suppressed::add);

        assertCalamityWins(response);
        assertEquals(1, suppressed.size(), "the guard failure must still be reported");
        RealmDiagnostic diagnostic = suppressed.get(0);
        assertEquals("REALM-HTTP-004", diagnostic.code());
        assertTrue(diagnostic.technical().contains("ExplodingAfterProceedGuardGuild"),
                diagnostic.technical());
        assertTrue(diagnostic.technical().contains("guard-exploded-secret"), diagnostic.technical());
        assertFalse(diagnostic.medieval().contains("guard-exploded-secret"),
                "the medieval rendering must not leak the exception message");
    }

    @Test
    void guardRealmDisputeAfterProceedDoesNotMaskACalamityResponse() {
        GuardRegistry registry = registry(DisputingAfterProceedGuardGuild.class);
        List<RealmDiagnostic> suppressed = new ArrayList<>();

        GuardResponse response = registry.execute(request(), GuardRegistryTest::calamityResponse,
                suppressed::add);

        assertCalamityWins(response);
        assertEquals(1, suppressed.size());
        RealmDiagnostic diagnostic = suppressed.get(0);
        assertEquals(DiagnosticCodes.GUARD_INVALID, diagnostic.code());
        assertTrue(diagnostic.technical().contains("guard-raise-secret"), diagnostic.technical());
    }

    @Test
    void errorThrownByAGuardAfterProceedDoesNotMaskACalamityResponse() {
        GuardRegistry registry = registry(ErrorAfterProceedGuardGuild.class);
        List<RealmDiagnostic> suppressed = new ArrayList<>();

        GuardResponse response = registry.execute(request(), GuardRegistryTest::calamityResponse,
                suppressed::add);

        assertCalamityWins(response);
        assertEquals(1, suppressed.size());
        RealmDiagnostic diagnostic = suppressed.get(0);
        assertEquals("REALM-HTTP-004", diagnostic.code());
        assertTrue(diagnostic.technical().contains("guard-error-secret"), diagnostic.technical());
    }

    @Test
    void httpRoyalDisputeThrownAfterProceedIsReportedToFailureSinkWhenCalamityWins() {
        GuardRegistry registry = registry(CalamityMaskGuardGuild.class);
        List<RealmDiagnostic> suppressed = new ArrayList<>();

        GuardResponse response = registry.execute(request(), GuardRegistryTest::calamityResponse,
                suppressed::add);

        assertCalamityWins(response);
        assertEquals(1, suppressed.size(),
                "HttpRoyalDispute thrown after proceed must be reported to the failure sink");
        RealmDiagnostic diagnostic = suppressed.get(0);
        assertEquals(DiagnosticCodes.HTTP_INTERNAL_ERROR, diagnostic.code());
        assertTrue(diagnostic.technical().contains("HttpRoyalDispute"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("CalamityMaskGuardGuild"), diagnostic.technical());
    }

    @Test
    void calamityCaptureSurvivesResponseReplacementByGuard() {
        // A guard that calls proceed() (obtaining a calamity response), then throws — the
        // calamity is captured at proceed() time so replacing headers later cannot erase it.
        // CalamityMaskGuardGuild calls proceed() then throws HttpRoyalDispute, which now also
        // gets reported. Verify the original 503 calamity body is returned unchanged.
        GuardRegistry registry = registry(CalamityMaskGuardGuild.class);
        List<RealmDiagnostic> sink = new ArrayList<>();

        GuardResponse result = registry.execute(request(), GuardRegistryTest::calamityResponse, sink::add);

        assertCalamityWins(result);
        assertEquals(1, sink.size(), "the HttpRoyalDispute must be emitted to the sink");
    }

    @Test
    void calamityResponseWinsOverAGuardFailureWithoutAnyFailureSink() {
        GuardRegistry registry = registry(ExplodingAfterProceedGuardGuild.class);

        GuardResponse response = registry.execute(request(), GuardRegistryTest::calamityResponse);

        assertCalamityWins(response);
    }

    @Test
    void unexpectedGuardExceptionAfterProceedStillFailsWithoutACalamityResponse() {
        GuardRegistry registry = registry(ExplodingAfterProceedGuardGuild.class);
        List<RealmDiagnostic> suppressed = new ArrayList<>();

        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> registry.execute(request(),
                        () -> new GuardResponse(200, Map.of("Content-Type", "application/json"),
                                "{}".getBytes(StandardCharsets.UTF_8)),
                        suppressed::add));

        assertEquals("REALM-HTTP-004", dispute.diagnostic().code());
        assertTrue(dispute.diagnostic().technical().contains("guard-exploded-secret"),
                dispute.diagnostic().technical());
        assertTrue(suppressed.isEmpty(), "nothing is suppressed when no calamity response exists");
    }

    @Test
    void errorThrownByAGuardWithoutACalamityResponseStillPropagates() {
        GuardRegistry registry = registry(ErrorAfterProceedGuardGuild.class);

        AssertionError error = assertThrows(AssertionError.class,
                () -> registry.execute(request(),
                        () -> new GuardResponse(200, Map.of(), new byte[0])));

        assertEquals("guard-error-secret", error.getMessage());
    }

    private static GuardResponse calamityResponse() {
        return new GuardResponse(503,
                Map.of("X-Realm-Calamity", "DRAGON_ATTACK", "Content-Type", "application/json"),
                "{\"code\":\"REALM-CAL-002\",\"message\":\"A dragon has descended.\"}"
                        .getBytes(StandardCharsets.UTF_8));
    }

    private static void assertCalamityWins(GuardResponse response) {
        assertEquals(503, response.status());
        assertEquals("DRAGON_ATTACK", response.header("X-Realm-Calamity"));
        assertTrue(new String(response.body(), StandardCharsets.UTF_8).contains("REALM-CAL-002"));
    }

    // --- Empty registry and request metadata ---

    @Guild
    public static class CapturingGuardGuild {

        static volatile GuardRequest captured;

        @RoyalGuard
        void guard(GuardContext context) {
            captured = context.request();
            context.proceed();
        }
    }

    @Test
    void emptyRegistryRunsOnlyTheDownstreamPipeline() {
        GuardRegistry registry = GuardRegistry.empty();
        assertTrue(registry.isEmpty());
        assertEquals(0, registry.size());
        assertTrue(registry.entries().isEmpty());

        GuardResponse expected = new GuardResponse(204, Map.of(), new byte[0]);
        AtomicBoolean downstreamRan = new AtomicBoolean();
        GuardResponse response = registry.execute(request(), () -> {
            downstreamRan.set(true);
            return expected;
        });

        assertSame(expected, response);
        assertTrue(downstreamRan.get());
    }

    @Test
    void guardSeesMethodPathQueryHeadersBodyAndRouteMetadata() throws Exception {
        Method decree = GuardRegistryTest.class.getDeclaredMethod("sampleDecree", String.class);
        GuardRequest request = new GuardRequest("GET", "/guarded/item/hello", "limit=1",
                Map.of("X-Test", List.of("one")), "payload".getBytes(StandardCharsets.UTF_8),
                "/guarded/item/{id}", "GET", decree);
        CapturingGuardGuild.captured = null;

        registry(CapturingGuardGuild.class).execute(request,
                () -> new GuardResponse(200, Map.of(), new byte[0]));

        GuardRequest captured = CapturingGuardGuild.captured;
        assertNotNull(captured);
        assertEquals("GET", captured.method());
        assertEquals("/guarded/item/hello", captured.path());
        assertEquals("limit=1", captured.rawQuery());
        assertEquals("one", captured.header("x-test"));
        assertEquals("payload", captured.bodyAsString());
        assertEquals("/guarded/item/{id}", captured.routePattern());
        assertEquals("GET", captured.routeMethod());
        assertEquals(decree, captured.decree());
    }

    @SuppressWarnings("unused")
    private static String sampleDecree(String id) {
        return id;
    }

    // --- GuardRequest snapshot ---

    @Test
    void guardRequestDefensivelyCopiesHeadersAndBody() {
        List<String> headerValues = new ArrayList<>(List.of("one"));
        Map<String, List<String>> headers = new LinkedHashMap<>();
        headers.put("X-Test", headerValues);
        byte[] body = "hello".getBytes(StandardCharsets.UTF_8);

        GuardRequest request = new GuardRequest("GET", "/guarded/item/hello", "a=1", headers, body,
                "/guarded/item/{id}", "GET", null);

        headerValues.add("two");
        headers.put("X-Later", List.of("no"));
        body[0] = 'X';

        assertEquals(Map.of("X-Test", List.of("one")), request.headers());
        assertEquals(List.of("one"), request.headers("X-Test"));
        assertEquals(List.of("one"), request.headers("x-test"),
                "header lookup must be case-insensitive");
        assertEquals("one", request.header("X-TEST"));
        assertTrue(request.hasHeader("x-test"));
        assertFalse(request.hasHeader("X-Missing"));
        assertNull(request.header("X-Missing"));
        assertEquals(List.of(), request.headers("X-Missing"));
        assertEquals("hello", request.bodyAsString());
        assertEquals("GET", request.method());
        assertEquals("/guarded/item/hello", request.path());
        assertEquals("a=1", request.rawQuery());
        assertEquals("/guarded/item/{id}", request.routePattern());
        assertEquals("GET", request.routeMethod());
        assertNull(request.decree());

        byte[] returned = request.body();
        returned[0] = 'Z';
        assertEquals("hello", request.bodyAsString(), "body() must return a defensive copy");
        assertThrows(UnsupportedOperationException.class,
                () -> request.headers().put("X", List.of("y")));
        assertThrows(UnsupportedOperationException.class,
                () -> request.headers().get("X-Test").add("y"));
    }

    @Test
    void guardRequestNormalisesNullsAndRejectsMissingMethodOrPath() {
        GuardRequest request = new GuardRequest("GET", "/x", null, null, null, null, null, null);

        assertEquals(Map.of(), request.headers());
        assertFalse(request.hasHeader("any"));
        assertEquals(0, request.body().length);
        assertEquals("", request.bodyAsString());
        assertNull(request.rawQuery());
        assertNull(request.routePattern());
        assertNull(request.routeMethod());
        assertNull(request.decree());

        assertThrows(NullPointerException.class,
                () -> new GuardRequest(null, "/x", null, null, null, null, null, null));
        assertThrows(NullPointerException.class,
                () -> new GuardRequest("GET", null, null, null, null, null, null, null));
    }

    // --- GuardResponse snapshot ---

    @Test
    void guardResponseDefensivelyCopiesHeadersAndBody() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);

        GuardResponse response = new GuardResponse(200, headers, body);

        headers.put("X-Later", "no");
        body[0] = 'X';

        assertEquals(200, response.status());
        assertEquals(Map.of("Content-Type", "application/json"), response.headers());
        assertEquals("application/json", response.header("content-type"));
        assertTrue(response.hasHeader("CONTENT-TYPE"));
        assertFalse(response.hasHeader("X-Later"));
        assertNull(response.header("X-Later"));
        assertEquals("{}", new String(response.body(), StandardCharsets.UTF_8));

        byte[] returned = response.body();
        returned[0] = 'Y';
        assertEquals("{}", new String(response.body(), StandardCharsets.UTF_8),
                "body() must return a defensive copy");
        assertThrows(UnsupportedOperationException.class,
                () -> response.headers().put("X", "y"));
    }

    @Test
    void guardResponseWithHeaderReplacesCaseInsensitivelyWithoutMutatingTheOriginal() {
        GuardResponse original = new GuardResponse(200, Map.of("Content-Type", "application/json"),
                "{}".getBytes(StandardCharsets.UTF_8));

        GuardResponse decorated = original
                .withHeader("content-type", "text/plain; charset=utf-8")
                .withHeader("X-Guard", "checked");

        assertEquals(200, decorated.status());
        assertEquals("text/plain; charset=utf-8", decorated.header("Content-Type"));
        assertEquals("checked", decorated.header("x-guard"));
        assertEquals(2, decorated.headers().size(),
                "withHeader replaces an existing header matching case-insensitively");
        assertEquals("{}", new String(decorated.body(), StandardCharsets.UTF_8));
        assertEquals("application/json", original.header("Content-Type"),
                "the original response must not be mutated");
        assertFalse(original.hasHeader("X-Guard"));
        assertThrows(UnsupportedOperationException.class,
                () -> decorated.headers().put("X", "y"));
    }

    @Test
    void guardResponseValidatesStatusAndNormalisesNulls() {
        GuardResponse empty = new GuardResponse(204, null, null);

        assertEquals(204, empty.status());
        assertEquals(Map.of(), empty.headers());
        assertEquals(0, empty.body().length);

        assertThrows(IllegalArgumentException.class,
                () -> new GuardResponse(99, Map.of(), new byte[0]));
        assertThrows(IllegalArgumentException.class,
                () -> new GuardResponse(600, Map.of(), new byte[0]));
        assertThrows(NullPointerException.class, () -> empty.withHeader(null, "value"));
        assertThrows(NullPointerException.class, () -> empty.withHeader("X", null));
    }

    // --- helpers ---

    private static GuardRegistry registry(Class<?>... guildTypes) {
        Diagnostics diagnostics = new Diagnostics(new Advisor(),
                new PrintStream(OutputStream.nullOutputStream(), true, StandardCharsets.UTF_8));
        Container container = new Container(List.of(guildTypes), diagnostics,
                (beanClass, displayName) -> null);
        try {
            container.initialize();
            return RoyalGuardRegistrar.register(container);
        } finally {
            container.close();
        }
    }

    private static GuardRequest request() {
        return new GuardRequest("GET", "/guarded/item/hello", null,
                Map.of("X-Test", List.of("one")), "body".getBytes(StandardCharsets.UTF_8),
                "/guarded/item/{id}", "GET", null);
    }
}
