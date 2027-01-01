package dev.realmframework.core.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.fixtures.m5health.reserved.HealthReservedKingdom;
import dev.realmframework.fixtures.m5metrics.basic.MetricsBasicKingdom;
import dev.realmframework.fixtures.m5metrics.basic.MetricsGuardTrace;
import dev.realmframework.fixtures.m5metrics.calamity.MetricsCalamityKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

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
 * End-to-end M5 health and metrics endpoints: the built-in {@code GET /realm/health} and
 * {@code GET /realm/metrics} responses, request counting by method/status/route label with the
 * stable {@code UNMATCHED} label, self-exclusion of the metrics request, calamity ledger summary,
 * 405 with {@code Allow: GET}, 413 precedence, guard/calamity bypass, the
 * {@code realm.guard.health.enabled}/{@code realm.guard.metrics.enabled} kill switches, reserved
 * path fall-through and boot failure {@code REALM-CFG-005} for non-boolean settings.
 */
class HealthMetricsIntegrationTest {

    private static final String SEED = "42";

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpClient client;
    private String savedProbability;

    @BeforeEach
    void setUp() {
        client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        savedProbability = System.getProperty(DragonAttack.PROBABILITY_PROPERTY);
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        MetricsGuardTrace.clear();
    }

    @AfterEach
    void tearDown() {
        MetricsGuardTrace.clear();
        if (savedProbability == null) {
            System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
        } else {
            System.setProperty(DragonAttack.PROBABILITY_PROPERTY, savedProbability);
        }
    }

    // --- Health ---

