package dev.realmframework.core.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.Advisor;
import dev.realmframework.core.diagnostics.AdvisorStyle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.fixtures.m5guard.badsignature.GuardBadSignatureKingdom;
import dev.realmframework.fixtures.m5guard.besiegedguard.GuardBesiegedKingdom;
import dev.realmframework.fixtures.m5guard.calamity.GuardCalamityKingdom;
import dev.realmframework.fixtures.m5guard.calamityguardfailure.GuardFailureCalamityKingdom;
import dev.realmframework.fixtures.m5guard.metadata.GuardMetadataKingdom;
import dev.realmframework.fixtures.m5guard.metadata.MetadataDecreeGuild;
import dev.realmframework.fixtures.m5guard.metadata.MetadataGuardGuild;
import dev.realmframework.fixtures.m5guard.metadata.MetadataPayload;
import dev.realmframework.fixtures.m5guard.misconfigured.GuardMisconfiguredKingdom;
import dev.realmframework.fixtures.m5guard.ordering.AlphaGuardGuild;
import dev.realmframework.fixtures.m5guard.ordering.BetaGuardGuild;
import dev.realmframework.fixtures.m5guard.ordering.DeltaGuardGuild;
import dev.realmframework.fixtures.m5guard.ordering.GammaGuardGuild;
import dev.realmframework.fixtures.m5guard.ordering.GuardOrderDecreeGuild;
import dev.realmframework.fixtures.m5guard.ordering.GuardOrderKingdom;
import dev.realmframework.fixtures.m5guard.ordering.GuardTrace;
import dev.realmframework.fixtures.m5guard.prototype.GuardPrototypeKingdom;
import dev.realmframework.fixtures.m5guard.shortcircuit.GateDecreeGuild;
import dev.realmframework.fixtures.m5guard.shortcircuit.GuardGateKingdom;
import dev.realmframework.fixtures.m5guard.throwing.GuardThrowingKingdom;
import dev.realmframework.guard.GuardRegistry;
import dev.realmframework.guard.GuardRequest;
import dev.realmframework.guard.RoyalGuardRegistrar;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end Royal Guard middleware through {@code Realm.establish(...)}: deterministic guard
 * ordering around a route, response decoration that keeps {@code X-Realm-Seed}, short-circuits via
 * {@code HttpRoyalDispute}/{@code GuardContext.abort}, guard misconfiguration and unexpected
 * failures mapped to 500 {@code REALM-HTTP-004} without leaking internals, calamity precedence over
 * guard disputes and over any guard failure thrown after {@code proceed()}, guards running on the
 * real instance of a besieged Guild, bypassed 404/405/413 paths, validation downstream of guards,
 * and boot failures with {@code REALM-GUARD-001}.
 */
class GuardIntegrationTest {

    private static final String PREFIX = "By order of the Royal Guard, the petition was refused: ";
    private static final String SEED = "42";

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpClient client;
    private String savedProbability;

    @BeforeEach
    void setUp() {
        client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        savedProbability = System.getProperty(DragonAttack.PROBABILITY_PROPERTY);
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        GuardTrace.clear();
        MetadataGuardGuild.reset();
    }

    @AfterEach
    void tearDown() {
        GuardTrace.clear();
        MetadataGuardGuild.reset();
        if (savedProbability == null) {
            System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
        } else {
            System.setProperty(DragonAttack.PROBABILITY_PROPERTY, savedProbability);
        }
    }

    // --- Ordering and response decoration ---

