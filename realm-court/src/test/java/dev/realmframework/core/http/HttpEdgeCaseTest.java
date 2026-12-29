package dev.realmframework.core.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.fixtures.edge.EdgeKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * HTTP behaviours the existing integration test does not cover: seed header on every error path,
 * null returns, thrown runtime exceptions, empty/whitespace/oversized bodies, path conversion
 * failures, void handlers, and multi-method {@code Allow} headers.
 */
class HttpEdgeCaseTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpClient client;
    private String savedProbability;

    @BeforeEach
    void setUp() {
        client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        savedProbability = System.getProperty(DragonAttack.PROBABILITY_PROPERTY);
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
    }

    @AfterEach
    void tearDown() {
        if (savedProbability == null) {
            System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
        } else {
            System.setProperty(DragonAttack.PROBABILITY_PROPERTY, savedProbability);
        }
    }

    @Test
    void seedHeaderIsPresentOnEveryErrorResponse() throws Exception {
        try (RealmHandle handle = boot()) {
            int port = handle.port();
            assertError(get(port, "/edge/nope"), 404, DiagnosticCodes.HTTP_NOT_FOUND);
            assertError(send(port, "DELETE", "/edge/multi", null), 405,
                    DiagnosticCodes.HTTP_METHOD_NOT_ALLOWED);
            assertError(post(port, "/edge/payload", "{not json"), 400,
                    DiagnosticCodes.HTTP_BAD_REQUEST);
            assertError(get(port, "/edge/boom"), 500, DiagnosticCodes.HTTP_INTERNAL_ERROR);
        }
    }

    @Test
    void bindsPathVariablesAndConvertsTheirTypes() throws Exception {
        try (RealmHandle handle = boot()) {
            int port = handle.port();

            HttpResponse<String> echo = get(port, "/edge/echo/the-king");
            assertEquals(200, echo.statusCode());
            assertEquals("the-king", mapper.readTree(echo.body()).get("id").asText());

            HttpResponse<String> number = get(port, "/edge/number/21");
            assertEquals(200, number.statusCode());
            assertEquals(42, mapper.readTree(number.body()).get("doubled").asInt());
        }
    }

    @Test
    void percentEncodedPathSegmentsAreDecodedBeforeBinding() throws Exception {
        try (RealmHandle handle = boot()) {
            int port = handle.port();
            assertEquals("hello world", echoId(port, "/edge/echo/hello%20world"));
            assertEquals("a/b", echoId(port, "/edge/echo/a%2Fb"));
            assertEquals("100%", echoId(port, "/edge/echo/100%25"));
            assertEquals("plus+sign", echoId(port, "/edge/echo/plus+sign"));
            assertEquals("café", echoId(port, "/edge/echo/caf%C3%A9"));
        }
    }

    @Test
    void percentEncodedLiteralSegmentMatchesDeclaredRoute() throws Exception {
        try (RealmHandle handle = boot()) {
            // %6D is 'm': the decoded segment still matches the literal /edge/multi route.
            HttpResponse<String> response = get(handle.port(), "/edge/%6Dulti");
            assertEquals(200, response.statusCode(), response.body());
            assertEquals("GET", mapper.readTree(response.body()).get("method").asText());
        }
    }

    private String echoId(int port, String path) throws Exception {
        HttpResponse<String> response = get(port, path);
        assertEquals(200, response.statusCode(), response.body());
        return mapper.readTree(response.body()).get("id").asText();
    }

    @Test
    void unparsablePathVariableIsABadRequest() throws Exception {
        try (RealmHandle handle = boot()) {
            HttpResponse<String> response = get(handle.port(), "/edge/number/not-a-number");
            assertError(response, 400, DiagnosticCodes.HTTP_BAD_REQUEST);
            assertTrue(mapper.readTree(response.body()).get("message").asText().contains("n"),
                    response.body());
        }
    }

    @Test
    void bindsPostBodyAndEchoesIt() throws Exception {
        try (RealmHandle handle = boot()) {
            HttpResponse<String> response = post(handle.port(), "/edge/payload",
                    "{\"name\":\"gold\",\"value\":17}");
            assertEquals(200, response.statusCode());
            JsonNode json = mapper.readTree(response.body());
            assertEquals("gold", json.get("name").asText());
            assertEquals(17, json.get("value").asInt());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
        }
    }

    @Test
    void methodNotAllowedListsEveryDeclaredMethodInAllow() throws Exception {
        try (RealmHandle handle = boot()) {
            HttpResponse<String> response = send(handle.port(), "DELETE", "/edge/multi", null);
            assertEquals(405, response.statusCode());
            String allow = response.headers().firstValue("Allow").orElse("");
            assertTrue(allow.contains("GET"), "Allow was '" + allow + "'");
            assertTrue(allow.contains("POST"), "Allow was '" + allow + "'");
        }
    }

    @Test
    void emptyAndWhitespaceBodiesAreBadRequests() throws Exception {
        try (RealmHandle handle = boot()) {
            int port = handle.port();
            assertError(post(port, "/edge/payload", ""), 400, DiagnosticCodes.HTTP_BAD_REQUEST);
            assertError(post(port, "/edge/payload", "    "), 400, DiagnosticCodes.HTTP_BAD_REQUEST);
        }
    }

    @Test
    void nullReturnIsSerialisedAsJsonNull() throws Exception {
        try (RealmHandle handle = boot()) {
            HttpResponse<String> response = get(handle.port(), "/edge/null");
            assertEquals(200, response.statusCode());
            assertEquals("null", response.body().trim());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
            assertTrue(response.headers().firstValue("Content-Type").orElse("")
                    .startsWith("application/json"));
        }
    }

    @Test
    void thrownRuntimeExceptionBecomesSane500JsonWithoutStackTrace() throws Exception {
        try (RealmHandle handle = boot()) {
            HttpResponse<String> response = get(handle.port(), "/edge/boom");
            assertError(response, 500, DiagnosticCodes.HTTP_INTERNAL_ERROR);
            String body = response.body();
            assertFalse(body.contains("kaboom-secret-marker"),
                    "internal exception message leaked into the response: " + body);
            assertFalse(body.contains("IllegalStateException"), "exception type leaked: " + body);
            assertFalse(body.contains("\tat "), "stack trace leaked into the response: " + body);
        }
    }

    @Test
    void voidHandlerReturns204WithSeedHeader() throws Exception {
        try (RealmHandle handle = boot()) {
            HttpResponse<String> response = post(handle.port(), "/edge/void", null);
            assertEquals(204, response.statusCode());
            assertEquals("", response.body());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
        }
    }

    @Test
    void oversizedMalformedBodyDoesNotHangAndReturns413() throws Exception {
        try (RealmHandle handle = boot()) {
            String huge = "x".repeat(2_000_000);
            HttpResponse<String> response = post(handle.port(), "/edge/payload", huge);
            assertError(response, 413, DiagnosticCodes.HTTP_PAYLOAD_TOO_LARGE);
        }
    }

    @Test
    void oversizedValidBodyIsAcceptedWithoutHanging() throws Exception {
        try (RealmHandle handle = boot()) {
            String name = "a".repeat(1_000_000);
            HttpResponse<String> response = post(handle.port(), "/edge/payload",
                    "{\"name\":\"" + name + "\",\"value\":1}");
            assertEquals(200, response.statusCode());
            assertEquals(name.length(), mapper.readTree(response.body()).get("name").asText().length());
        }
    }

    private RealmHandle boot() {
        return Realm.builder().seed(42).port(0).banner(Banner.OFF).establish(EdgeKingdom.class);
    }

    private void assertError(HttpResponse<String> response, int status, String code) throws Exception {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null),
                "X-Realm-Seed must be present on " + status + " responses");
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                        .startsWith("application/json"),
                "error responses must be JSON, was " + response.headers().firstValue("Content-Type"));
        JsonNode json = mapper.readTree(response.body());
        assertEquals(code, json.get("code").asText(), response.body());
        assertFalse(json.get("message").asText().isBlank(), "error message must not be blank");
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        return send(port, "GET", path, null);
    }

    private HttpResponse<String> post(int port, String path, String body) throws Exception {
        return send(port, "POST", path, body);
    }

    private HttpResponse<String> send(int port, String method, String path, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(30));
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
