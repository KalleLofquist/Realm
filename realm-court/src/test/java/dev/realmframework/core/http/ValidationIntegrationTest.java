package dev.realmframework.core.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.fixtures.m5validation.badbody.BadBodyKingdom;
import dev.realmframework.fixtures.m5validation.badconstraint.BadConstraintKingdom;
import dev.realmframework.fixtures.m5validation.basic.ValidationGuild;
import dev.realmframework.fixtures.m5validation.basic.ValidationKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end request validation through the Royal Guard: constraints on path variables, query
 * parameters and JSON bodies, deterministic violation ordering, 400 {@code REALM-GUARD-002}
 * responses, untouched {@code REALM-HTTP-001} binding errors, and boot failures for invalid
 * constraint declarations ({@code REALM-GUARD-003}).
 */
class ValidationIntegrationTest {

    private static final String PREFIX = "By order of the Royal Guard, the petition was refused: ";

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpClient client;
    private String savedProbability;

    @BeforeEach
    void setUp() {
        client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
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

    // --- Valid requests ---

    @Test
    void validPathQueryAndBodyRequestsPassWithJsonAndSeed() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            int port = handle.port();
            ValidationGuild guild = handle.bean(ValidationGuild.class);

            HttpResponse<String> item = get(port, "/validate/item/sword?amount=10");
            assertEquals(200, item.statusCode(), item.body());
            assertEquals("42", item.headers().firstValue("X-Realm-Seed").orElse(null));
            assertTrue(item.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
            JsonNode itemJson = mapper.readTree(item.body());
            assertEquals("sword", itemJson.get("id").asText());
            assertEquals(10, itemJson.get("amount").asInt());

            HttpResponse<String> search = get(port, "/validate/search?term=grail");
            assertEquals(200, search.statusCode(), search.body());
            assertEquals("grail", mapper.readTree(search.body()).get("term").asText());

            HttpResponse<String> order = post(port, "/validate/order",
                    "{\"holder\":\"king\",\"amount\":50,\"address\":{\"city\":\"Camelot\",\"gate\":\"north\"},"
                            + "\"items\":[{\"sku\":\"sword\",\"qty\":2}],\"scores\":[1,2],"
                            + "\"note\":{\"text\":\"ok\"}}");
            assertEquals(200, order.statusCode(), order.body());
            assertEquals("42", order.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode orderJson = mapper.readTree(order.body());
            assertEquals("king", orderJson.get("holder").asText());
            assertEquals(50, orderJson.get("amount").asLong());

            assertEquals(3, guild.invocations(), "valid requests must reach the Guild");
        }
    }

    @Test
    void boundaryValuesAtInclusiveBoundsPass() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            int port = handle.port();

            // Exactly 8 characters and amount at both bounds (min=1, max=100).
            HttpResponse<String> min = get(port, "/validate/item/12345678?amount=1");
            assertEquals(200, min.statusCode(), min.body());
            HttpResponse<String> max = get(port, "/validate/item/12345678?amount=100");
            assertEquals(200, max.statusCode(), max.body());
        }
    }

    @Test
    void validBodyAllowsNullSkippedFieldsAndEmptyItems() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            HttpResponse<String> response = post(handle.port(), "/validate/order",
                    "{\"holder\":\"king\",\"amount\":5,\"address\":{\"city\":\"Camelot\"},"
                            + "\"items\":[],\"scores\":[1],\"note\":null}");
            assertEquals(200, response.statusCode(), response.body());
            assertEquals("king", mapper.readTree(response.body()).get("holder").asText());
        }
    }

    // --- Path and query violations ---

    @Test
    void pathVariableAndQueryViolationsReturn400Guard002AndDoNotInvokeGuild() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            int port = handle.port();
            ValidationGuild guild = handle.bean(ValidationGuild.class);

            HttpResponse<String> both = get(port, "/validate/item/this-is-too-long?amount=0");
            assertEquals(400, both.statusCode(), both.body());
            assertEquals("42", both.headers().firstValue("X-Realm-Seed").orElse(null));
            assertTrue(both.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
            JsonNode error = mapper.readTree(both.body());
            assertEquals(DiagnosticCodes.GUARD_VALIDATION_FAILED, error.get("code").asText());
            assertEquals("REALM-GUARD-002", error.get("code").asText());
            assertEquals(message(
                            "path variable 'id' must be at most 8 characters long",
                            "query parameter 'amount' must be at least 1"),
                    error.get("message").asText());

            HttpResponse<String> tooLarge = get(port, "/validate/item/sword?amount=101");
            assertEquals(400, tooLarge.statusCode(), tooLarge.body());
            assertEquals(message("query parameter 'amount' must be at most 100"),
                    mapper.readTree(tooLarge.body()).get("message").asText());

            assertEquals(0, guild.invocations(), "the Guild must not be invoked when validation fails");
        }
    }

    @Test
    void blankSearchQueryTermFailsWithGuard002() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            int port = handle.port();
            ValidationGuild guild = handle.bean(ValidationGuild.class);

            HttpResponse<String> response = get(port, "/validate/search?term=%20%20");
            assertEquals(400, response.statusCode(), response.body());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode error = mapper.readTree(response.body());
            assertEquals(DiagnosticCodes.GUARD_VALIDATION_FAILED, error.get("code").asText());
            assertEquals(message("query parameter 'term' must not be blank"), error.get("message").asText());

            assertEquals(0, guild.invocations());
        }
    }

    // --- Existing binding behaviour stays REALM-HTTP-001 ---

    @Test
    void missingOrMalformedBindingStaysHttp001() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            int port = handle.port();

            HttpResponse<String> missingQuery = get(port, "/validate/item/sword");
            assertEquals(400, missingQuery.statusCode(), missingQuery.body());
            assertEquals(DiagnosticCodes.HTTP_BAD_REQUEST,
                    mapper.readTree(missingQuery.body()).get("code").asText());
            assertTrue(mapper.readTree(missingQuery.body()).get("message").asText()
                    .contains("Missing required query parameter 'amount'"));

            HttpResponse<String> malformedQuery = get(port, "/validate/item/sword?amount=abc");
            assertEquals(400, malformedQuery.statusCode(), malformedQuery.body());
            assertEquals(DiagnosticCodes.HTTP_BAD_REQUEST,
                    mapper.readTree(malformedQuery.body()).get("code").asText());
            assertTrue(mapper.readTree(malformedQuery.body()).get("message").asText()
                    .contains("Invalid query parameter 'amount'"));

            HttpResponse<String> missingSearch = get(port, "/validate/search");
            assertEquals(400, missingSearch.statusCode(), missingSearch.body());
            assertEquals(DiagnosticCodes.HTTP_BAD_REQUEST,
                    mapper.readTree(missingSearch.body()).get("code").asText());

            HttpResponse<String> emptyBody = post(port, "/validate/order", "");
            assertEquals(400, emptyBody.statusCode(), emptyBody.body());
            assertEquals(DiagnosticCodes.HTTP_BAD_REQUEST,
                    mapper.readTree(emptyBody.body()).get("code").asText());

            HttpResponse<String> malformedBody = post(port, "/validate/order", "{not json");
            assertEquals(400, malformedBody.statusCode(), malformedBody.body());
            assertEquals(DiagnosticCodes.HTTP_BAD_REQUEST,
                    mapper.readTree(malformedBody.body()).get("code").asText());
        }
    }

    // --- Body violations ---

    @Test
    void bodyViolationsReturnAllInDeterministicOrder() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            int port = handle.port();
            ValidationGuild guild = handle.bean(ValidationGuild.class);
            String payload = """
                    {"holder":" ","amount":0,"address":null,
                     "items":[{"sku":"","qty":-2}],"scores":[],
                     "note":{"text":"   "}}""";

            String expectedMessage = message(
                    "request body.holder must not be blank",
                    "request body.amount must be at least 1",
                    "request body.address must not be null",
                    "request body.items[0].sku must not be blank",
                    "request body.items[0].qty must be at least 0",
                    "request body.scores must have a size between 1 and 2",
                    "request body.note.text must not be blank");

            HttpResponse<String> first = post(port, "/validate/order", payload);
            assertEquals(400, first.statusCode(), first.body());
            assertEquals("42", first.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode error = mapper.readTree(first.body());
            assertEquals(DiagnosticCodes.GUARD_VALIDATION_FAILED, error.get("code").asText());
            assertEquals(expectedMessage, error.get("message").asText());

            HttpResponse<String> second = post(port, "/validate/order", payload);
            assertEquals(400, second.statusCode());
            assertEquals(expectedMessage, mapper.readTree(second.body()).get("message").asText(),
                    "repeated requests must report violations in the same order");

            assertEquals(0, guild.invocations(), "the Guild must not be invoked when validation fails");
        }
    }

    @Test
    void nestedBodyViolationsNameFieldPaths() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            HttpResponse<String> response = post(handle.port(), "/validate/order",
                    "{\"holder\":\"king\",\"amount\":5,"
                            + "\"address\":{\"city\":\"\",\"gate\":\"too-long-gate\"}}");
            assertEquals(400, response.statusCode(), response.body());
            JsonNode error = mapper.readTree(response.body());
            assertEquals(DiagnosticCodes.GUARD_VALIDATION_FAILED, error.get("code").asText());
            assertEquals(message(
                            "request body.address.city must not be blank",
                            "request body.address.gate must be at most 6 characters long"),
                    error.get("message").asText());
            assertFalse(error.get("message").asText().isBlank());
        }
    }

    @Test
    void optionalNestedFieldsAreSkippedButRequiredOnesReported() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            // items, scores and note are omitted (null) and skipped; amount is 0 and address
            // (which carries @Required) is null.
            HttpResponse<String> response = post(handle.port(), "/validate/order", "{\"holder\":\"king\"}");
            assertEquals(400, response.statusCode(), response.body());
            assertEquals(message(
                            "request body.amount must be at least 1",
                            "request body.address must not be null"),
                    mapper.readTree(response.body()).get("message").asText());
        }
    }

    @Test
    void mapBodyEntriesAreValidatedEndToEnd() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            int port = handle.port();
            ValidationGuild guild = handle.bean(ValidationGuild.class);

            HttpResponse<String> invalid = post(port, "/validate/inventory",
                    "{\"items\":{\"first\":{\"sku\":\"\",\"qty\":-1},"
                            + "\"second\":{\"sku\":\"shield\",\"qty\":0}}}");
            assertEquals(400, invalid.statusCode(), invalid.body());
            assertEquals("42", invalid.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode error = mapper.readTree(invalid.body());
            assertEquals(DiagnosticCodes.GUARD_VALIDATION_FAILED, error.get("code").asText());
            assertEquals(message(
                            "request body.items[first].sku must not be blank",
                            "request body.items[first].qty must be at least 0"),
                    error.get("message").asText());
            assertEquals(0, guild.invocations(), "the Guild must not be invoked when validation fails");

            HttpResponse<String> valid = post(port, "/validate/inventory",
                    "{\"items\":{\"second\":{\"sku\":\"shield\",\"qty\":0}}}");
            assertEquals(200, valid.statusCode(), valid.body());
            assertEquals(1, mapper.readTree(valid.body()).get("count").asInt());
            assertEquals(1, guild.invocations());
        }
    }

    @Test
    void nullJsonBodyFailsWithRequiredViolation() throws Exception {
        try (RealmHandle handle = bootBasic()) {
            HttpResponse<String> response = post(handle.port(), "/validate/order", "null");
            assertEquals(400, response.statusCode(), response.body());
            assertEquals(message("request body must not be null"),
                    mapper.readTree(response.body()).get("message").asText());
        }
    }

    // --- Invalid declarations fail boot with REALM-GUARD-003 ---

    @Test
    void invalidPathConstraintDeclarationFailsBootWithGuard003() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().seed(42).port(0).banner(Banner.OFF).profiles()
                        .establish(BadConstraintKingdom.class));
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.GUARD_INVALID_CONSTRAINT, diagnostic.code());
        assertEquals("REALM-GUARD-003", diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-GUARD-003"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("@Min"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("BadConstraintGuild"), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
    }

    @Test
    void invalidBodyConstraintDeclarationFailsBootWithGuard003() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().seed(42).port(0).banner(Banner.OFF).profiles()
                        .establish(BadBodyKingdom.class));
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.GUARD_INVALID_CONSTRAINT, diagnostic.code());
        assertEquals("REALM-GUARD-003", diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-GUARD-003"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("@NotBlank"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("BadBodyPayload"), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
    }

    // --- helpers ---

    private static RealmHandle bootBasic() {
        return Realm.builder().seed(42).port(0).banner(Banner.OFF).profiles()
                .establish(ValidationKingdom.class);
    }

    private static String message(String... violations) {
        return PREFIX + String.join("; ", List.of(violations)) + ".";
    }

    private HttpResponse<String> get(int port, String pathAndQuery) throws Exception {
        return send(port, "GET", pathAndQuery, null);
    }

    private HttpResponse<String> post(int port, String path, String body) throws Exception {
        return send(port, "POST", path, body);
    }

    private HttpResponse<String> send(int port, String method, String path, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