    @Test
    void guardsRunInDeterministicOrderAroundTheRouteAndDecorateTheResponse() throws Exception {
        try (RealmHandle handle = boot(GuardOrderKingdom.class)) {
            GuardOrderDecreeGuild decree = handle.bean(GuardOrderDecreeGuild.class);

            HttpResponse<String> response = get(handle.port(), "/guarded/item/sword");

            assertEquals(200, response.statusCode(), response.body());
            assertEquals(SEED, response.headers().firstValue("X-Realm-Seed").orElse(null),
                    "a guarded response must keep X-Realm-Seed");
            assertTrue(response.headers().firstValue("Content-Type").orElse("")
                    .startsWith("application/json"));
            assertEquals("sword", mapper.readTree(response.body()).get("id").asText());
            assertEquals("checked", response.headers().firstValue("X-Guard-Alpha").orElse(null));
            assertEquals("checked", response.headers().firstValue("X-Guard-Beta").orElse(null));
            assertEquals("post:200", response.headers().firstValue("X-Guard-Gamma").orElse(null),
                    "the outer guard observes the final status when it decorates the response");

            assertEquals(List.of(
                    "gamma:pre",
                    "alpha:pre",
                    "beta:pre",
                    "delta:first:pre",
                    "delta:second:pre",
                    "route:sword",
                    "delta:second:post:200",
                    "delta:first:post:200",
                    "beta:post:200",
                    "alpha:post:200",
                    "gamma:post:200"), GuardTrace.entries(),
                    "guards run by ascending order, then Guild class name, then method name, and "
                            + "post-process in reverse order");
            assertEquals(1, decree.invocations());
        }
    }

    @Test
    void validationRunsDownstreamOfGuardsAndGuardsObserveTheValidationFailure() throws Exception {
        try (RealmHandle handle = boot(GuardOrderKingdom.class)) {
            GuardOrderDecreeGuild decree = handle.bean(GuardOrderDecreeGuild.class);

            HttpResponse<String> response = get(handle.port(), "/guarded/item/this-is-too-long");

            JsonNode error = errorBody(response, 400, DiagnosticCodes.GUARD_VALIDATION_FAILED);
            assertEquals(PREFIX + "path variable 'id' must be at most 8 characters long.",
                    error.get("message").asText());
            assertEquals("post:400", response.headers().firstValue("X-Guard-Gamma").orElse(null),
                    "guards decorate validation failures too");
            assertEquals(List.of(
                    "gamma:pre",
                    "alpha:pre",
                    "beta:pre",
                    "delta:first:pre",
                    "delta:second:pre",
                    "delta:second:post:400",
                    "delta:first:post:400",
                    "beta:post:400",
                    "alpha:post:400",
                    "gamma:post:400"), GuardTrace.entries(),
                    "the guards proceed into validation and never reach the route method");
            assertEquals(0, decree.invocations());
        }
    }

    @Test
    void guardRequestCarriesTheMatchedRouteAndRequestMetadata() throws Exception {
        try (RealmHandle handle = boot(GuardMetadataKingdom.class)) {
            String body = "{\"name\":\"Excalibur\"}";

            HttpResponse<String> response = send(handle.port(), "POST",
                    "/metadata/items/sword?limit=5", body, Map.of("X-Test", "one"));

            assertEquals(200, response.statusCode(), response.body());
            assertEquals(SEED, response.headers().firstValue("X-Realm-Seed").orElse(null));
            assertEquals("sword", mapper.readTree(response.body()).get("id").asText());
            assertEquals("Excalibur", mapper.readTree(response.body()).get("name").asText());

            GuardRequest captured = MetadataGuardGuild.captured();
            assertNotNull(captured, "the guard must observe the request snapshot");
            assertEquals("POST", captured.method());
            assertEquals("/metadata/items/sword", captured.path());
            assertEquals("limit=5", captured.rawQuery());
            assertEquals("one", captured.header("x-test"));
            assertEquals(body, captured.bodyAsString());
            assertEquals("/metadata/items/{id}", captured.routePattern());
            assertEquals("POST", captured.routeMethod());
            assertEquals(MetadataDecreeGuild.class.getMethod("item", String.class, MetadataPayload.class),
                    captured.decree());
        }
    }

    // --- Short-circuiting ---

