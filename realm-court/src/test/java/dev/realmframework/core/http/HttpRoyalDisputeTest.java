package dev.realmframework.core.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.core.Banner;
import dev.realmframework.core.HttpRoyalDispute;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.fixtures.m2httpdisp.HttpDisputeKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpRoyalDisputeTest {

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

    // --- 404 via HttpRoyalDispute ---

    @Test
    void notFoundViaHttpRoyalDispute() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(HttpDisputeKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/items/unknown");
            assertEquals(404, response.statusCode());
            assertNotNull(response.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode json = mapper.readTree(response.body());
            assertEquals("REALM-HTTP-002", json.get("code").asText());
            assertEquals("Not found", json.get("message").asText());
        }
    }

    // --- 422 via HttpRoyalDispute (custom 4xx) ---

    @Test
    void customStatusViaHttpRoyalDispute() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(HttpDisputeKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/validate/invalid");
            assertEquals(422, response.statusCode());
            assertNotNull(response.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode json = mapper.readTree(response.body());
            assertEquals("REALM-APP-001", json.get("code").asText());
            assertTrue(json.get("message").asText().contains("invalid"));
        }
    }

    // --- 503 via HttpRoyalDispute (5xx without dragon) ---

    @Test
    void fiveHundredViaHttpRoyalDisputeNoCalamityHeader() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(HttpDisputeKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/unavailable");
            assertEquals(503, response.statusCode());
            assertNotNull(response.headers().firstValue("X-Realm-Seed").orElse(null));
            // No dragon → no calamity header
            assertTrue(response.headers().firstValue("X-Realm-Calamity").isEmpty(),
                    "X-Realm-Calamity header must not be present for plain HttpRoyalDispute 503");
            JsonNode json = mapper.readTree(response.body());
            assertEquals("REALM-APP-002", json.get("code").asText());
            assertEquals("Service temporarily unavailable", json.get("message").asText());
        }
    }

    // --- X-Realm-Seed always present even on HttpRoyalDispute response ---

    @Test
    void seedHeaderPresentOnHttpRoyalDisputeResponse() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(99).port(0).banner(Banner.OFF)
                .establish(HttpDisputeKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/items/unknown");
            assertEquals("99", response.headers().firstValue("X-Realm-Seed").orElse(null));
        }
    }

    // --- Constructor validation ---

    @Test
    void constructorRejects2xx() {
        assertThrows(IllegalArgumentException.class, () -> new HttpRoyalDispute(200, "X", "y"));
    }

    @Test
    void constructorRejects399() {
        assertThrows(IllegalArgumentException.class, () -> new HttpRoyalDispute(399, "X", "y"));
    }

    @Test
    void constructorRejects600() {
        assertThrows(IllegalArgumentException.class, () -> new HttpRoyalDispute(600, "X", "y"));
    }

    @Test
    void constructorAccepts400() {
        HttpRoyalDispute d = new HttpRoyalDispute(400, "X", "y");
        assertEquals(400, d.statusCode());
        assertEquals("X", d.code());
        assertEquals("y", d.getMessage());
    }

    @Test
    void constructorAccepts599() {
        HttpRoyalDispute d = new HttpRoyalDispute(599, "X", "y");
        assertEquals(599, d.statusCode());
    }

    @Test
    void constructorRejectsNullCode() {
        assertThrows(NullPointerException.class, () -> new HttpRoyalDispute(400, null, "y"));
    }

    // --- helpers ---

    private HttpResponse<String> get(int port, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
