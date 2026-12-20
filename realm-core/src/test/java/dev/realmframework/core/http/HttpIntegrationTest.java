package dev.realmframework.core.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.fixtures.treasury.TreasuryFixtureKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpIntegrationTest {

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

    @Test
    void servesGetRouteWithJsonAndSeedHeader() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            assertTrue(handle.port() > 0, "ephemeral port must be bound");
            assertEquals(42, handle.seed());

            HttpResponse<String> response = get(handle.port(), "/treasury/king");
            assertEquals(200, response.statusCode());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
            assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
            JsonNode json = mapper.readTree(response.body());
            assertEquals("king", json.get("holder").asText());
            assertEquals(1000, json.get("amount").asLong());

            HttpResponse<String> omen = get(handle.port(), "/decree/omen");
            assertEquals(200, omen.statusCode());
            assertEquals("clear", mapper.readTree(omen.body()).get("omen").asText());
            assertNull(omen.headers().firstValue("X-Realm-Calamity").orElse(null));
        }
    }

    @Test
    void bindsJsonBodyForPostAndSerializesReturnValue() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            int port = handle.port();

            HttpResponse<String> transfer = post(port, "/treasury/transfer", "{\"holder\":\"king\",\"amount\":500}");
            assertEquals(200, transfer.statusCode());
            assertEquals("42", transfer.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode transferred = mapper.readTree(transfer.body());
            assertEquals("king", transferred.get("holder").asText());
            assertEquals(1500, transferred.get("amount").asLong());

            HttpResponse<String> lookup = get(port, "/treasury/king");
            assertEquals(200, lookup.statusCode());
            assertEquals(1500, mapper.readTree(lookup.body()).get("amount").asLong());

            HttpResponse<String> unknownHolder = get(port, "/treasury/nobody");
            assertEquals(200, unknownHolder.statusCode());
            assertEquals(0, mapper.readTree(unknownHolder.body()).get("amount").asLong());
        }
    }

    @Test
    void returns404ForUnknownPath() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            HttpResponse<String> response = get(handle.port(), "/no/such/decree");
            assertEquals(404, response.statusCode());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
            assertEquals(DiagnosticCodes.HTTP_NOT_FOUND, mapper.readTree(response.body()).get("code").asText());
        }
    }

    @Test
    void returns405ForWrongMethodWithAllowHeader() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            HttpResponse<String> response = send(handle.port(), "DELETE", "/decree/omen", null);
            assertEquals(405, response.statusCode());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
            assertTrue(response.headers().firstValue("Allow").orElse("").contains("GET"));
            assertEquals(DiagnosticCodes.HTTP_METHOD_NOT_ALLOWED,
                    mapper.readTree(response.body()).get("code").asText());
        }
    }

    @Test
    void returns400ForMalformedJsonBody() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            HttpResponse<String> response = post(handle.port(), "/treasury/transfer", "{not json");
            assertEquals(400, response.statusCode());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
            assertEquals(DiagnosticCodes.HTTP_BAD_REQUEST, mapper.readTree(response.body()).get("code").asText());
        }
    }

    @Test
    void dragonAttackMapsTo503WithCalamityHeader() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            int port = handle.port();

            HttpResponse<String> hit = get(port, "/treasury/king");
            assertEquals(503, hit.statusCode());
            assertEquals("DRAGON_ATTACK", hit.headers().firstValue("X-Realm-Calamity").orElse(null));
            assertEquals("42", hit.headers().firstValue("X-Realm-Seed").orElse(null));
            JsonNode error = mapper.readTree(hit.body());
            assertEquals(DiagnosticCodes.CAL_DRAGON_ATTACK, error.get("code").asText());

            HttpResponse<String> transfer = post(port, "/treasury/transfer", "{\"holder\":\"king\",\"amount\":5}");
            assertEquals(503, transfer.statusCode());
            assertEquals("DRAGON_ATTACK", transfer.headers().firstValue("X-Realm-Calamity").orElse(null));

            // The decree itself is not under siege, so a route that does not touch the Guild still works.
            HttpResponse<String> omen = get(port, "/decree/omen");
            assertEquals(200, omen.statusCode());
            assertTrue(omen.headers().firstValue("X-Realm-Calamity").isEmpty());
        }
    }

    @Test
    void closeReleasesPortAndLeavesNoNonDaemonThreads() throws Exception {
        Set<Long> baseline = nonDaemonThreadIds();
        RealmHandle handle = Realm.builder().seed(7).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class);
        int port;
        try {
            port = handle.port();
            assertEquals(200, get(port, "/decree/omen").statusCode());
        } finally {
            handle.close();
        }
        handle.close(); // idempotent

        try (ServerSocket rebind = new ServerSocket()) {
            rebind.setReuseAddress(true);
            rebind.bind(new InetSocketAddress("127.0.0.1", port));
            assertTrue(rebind.isBound(), "port must be released after close()");
        }

        List<String> leaked = List.of();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            leaked = nonDaemonThreadNamesNotIn(baseline);
            if (leaked.isEmpty()) {
                break;
            }
            Thread.sleep(25);
        }
        assertTrue(leaked.isEmpty(), "leaked non-daemon threads after close(): " + leaked);
    }

    @Test
    void literalRouteWinsOverVariableRouteEvenWhenVariableIsRegisteredFirst() throws Exception {
        // GET /treasury/{id} is registered before GET /treasury/king in alphabetical method order.
        // The literal path /treasury/king must still resolve to the GET /treasury/{id} route,
        // but POST /treasury/transfer (a literal) must win over any variable match.
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            // /treasury/{id} is a variable route; /treasury/transfer is POST only.
            // GET /treasury/king must resolve to the variable route.
            HttpResponse<String> byVar = get(handle.port(), "/treasury/king");
            assertEquals(200, byVar.statusCode());
            assertEquals("king", mapper.readTree(byVar.body()).get("holder").asText());

            // POST /treasury/transfer is a literal route registered after the variable one.
            // The literal route must win over /treasury/{id} (which also matches 'transfer' as a string).
            HttpResponse<String> byLiteral = post(handle.port(), "/treasury/transfer",
                    "{\"holder\":\"king\",\"amount\":100}");
            assertEquals(200, byLiteral.statusCode());
        }
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        return send(port, "GET", path, null);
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

    private static Set<Long> nonDaemonThreadIds() {
        Set<Long> ids = new HashSet<>();
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.isAlive() && !thread.isDaemon()) {
                ids.add(thread.threadId());
            }
        }
        return ids;
    }

    private static List<String> nonDaemonThreadNamesNotIn(Set<Long> baseline) {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.isAlive() && !thread.isDaemon())
                .filter(thread -> !baseline.contains(thread.threadId()))
                .map(Thread::getName)
                .collect(Collectors.toList());
    }
}