    @Test
    void guardsShortCircuitWithHttpRoyalDisputeOrAbortBeforeTheRouteRuns() throws Exception {
        try (RealmHandle handle = boot(GuardGateKingdom.class)) {
            int port = handle.port();
            GateDecreeGuild decree = handle.bean(GateDecreeGuild.class);

            HttpResponse<String> dispute = get(port, "/gate/item/sword",
                    Map.of("X-Gate-Mode", "dispute"));
            JsonNode disputeError = errorBody(dispute, 403, "REALM-GATE-001");
            assertEquals("The gate is barred by the Royal Guard.", disputeError.get("message").asText());
            assertTrue(dispute.headers().firstValue("X-Realm-Calamity").isEmpty());
            assertEquals(0, decree.invocations(), "a short-circuiting guard never reaches the route");

            HttpResponse<String> abort = get(port, "/gate/item/sword",
                    Map.of("X-Gate-Mode", "abort"));
            JsonNode abortError = errorBody(abort, 409, "REALM-GATE-002");
            assertEquals("The Royal Guard declares the petition in conflict.",
                    abortError.get("message").asText());
            assertEquals(0, decree.invocations());

            HttpResponse<String> after = get(port, "/gate/item/sword",
                    Map.of("X-Gate-Mode", "after"));
            JsonNode afterError = errorBody(after, 422, "REALM-GATE-003");
            assertEquals("The Royal Guard overrules the decree after the fact.",
                    afterError.get("message").asText());
            assertEquals(1, decree.invocations(),
                    "a dispute thrown after proceed() replaces a non-calamity response");

            HttpResponse<String> passed = get(port, "/gate/item/sword");
            assertEquals(200, passed.statusCode(), passed.body());
            assertEquals(SEED, passed.headers().firstValue("X-Realm-Seed").orElse(null));
            assertEquals("sword", mapper.readTree(passed.body()).get("id").asText());
            assertEquals(2, decree.invocations());
        }
    }

    // --- Guard failures ---