    @Test
    void healthEndpointReportsUpKingdomAndSeed() throws Exception {
        try (RealmHandle handle = boot(MetricsBasicKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/realm/health");

            assertEquals(200, response.statusCode(), response.body());
            assertEquals(SEED, response.headers().firstValue("X-Realm-Seed").orElse(null));
            assertTrue(response.headers().firstValue("Content-Type").orElse("")
                    .startsWith("application/json; charset=utf-8"));

            JsonNode json = mapper.readTree(response.body());
            assertEquals("UP", json.get("status").asText());
            assertEquals("MetricsBasicKingdom", json.get("kingdom").asText());
            assertEquals(42, json.get("seed").asLong());
            assertEquals(3, json.size(), "the health body contains exactly status, kingdom and seed");
        }
    }

    // --- Metrics ---

    @Test
    void metricsEndpointReportsRequestCountsByMethodStatusAndRoute() throws Exception {
        try (RealmHandle handle = boot(MetricsBasicKingdom.class)) {
            int port = handle.port();

            HttpResponse<String> initialResponse = get(port, "/realm/metrics");
            assertMetricsResponse(initialResponse);
            JsonNode initial = mapper.readTree(initialResponse.body());
            assertEquals(0, initial.get("requests").get("total").asLong(),
                    "the metrics request must not be counted in its own snapshot");
            assertTrue(initial.get("requests").get("byMethod").isEmpty());
            assertTrue(initial.get("requests").get("byStatus").isEmpty());
            assertTrue(initial.get("requests").get("byRoute").isEmpty());
            assertEquals(0, initial.get("calamities").get("entries").asLong());
            assertEquals(0, initial.get("calamities").get("overflow").asLong());
            assertTrue(initial.get("calamities").get("byCalamity").isEmpty());
            assertTrue(initial.get("calamities").get("byOutcome").isEmpty());

            assertEquals(200, get(port, "/realm/health").statusCode());
            assertEquals(200, get(port, "/items/sword").statusCode());
            assertEquals(200, get(port, "/items/shield").statusCode());
            HttpResponse<String> created = post(port, "/items", "{\"name\":\"gold\"}");
            assertEquals(200, created.statusCode(), created.body());
            assertEquals(404, get(port, "/no/such/decree").statusCode());
            assertEquals(405, send(port, "DELETE", "/items/sword", null, Map.of()).statusCode());

            HttpResponse<String> secondResponse = get(port, "/realm/metrics");
            assertMetricsResponse(secondResponse);
            JsonNode metrics = mapper.readTree(secondResponse.body());
            JsonNode requests = metrics.get("requests");
            assertEquals(7, requests.get("total").asLong(),
                    "six requests plus the first metrics call precede this snapshot");
            assertEquals(5, requests.get("byMethod").get("GET").asLong());
            assertEquals(1, requests.get("byMethod").get("POST").asLong());
            assertEquals(1, requests.get("byMethod").get("DELETE").asLong());
            assertEquals(3, requests.get("byMethod").size());
            assertEquals(5, requests.get("byStatus").get("200").asLong());
            assertEquals(1, requests.get("byStatus").get("404").asLong());
            assertEquals(1, requests.get("byStatus").get("405").asLong());
            assertEquals(3, requests.get("byStatus").size());
            assertEquals(1, requests.get("byRoute").get("GET /realm/metrics").asLong());
            assertEquals(1, requests.get("byRoute").get("GET /realm/health").asLong());
            assertEquals(2, requests.get("byRoute").get("GET /items/{id}").asLong());
            assertEquals(1, requests.get("byRoute").get("POST /items").asLong());
            assertEquals(2, requests.get("byRoute").get("UNMATCHED").asLong());
            assertEquals(5, requests.get("byRoute").size(),
                    "only route patterns and the stable unmatched label, never raw paths");
            assertFalse(requests.get("byRoute").has("/no/such/decree"),
                    "raw unmatched paths must not appear in metrics");

            HttpResponse<String> thirdResponse = get(port, "/realm/metrics");
            JsonNode after = mapper.readTree(thirdResponse.body());
            assertEquals(8, after.get("requests").get("total").asLong(),
                    "the previous metrics call is now counted");
            assertEquals(2, after.get("requests").get("byRoute").get("GET /realm/metrics").asLong());
            assertEquals(6, after.get("requests").get("byMethod").get("GET").asLong());
        }
    }

    @Test
    void metricsRecordBindingErrorsAndOversizedRequests() throws Exception {
        try (RealmHandle handle = boot(MetricsBasicKingdom.class)) {
            int port = handle.port();

            HttpResponse<String> malformed = post(port, "/items", "{not json");
            assertEquals(400, malformed.statusCode(), malformed.body());
            assertEquals(SEED, malformed.headers().firstValue("X-Realm-Seed").orElse(null));

            byte[] oversized = new byte[1024 * 1024 + 1];
            Arrays.fill(oversized, (byte) 'x');
            HttpResponse<String> tooLarge = post(port, "/items",
                    new String(oversized, StandardCharsets.UTF_8));
            assertEquals(413, tooLarge.statusCode(), tooLarge.body());
            assertEquals(SEED, tooLarge.headers().firstValue("X-Realm-Seed").orElse(null));

            HttpResponse<String> metricsResponse = get(port, "/realm/metrics");
            assertMetricsResponse(metricsResponse);
            JsonNode requests = mapper.readTree(metricsResponse.body()).get("requests");
            assertEquals(2, requests.get("total").asLong(),
                    "the metrics request itself is not part of its own snapshot");
            assertEquals(1, requests.get("byStatus").get("400").asLong());
            assertEquals(1, requests.get("byStatus").get("413").asLong());
            assertEquals(1, requests.get("byRoute").get("POST /items").asLong(),
                    "a malformed body is still attributed to the matched route pattern");
            assertEquals(1, requests.get("byRoute").get("UNMATCHED").asLong(),
                    "an oversized body is rejected before routing and uses the stable label");
        }
    }

    @Test
    void calamityMetricsSummariseTheLedgerAndBypassInterception() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = boot(MetricsCalamityKingdom.class)) {
            int port = handle.port();

            HttpResponse<String> health = get(port, "/realm/health");
            assertEquals(200, health.statusCode(), "the health endpoint is not besieged");
            assertEquals("MetricsCalamityKingdom",
                    mapper.readTree(health.body()).get("kingdom").asText());
            assertEquals(0, handle.ledger().count(), "health bypasses calamity interception");

            HttpResponse<String> firstMetrics = get(port, "/realm/metrics");
            assertMetricsResponse(firstMetrics);
            assertEquals(0, handle.ledger().count(), "metrics bypass calamity interception");
            JsonNode before = mapper.readTree(firstMetrics.body());
            assertEquals(1, before.get("requests").get("total").asLong(),
                    "only the health request precedes this snapshot");
            assertEquals(1, before.get("requests").get("byRoute").get("GET /realm/health").asLong());
            assertEquals(0, before.get("calamities").get("entries").asLong());
            assertTrue(before.get("calamities").get("byCalamity").isEmpty());

            HttpResponse<String> strike = get(port, "/besieged/ping");
            assertEquals(503, strike.statusCode(), strike.body());
            assertEquals("DRAGON_ATTACK",
                    strike.headers().firstValue("X-Realm-Calamity").orElse(null));
            assertEquals(1, handle.ledger().count());

            HttpResponse<String> afterResponse = get(port, "/realm/metrics");
            assertMetricsResponse(afterResponse);
            JsonNode after = mapper.readTree(afterResponse.body());
            JsonNode calamities = after.get("calamities");
            assertEquals(1, calamities.get("entries").asLong());
            assertEquals(0, calamities.get("overflow").asLong());
            assertEquals(1, calamities.get("byCalamity").get("DRAGON_ATTACK").asLong());
            assertEquals(1, calamities.get("byCalamity").size());
            assertEquals(1, calamities.get("byOutcome").get("TRIGGERED").asLong());
            assertEquals(1, calamities.get("byOutcome").size());
            JsonNode requests = after.get("requests");
            assertEquals(3, requests.get("total").asLong(),
                    "health, the dragon strike and the first metrics call");
            assertEquals(2, requests.get("byStatus").get("200").asLong());
            assertEquals(1, requests.get("byStatus").get("503").asLong());
            assertEquals(1, requests.get("byRoute").get("GET /realm/health").asLong());
            assertEquals(1, requests.get("byRoute").get("GET /realm/metrics").asLong());
            assertEquals(1, requests.get("byRoute").get("GET /besieged/ping").asLong());
        }
    }

    @Test
    void healthAndMetricsBypassTheRoyalGuardChain() throws Exception {
        try (RealmHandle handle = boot(MetricsBasicKingdom.class)) {
            int port = handle.port();

            assertEquals(200, get(port, "/realm/health").statusCode());
            assertEquals(200, get(port, "/realm/metrics").statusCode());
            assertEquals(405, send(port, "POST", "/realm/health", null, Map.of()).statusCode());
            assertEquals(List.of(), MetricsGuardTrace.entries(),
                    "built-in endpoints bypass the Royal Guard chain");

            assertEquals(200, get(port, "/items/sword").statusCode());
            assertEquals(List.of("pre", "post"), MetricsGuardTrace.entries(),
                    "user routes still run the Royal Guard chain");
        }
    }

    // --- Non-GET and oversized bodies ---

    @Test
    void nonGetRequestsToEnabledEndpointsReturn405WithAllowGet() throws Exception {
        try (RealmHandle handle = boot(MetricsBasicKingdom.class)) {
            int port = handle.port();

            HttpResponse<String> healthPost = send(port, "POST", "/realm/health", null, Map.of());
            assertMethodNotAllowed(healthPost);
            HttpResponse<String> metricsPut = send(port, "PUT", "/realm/metrics", null, Map.of());
            assertMethodNotAllowed(metricsPut);
            assertEquals(List.of(), MetricsGuardTrace.entries(),
                    "405 on built-in endpoints bypasses the Royal Guard chain");

            JsonNode metrics = mapper.readTree(get(port, "/realm/metrics").body());
            JsonNode requests = metrics.get("requests");
            assertEquals(2, requests.get("total").asLong());
            assertEquals(1, requests.get("byMethod").get("POST").asLong());
            assertEquals(1, requests.get("byMethod").get("PUT").asLong());
            assertEquals(2, requests.get("byStatus").get("405").asLong());
            assertEquals(1, requests.get("byRoute").get("POST /realm/health").asLong());
            assertEquals(1, requests.get("byRoute").get("PUT /realm/metrics").asLong());
        }
    }

    @Test
    void percentEncodedBuiltInPathSelectsBuiltInEndpoint() throws Exception {
        // The built-in path matching percent-decodes segments, so /realm/%68ealth (where %68='h')
        // selects the health endpoint just like /realm/health, and is recorded under the canonical
        // route label GET /realm/health.
        try (RealmHandle handle = boot(MetricsBasicKingdom.class)) {
            int port = handle.port();

            HttpResponse<String> health = get(port, "/realm/%68ealth");
            assertEquals(200, health.statusCode(), health.body());
            assertEquals("UP", mapper.readTree(health.body()).get("status").asText());

            HttpResponse<String> metrics = get(port, "/realm/metrics");
            assertMetricsResponse(metrics);
            JsonNode requests = mapper.readTree(metrics.body()).get("requests");
            assertEquals(1, requests.get("byRoute").get("GET /realm/health").asLong(),
                    "the encoded path must be recorded under the canonical route label");
        }
    }

    @Test
    void oversizedBodyStillReturns413BeforeTheBuiltInEndpoint() throws Exception {
        try (RealmHandle handle = boot(MetricsBasicKingdom.class)) {
            byte[] oversized = new byte[1024 * 1024 + 1];
            Arrays.fill(oversized, (byte) 'x');

            HttpResponse<String> tooLarge = post(handle.port(), "/realm/health",
                    new String(oversized, StandardCharsets.UTF_8));

            assertErrorBody(tooLarge, 413, DiagnosticCodes.HTTP_PAYLOAD_TOO_LARGE);
            assertEquals(List.of(), MetricsGuardTrace.entries());
        }
    }

    // --- Kill switches ---

    @Test
    void disablingHealthFallsThroughToRoutingAndLeavesMetricsEnabled() throws Exception {
        try (RealmHandle handle = boot(MetricsBasicKingdom.class, "healthoff")) {
            int port = handle.port();

            assertErrorBody(get(port, "/realm/health"), 404, DiagnosticCodes.HTTP_NOT_FOUND);

            HttpResponse<String> metricsResponse = get(port, "/realm/metrics");
            assertMetricsResponse(metricsResponse);
            JsonNode metrics = mapper.readTree(metricsResponse.body());
            assertEquals(1, metrics.get("requests").get("total").asLong());
            assertEquals(1, metrics.get("requests").get("byStatus").get("404").asLong());
            assertEquals(1, metrics.get("requests").get("byRoute").get("UNMATCHED").asLong());
        }
    }

    @Test
    void disablingMetricsFallsThroughToRoutingAndLeavesHealthEnabled() throws Exception {
        try (RealmHandle handle = boot(MetricsBasicKingdom.class, "metricsoff")) {
            int port = handle.port();

            assertErrorBody(get(port, "/realm/metrics"), 404, DiagnosticCodes.HTTP_NOT_FOUND);

            HttpResponse<String> health = get(port, "/realm/health");
            assertEquals(200, health.statusCode(), health.body());
            assertEquals("UP", mapper.readTree(health.body()).get("status").asText());
        }
    }

    @Test
    void disablingBothEndpointsLeavesUserRoutesServing() throws Exception {
        try (RealmHandle handle = boot(MetricsBasicKingdom.class, "healthoff", "metricsoff")) {
            int port = handle.port();

            assertErrorBody(get(port, "/realm/health"), 404, DiagnosticCodes.HTTP_NOT_FOUND);
            assertErrorBody(get(port, "/realm/metrics"), 404, DiagnosticCodes.HTTP_NOT_FOUND);
            HttpResponse<String> item = get(port, "/items/sword");
            assertEquals(200, item.statusCode(), item.body());
            assertEquals("sword", mapper.readTree(item.body()).get("id").asText());
        }
    }

    @Test
    void disabledBuiltInsLetUserRoutesOnReservedPathsServe() throws Exception {
        try (RealmHandle enabled = boot(HealthReservedKingdom.class)) {
            JsonNode health = mapper.readTree(get(enabled.port(), "/realm/health").body());
            assertEquals("UP", health.get("status").asText(),
                    "the built-in endpoint owns /realm/health when enabled");
            assertFalse(health.has("source"));
            JsonNode metrics = mapper.readTree(get(enabled.port(), "/realm/metrics").body());
            assertTrue(metrics.has("requests"),
                    "the built-in endpoint owns /realm/metrics when enabled");
            assertFalse(metrics.has("source"));
        }
        try (RealmHandle healthOff = boot(HealthReservedKingdom.class, "healthoff")) {
            JsonNode health = mapper.readTree(get(healthOff.port(), "/realm/health").body());
            assertEquals("decree", health.get("source").asText(),
                    "with health disabled the user route serves /realm/health");
            JsonNode metrics = mapper.readTree(get(healthOff.port(), "/realm/metrics").body());
            assertTrue(metrics.has("requests"), "metrics stay enabled");
        }
        try (RealmHandle bothOff = boot(HealthReservedKingdom.class, "healthoff", "metricsoff")) {
            JsonNode health = mapper.readTree(get(bothOff.port(), "/realm/health").body());
            assertEquals("decree", health.get("source").asText());
            JsonNode metrics = mapper.readTree(get(bothOff.port(), "/realm/metrics").body());
            assertEquals("decree", metrics.get("source").asText());
        }
    }

    @Test
    void invalidGuardSettingFailsBootWithCfg005() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> boot(MetricsBasicKingdom.class, "guardbad"));

        assertEquals(DiagnosticCodes.CFG_INVALID_VALUE, dispute.diagnostic().code());
        assertEquals("REALM-CFG-005", dispute.diagnostic().code());
        assertTrue(dispute.diagnostic().technical().contains("realm.guard.health.enabled"),
                dispute.diagnostic().technical());
        assertTrue(dispute.diagnostic().technical().contains("maybe"),
                dispute.diagnostic().technical());
        assertFalse(dispute.diagnostic().medieval().isBlank());
        assertFalse(dispute.diagnostic().remedy().isBlank());
    }

    // --- helpers ---

    private static RealmHandle boot(Class<?> kingdom, String... profiles) {
        return Realm.builder().seed(42).port(0).banner(Banner.OFF).profiles(profiles)
                .establish(kingdom);
    }

    private void assertMetricsResponse(HttpResponse<String> response) throws Exception {
        assertEquals(200, response.statusCode(), response.body());
        assertEquals(SEED, response.headers().firstValue("X-Realm-Seed").orElse(null),
                "every response must carry X-Realm-Seed");
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .startsWith("application/json; charset=utf-8"));
        JsonNode json = mapper.readTree(response.body());
        assertNotNull(json.get("requests"));
        assertNotNull(json.get("calamities"));
    }

    private void assertMethodNotAllowed(HttpResponse<String> response) throws Exception {
        JsonNode error = assertErrorBody(response, 405, DiagnosticCodes.HTTP_METHOD_NOT_ALLOWED);
        assertEquals("GET", response.headers().firstValue("Allow").orElse(null));
        assertFalse(error.get("message").asText().isBlank());
    }

    private JsonNode assertErrorBody(HttpResponse<String> response, int status, String code)
            throws Exception {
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

    private HttpResponse<String> get(int port, String path) throws Exception {
        return send(port, "GET", path, null, Map.of());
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
