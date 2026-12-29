package dev.realmframework.core.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.fixtures.m2queryparam.QueryParamKingdom;
import dev.realmframework.fixtures.m2blankqp.BlankQueryParamKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueryParamTest {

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

    // --- String query param ---

    @Test
    void stringQueryParam() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/search?term=gold");
            assertEquals(200, response.statusCode());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode json = mapper.readTree(response.body());
            assertEquals("gold", json.get("term").asText());
        }
    }

    // --- int query param ---

    @Test
    void intQueryParam() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/page?n=3");
            assertEquals(200, response.statusCode());
            JsonNode json = mapper.readTree(response.body());
            assertEquals(3, json.get("page").asInt());
        }
    }

    // --- long query param ---

    @Test
    void longQueryParam() throws Exception {
        long bigValue = 9_876_543_210L;
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/large?val=" + bigValue);
            assertEquals(200, response.statusCode());
            JsonNode json = mapper.readTree(response.body());
            assertEquals(bigValue, json.get("value").asLong());
        }
    }

    // --- double query param ---

    @Test
    void doubleQueryParam() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/rate?value=0.75");
            assertEquals(200, response.statusCode());
            JsonNode json = mapper.readTree(response.body());
            assertEquals(0.75, json.get("rate").asDouble(), 0.0001);
        }
    }

    // --- boolean query param ---

    @Test
    void booleanQueryParamTrue() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/flag?enabled=true");
            assertEquals(200, response.statusCode());
            JsonNode json = mapper.readTree(response.body());
            assertTrue(json.get("enabled").asBoolean());
        }
    }

    @Test
    void booleanQueryParamFalse() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/flag?enabled=false");
            assertEquals(200, response.statusCode());
            JsonNode json = mapper.readTree(response.body());
            assertEquals(false, json.get("enabled").asBoolean());
        }
    }

    // --- UUID query param ---

    @Test
    void uuidQueryParam() throws Exception {
        UUID id = UUID.randomUUID();
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/uuid?id=" + id);
            assertEquals(200, response.statusCode());
            JsonNode json = mapper.readTree(response.body());
            assertEquals(id.toString(), json.get("id").asText());
        }
    }

    // --- Missing required query param → 400 ---

    @Test
    void missingRequiredQueryParamReturns400() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/search");
            assertEquals(400, response.statusCode());
            assertNotNull(response.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode json = mapper.readTree(response.body());
            assertEquals(DiagnosticCodes.HTTP_BAD_REQUEST, json.get("code").asText());
            assertTrue(json.get("message").asText().contains("term"));
        }
    }

    // --- Invalid type conversion → 400 ---

    @Test
    void invalidTypeConversionReturns400() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/page?n=notanumber");
            assertEquals(400, response.statusCode());
            JsonNode json = mapper.readTree(response.body());
            assertEquals(DiagnosticCodes.HTTP_BAD_REQUEST, json.get("code").asText());
        }
    }

    // --- Mixed path var + query param ---

    @Test
    void mixedPathVarAndQueryParam() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/items/sword?format=json");
            assertEquals(200, response.statusCode());
            JsonNode json = mapper.readTree(response.body());
            assertEquals("sword", json.get("id").asText());
            assertEquals("json", json.get("format").asText());
        }
    }

    // --- Multiple query params ---

    @Test
    void multipleQueryParams() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(QueryParamKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/multi?a=hello&b=7");
            assertEquals(200, response.statusCode());
            JsonNode json = mapper.readTree(response.body());
            assertEquals("hello", json.get("a").asText());
            assertEquals(7, json.get("b").asInt());
        }
    }

    // --- Blank @QueryParam name → boot fails with REALM-HTTP-005 (route config error) ---

    @Test
    void blankQueryParamNameFailsBootWithRouteConfigError() {
        RealmDispute ex = assertThrows(RealmDispute.class,
                () -> Realm.builder().seed(42).port(0).banner(Banner.OFF)
                        .establish(BlankQueryParamKingdom.class));
        assertEquals(DiagnosticCodes.HTTP_ROUTE_CONFIG, ex.diagnostic().code());
    }

    // --- helpers ---

    private HttpResponse<String> get(int port, String pathAndQuery) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + pathAndQuery))
                .GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