    @Test
    void guardReturningWithoutProceedingIsA500Http004WithDiagnosticAndNoLeak() throws Exception {
        try (RealmHandle handle = boot(GuardMisconfiguredKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/misconfigured/gate");

            JsonNode error = errorBody(response, 500, DiagnosticCodes.HTTP_INTERNAL_ERROR);
            String message = error.get("message").asText();
            assertFalse(message.isBlank());
            assertNoLeak(message);

            RealmDiagnostic emitted = recorded(handle, DiagnosticCodes.HTTP_INTERNAL_ERROR);
            assertEquals(Severity.ERROR, emitted.severity());
            assertTrue(emitted.technical().contains("IdleGuardGuild"), emitted.technical());
            assertTrue(emitted.technical().contains("returned without calling context.proceed()"),
                    emitted.technical());
            assertFalse(emitted.medieval().isBlank());
            assertFalse(emitted.remedy().isBlank());
        }
    }

    @Test
    void guardThrowingUnexpectedExceptionIsA500Http004WithoutLeakingTheException() throws Exception {
        try (RealmHandle handle = boot(GuardThrowingKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/throwing/gate");

            JsonNode error = errorBody(response, 500, DiagnosticCodes.HTTP_INTERNAL_ERROR);
            String message = error.get("message").asText();
            assertFalse(message.isBlank());
            assertNoLeak(message);
            assertFalse(message.contains("secret-internal-detail"),
                    "the client-facing message must not leak the exception message: " + message);
            assertTrue(response.headers().firstValue("X-Realm-Calamity").isEmpty());

            RealmDiagnostic emitted = recorded(handle, DiagnosticCodes.HTTP_INTERNAL_ERROR);
            assertEquals(Severity.ERROR, emitted.severity());
            assertTrue(emitted.technical().contains("ExplodingGuardGuild"), emitted.technical());
            assertTrue(emitted.technical().contains("secret-internal-detail"),
                    "the server-side diagnostic keeps the cause: " + emitted.technical());
            assertFalse(emitted.medieval().contains("secret-internal-detail"),
                    "the medieval rendering must not leak the exception message");
        }
    }

    // --- Calamity precedence ---

    @Test
    void guardDisputeThrownAfterProceedReplacesANonCalamityResponse() throws Exception {
        try (RealmHandle handle = boot(GuardCalamityKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/calamity/attack");

            JsonNode error = errorBody(response, 409, "REALM-GATE-010");
            assertEquals("The guard disputes the decree after the fact.",
                    error.get("message").asText());
            assertTrue(response.headers().firstValue("X-Realm-Calamity").isEmpty(),
                    "no calamity struck, so no calamity header may appear");
        }
    }

    @Test
    void calamityResponseWinsOverAGuardDisputeThrownAfterProceed() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = boot(GuardCalamityKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/calamity/attack");

            assertEquals(503, response.statusCode(), response.body());
            assertEquals("DRAGON_ATTACK",
                    response.headers().firstValue("X-Realm-Calamity").orElse(null),
                    "the dragon strike must not be masked by a guard dispute");
            assertEquals(SEED, response.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode error = mapper.readTree(response.body());
            assertEquals(DiagnosticCodes.CAL_DRAGON_ATTACK, error.get("code").asText());
            assertEquals("REALM-CAL-002", error.get("code").asText());
            assertFalse(error.get("message").asText().contains("REALM-GATE-010"),
                    "the guard dispute must not replace the calamity response");
            assertFalse(error.get("message").asText().contains("guard disputes"),
                    "the guard dispute must not replace the calamity response");
        }
    }

    @Test
    void calamityResponseWinsOverGuardFailuresThrownAfterProceed() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = boot(GuardFailureCalamityKingdom.class)) {
            int port = handle.port();

            // Unexpected RuntimeException, guard RealmDispute and Error: none may mask the strike.
            for (String mode : List.of("runtime", "dispute", "error")) {
                HttpResponse<String> response = get(port, "/calamity-failure/attack",
                        Map.of("X-Guard-Failure", mode));

                assertEquals(503, response.statusCode(), mode + " -> " + response.body());
                assertEquals("DRAGON_ATTACK",
                        response.headers().firstValue("X-Realm-Calamity").orElse(null),
                        "the dragon strike must not be masked by a guard failure (" + mode + ")");
                assertEquals(SEED, response.headers().firstValue("X-Realm-Seed").orElse(null),
                        "the calamity response must keep X-Realm-Seed (" + mode + ")");
                assertTrue(response.headers().firstValue("Content-Type").orElse("")
                        .startsWith("application/json"));
                JsonNode error = mapper.readTree(response.body());
                assertEquals(DiagnosticCodes.CAL_DRAGON_ATTACK, error.get("code").asText(), mode);
                assertEquals("REALM-CAL-002", error.get("code").asText(), mode);
                String message = error.get("message").asText();
                assertFalse(message.isBlank(), mode);
                assertFalse(message.contains("guard-exploded-secret"), message);
                assertFalse(message.contains("guard-raise-secret"), message);
                assertFalse(message.contains("guard-error-secret"), message);
                assertFalse(message.contains("Guard dispute"), message);
                assertFalse(message.contains("Exception"), message);
            }

            // The suppressed guard failures are still reported to the realm's diagnostics.
            assertRecorded(handle, DiagnosticCodes.HTTP_INTERNAL_ERROR, "guard-exploded-secret");
            assertRecorded(handle, DiagnosticCodes.GUARD_INVALID, "guard-raise-secret");
            assertRecorded(handle, DiagnosticCodes.HTTP_INTERNAL_ERROR, "guard-error-secret");
        }
    }

    @Test
    void guardFailuresAfterProceedStillFailWithoutACalamityResponse() throws Exception {
        try (RealmHandle handle = boot(GuardFailureCalamityKingdom.class)) {
            int port = handle.port();

            HttpResponse<String> runtime = get(port, "/calamity-failure/attack",
                    Map.of("X-Guard-Failure", "runtime"));
            JsonNode runtimeError = errorBody(runtime, 500, DiagnosticCodes.HTTP_INTERNAL_ERROR);
            assertFalse(runtimeError.get("message").asText().contains("guard-exploded-secret"));
            assertTrue(runtime.headers().firstValue("X-Realm-Calamity").isEmpty());

            HttpResponse<String> dispute = get(port, "/calamity-failure/attack",
                    Map.of("X-Guard-Failure", "dispute"));
            JsonNode disputeError = errorBody(dispute, 500, DiagnosticCodes.GUARD_INVALID);
            assertEquals("The guard raised a dispute of its own.",
                    disputeError.get("message").asText());
            assertTrue(dispute.headers().firstValue("X-Realm-Calamity").isEmpty());

            HttpResponse<String> error = get(port, "/calamity-failure/attack",
                    Map.of("X-Guard-Failure", "error"));
            JsonNode errorError = errorBody(error, 500, DiagnosticCodes.HTTP_INTERNAL_ERROR);
            assertFalse(errorError.get("message").asText().contains("guard-error-secret"));
            assertTrue(error.headers().firstValue("X-Realm-Calamity").isEmpty());

            HttpResponse<String> passed = get(port, "/calamity-failure/attack");
            assertEquals(200, passed.statusCode(), passed.body());
            assertEquals("survived", mapper.readTree(passed.body()).get("status").asText());
        }
    }

    @Test
    void guardOnABesiegedGuildRunsOnTheRealInstanceOutsideTheCalamityChain() throws Exception {
        // With the dragon certain to strike, the guard's own public method would be struck as well
        // if it ran on the proxy instead of the real Guild instance.
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = boot(GuardBesiegedKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/besieged-guard/decree");

            assertEquals(503, response.statusCode(), response.body());
            assertEquals("DRAGON_ATTACK",
                    response.headers().firstValue("X-Realm-Calamity").orElse(null),
                    "the guard passed the petition on to the besieged route");
            assertEquals(SEED, response.headers().firstValue("X-Realm-Seed").orElse(null));
            assertEquals(DiagnosticCodes.CAL_DRAGON_ATTACK,
                    mapper.readTree(response.body()).get("code").asText());
        }
    }

    // --- Bypassed paths ---

    @Test
    void unmatchedMethodPathAndOversizedBodyBypassGuards() throws Exception {
        try (RealmHandle handle = boot(GuardOrderKingdom.class)) {
            int port = handle.port();
            GuardOrderDecreeGuild decree = handle.bean(GuardOrderDecreeGuild.class);

            HttpResponse<String> notFound = get(port, "/no/such/decree");
            errorBody(notFound, 404, DiagnosticCodes.HTTP_NOT_FOUND);
            assertEquals(List.of(), GuardTrace.entries(), "404 must not run guards");

            HttpResponse<String> methodNotAllowed = send(port, "DELETE", "/guarded/item/sword",
                    null, Map.of());
            errorBody(methodNotAllowed, 405, DiagnosticCodes.HTTP_METHOD_NOT_ALLOWED);
            assertTrue(methodNotAllowed.headers().firstValue("Allow").orElse("").contains("GET"));
            assertEquals(List.of(), GuardTrace.entries(), "405 must not run guards");

            byte[] oversized = new byte[1024 * 1024 + 1];
            Arrays.fill(oversized, (byte) 'x');
            HttpResponse<String> tooLarge = post(port, "/guarded/item/sword",
                    new String(oversized, StandardCharsets.UTF_8));
            errorBody(tooLarge, 413, DiagnosticCodes.HTTP_PAYLOAD_TOO_LARGE);
            assertEquals(List.of(), GuardTrace.entries(), "413 must not run guards");
            assertEquals(0, decree.invocations());
        }
    }

    @Test
    void malformedPercentEncodingPathBypassesGuards() throws Exception {
        // Invalid escapes are rejected client-side by java.net.http.HttpClient, so this is
        // exercised at the dispatcher seam (see RouterTest).
        Diagnostics diagnostics = new Diagnostics(new Advisor(AdvisorStyle.PLAIN),
                new PrintStream(OutputStream.nullOutputStream(), true, StandardCharsets.UTF_8));
        Container container = new Container(
                List.of(AlphaGuardGuild.class, BetaGuardGuild.class, GammaGuardGuild.class,
                        DeltaGuardGuild.class, GuardOrderDecreeGuild.class),
                diagnostics, (beanClass, displayName) -> null);
        try {
            container.initialize();
            GuardRegistry guards = RoyalGuardRegistrar.register(container);
            assertFalse(guards.isEmpty(), "the ordering fixture must register guards");
            Router router = RouteRegistrar.buildRouter(container);
            HttpDispatcher dispatcher = new HttpDispatcher(router, new ObjectMapper(), 42,
                    diagnostics, guards);

            dev.realmframework.core.spi.HttpResponse response = dispatcher.handle(
                    new dev.realmframework.core.spi.HttpRequest("GET", "/guarded/item/bad%ZZ",
                            null, Map.of(), new byte[0]));

            assertEquals(400, response.status());
            assertEquals(SEED, response.headers().get(HttpDispatcher.SEED_HEADER));
            assertEquals(DiagnosticCodes.HTTP_BAD_REQUEST,
                    mapper.readTree(response.body()).get("code").asText());
            assertEquals(List.of(), GuardTrace.entries(),
                    "a malformed request path must not run the Royal Guard chain");
        } finally {
            container.close();
        }
    }

    // --- Boot failures (REALM-GUARD-001) ---

    @Test
    void prototypeGuildWithAGuardFailsBootWithGuard001() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> boot(GuardPrototypeKingdom.class));
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.GUARD_INVALID, diagnostic.code());
        assertEquals("REALM-GUARD-001", diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-GUARD-001"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("Prototype Guild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("PrototypeGuardGuild"), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
    }

    @Test
    void guardWithABadSignatureFailsBootWithGuard001() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> boot(GuardBadSignatureKingdom.class));
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.GUARD_INVALID, diagnostic.code());
        assertEquals("REALM-GUARD-001", diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-GUARD-001"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("BadSignatureGuardGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("GuardContext"), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
    }

    // --- helpers ---

    private static RealmHandle boot(Class<?> kingdom) {
        return Realm.builder().seed(42).port(0).banner(Banner.OFF).profiles().establish(kingdom);
    }

    private JsonNode errorBody(HttpResponse<String> response, int status, String code) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals(SEED, response.headers().firstValue("X-Realm-Seed").orElse(null),
                "every response must carry X-Realm-Seed");
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .startsWith("application/json"));
        JsonNode error = mapper.readTree(response.body());
        assertEquals(code, error.get("code").asText());
        assertNotNull(error.get("message"));
        assertFalse(error.get("message").asText().isBlank());
        return error;
    }

    private static void assertNoLeak(String message) {
        assertFalse(message.contains("at dev.realmframework."),
                "no stack trace may leak to the client: " + message);
        assertFalse(message.contains("Exception"),
                "no internal exception detail may leak to the client: " + message);
        assertFalse(message.contains("IdleGuardGuild"),
                "the technical Guild name must not leak to the client: " + message);
        assertFalse(message.contains("ExplodingGuardGuild"),
                "the technical Guild name must not leak to the client: " + message);
        assertFalse(message.contains("context.proceed"),
                "internal API names must not leak to the client: " + message);
    }

    private static RealmDiagnostic recorded(RealmHandle handle, String code) {
        List<RealmDiagnostic> matching = handle.diagnostics().recorded().stream()
                .filter(diagnostic -> diagnostic.code().equals(code))
                .toList();
        assertFalse(matching.isEmpty(),
                "expected an emitted " + code + " diagnostic, found "
                        + handle.diagnostics().recorded().stream().map(RealmDiagnostic::code).toList());
        return matching.get(matching.size() - 1);
    }

    private static void assertRecorded(RealmHandle handle, String code, String technicalFragment) {
        boolean found = handle.diagnostics().recorded().stream()
                .anyMatch(diagnostic -> diagnostic.code().equals(code)
                        && diagnostic.technical().contains(technicalFragment));
        assertTrue(found, "expected an emitted " + code + " diagnostic whose technical cause contains '"
                + technicalFragment + "', found "
                + handle.diagnostics().recorded().stream()
                .map(diagnostic -> diagnostic.code() + ": " + diagnostic.technical())
                .toList());
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        return send(port, "GET", path, null, Map.of());
    }

    private HttpResponse<String> get(int port, String path, Map<String, String> headers)
            throws Exception {
        return send(port, "GET", path, null, headers);
    }

    private HttpResponse<String> post(int port, String path, String body) throws Exception {
        return send(port, "POST", path, body, Map.of());
    }

    private HttpResponse<String> send(int port, String method, String path, String body,
                                      Map<String, String> headers) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        headers.forEach(builder::header);
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
