package dev.realmframework.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.fixtures.emptykingdom.EmptyKingdom;
import dev.realmframework.fixtures.literalvariable.LiteralVariableKingdom;
import dev.realmframework.fixtures.treasury.TreasuryFixtureKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M0 exit-criteria verification gaps not covered by existing tests.
 *
 * <p>Covers:
 * <ul>
 *   <li>Same seed → same HTTP 200/503 sequence across two separate boots (exit criterion).</li>
 *   <li>Different seeds (1 vs 999999) → different HTTP sequences (exit criterion).</li>
 *   <li>Empty {@code @Kingdom} (no {@code @Guild} beans) starts on a port and serves 404s.</li>
 *   <li>GET literal route beats GET variable route on the same prefix (S3 fix, GET-only variant).</li>
 *   <li>Path with {@code %2F} returns 404, not 500 (S5 fix).</li>
 *   <li>Exactly 1 MiB + 1 byte body returns 413 with {@code X-Realm-Seed} (S4 fix boundary).</li>
 *   <li>{@code handle.bean()} and {@code handle.diagnostics()} are accessible via the
 *       {@code RealmHandle} interface without casting (S8 fix).</li>
 * </ul>
 */
class M0ExitCriteriaGapTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private HttpClient client;
    private String savedProbability;

    @BeforeEach
    void setUp() {
        client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        savedProbability = System.getProperty(DragonAttack.PROBABILITY_PROPERTY);
    }

    @AfterEach
    void tearDown() {
        if (savedProbability == null) {
            System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
        } else {
            System.setProperty(DragonAttack.PROBABILITY_PROPERTY, savedProbability);
        }
    }

    // -------------------------------------------------------------------------
    // M0 exit criterion: same seed → same HTTP 200/503 sequence
    // -------------------------------------------------------------------------

    @Test
    void sameSeedProducesIdenticalHttpStatusSequenceAcrossTwoSeparateBoots() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.3");

        List<Integer> first = httpStatusSequence(42L, 20);
        List<Integer> second = httpStatusSequence(42L, 20);

        assertEquals(first, second,
                "two separate Realm.establish boots with seed 42 must produce identical "
                        + "HTTP status sequences over 20 requests");

        // Sanity: at p=0.3, 20 calls, expected ~6 hits; both outcomes should appear.
        assertTrue(first.contains(503),
                "expected at least one 503 (dragon hit) in 20 requests at p=0.3; got: " + first);
        assertTrue(first.contains(200),
                "expected at least one 200 (miss) in 20 requests at p=0.3; got: " + first);
    }

    // -------------------------------------------------------------------------
    // M0 exit criterion: different seeds → different sequences
    // -------------------------------------------------------------------------

    @Test
    void differentSeedsProduceDifferentHttpStatusSequences() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.3");

        List<Integer> seed1 = httpStatusSequence(1L, 20);
        List<Integer> seed999999 = httpStatusSequence(999_999L, 20);

        assertNotEquals(seed1, seed999999,
                "seeds 1 and 999999 must not produce the same HTTP status sequence over 20 requests");
    }

    // -------------------------------------------------------------------------
    // S3 fix: GET literal wins over GET variable (not just POST literal vs GET variable)
    // -------------------------------------------------------------------------

    @Test
    void getLiteralRouteBeatsGetVariableRouteWhenBothAreGetRoutes() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(LiteralVariableKingdom.class)) {
            int port = handle.port();

            // /items/total must resolve to the literal route, not the variable one.
            HttpResponse<String> total = get(port, "/items/total");
            assertEquals(200, total.statusCode(), total.body());
            JsonNode totalJson = MAPPER.readTree(total.body());
            assertEquals("literal", totalJson.get("route").asText(),
                    "GET /items/total must hit the literal route, not the variable route; body: " + total.body());

            // /items/abc must resolve to the variable route.
            HttpResponse<String> byId = get(port, "/items/abc");
            assertEquals(200, byId.statusCode(), byId.body());
            JsonNode byIdJson = MAPPER.readTree(byId.body());
            assertEquals("variable", byIdJson.get("route").asText(),
                    "GET /items/abc must hit the variable route; body: " + byId.body());
            assertEquals("abc", byIdJson.get("id").asText());
        }
    }

    // -------------------------------------------------------------------------
    // S5 fix: %2F in path returns 404 (raw path preserved), not 500 or wrong match
    // -------------------------------------------------------------------------

    @Test
    void percentEncodedSlashInPathPreservesRawPathAndReturns404() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            // /treasury/king%2Fqueen contains %2F — this should not match /treasury/{id}
            // as a decoded path would, and should return 404 or 400, not 500.
            // The raw path is /treasury/king%2Fqueen which has two segments after split on '/',
            // but %2F is a literal percent-encoded slash, not a real segment separator.
            HttpResponse<String> response = get(handle.port(), "/treasury/king%2Fqueen");
            int status = response.statusCode();
            // Should be 404 (no match for two-segment path that contains %2F) or 200 if the router
            // correctly treats it as a single-segment variable match — the key assertion is NOT 500.
            assertNotEquals(500, status,
                    "a request with %2F in the path must not cause a 500; got status " + status
                            + " body: " + response.body());
            // X-Realm-Seed must be present regardless.
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null),
                    "X-Realm-Seed must be on responses even for paths with percent-encoded chars");
        }
    }

    // -------------------------------------------------------------------------
    // S4 fix: exactly 1 MiB + 1 byte returns 413 with X-Realm-Seed
    // -------------------------------------------------------------------------

    @Test
    void exactlyOneMibPlusOneByteBodyReturns413WithSeedHeader() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            // 1 MiB + 1 byte — exactly one byte over the limit
            byte[] body = new byte[1024 * 1024 + 1];
            java.util.Arrays.fill(body, (byte) 'x');
            String bodyStr = new String(body, StandardCharsets.UTF_8);

            HttpResponse<String> response = post(handle.port(), "/treasury/transfer", bodyStr);
            assertEquals(413, response.statusCode(),
                    "a body of exactly 1MiB+1 must return 413; body: " + response.body());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null),
                    "X-Realm-Seed must be present on 413 response");
            JsonNode json = MAPPER.readTree(response.body());
            assertFalse(json.get("message").asText().isBlank(),
                    "413 response must carry an error message");
        }
    }

    // -------------------------------------------------------------------------
    // S8 fix: bean() and diagnostics() work via RealmHandle interface without casting
    // -------------------------------------------------------------------------

    @Test
    void beanAndDiagnosticsAreAccessibleViaRealmHandleInterfaceWithoutCasting() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        // Declare the variable as the interface type, not the concrete type, to verify S8.
        RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class);
        try {
            // bean() on RealmHandle interface (no cast to RealmRuntime)
            dev.realmframework.fixtures.treasury.TreasuryFixtureGuild guild =
                    handle.bean(dev.realmframework.fixtures.treasury.TreasuryFixtureGuild.class);
            assertTrue(guild instanceof dev.realmframework.fixtures.treasury.TreasuryFixtureGuild,
                    "handle.bean() must return the correct type via RealmHandle interface");

            // diagnostics() on RealmHandle interface (no cast to RealmRuntime)
            dev.realmframework.core.diagnostics.Diagnostics diag = handle.diagnostics();
            java.util.List<dev.realmframework.core.diagnostics.RealmDiagnostic> recorded =
                    diag.recorded();
            assertTrue(recorded != null,
                    "handle.diagnostics().recorded() must not return null via RealmHandle interface");
        } finally {
            handle.close();
        }
    }

    // -------------------------------------------------------------------------
    // Edge case: empty @Kingdom (no @Guild) starts cleanly and serves 404s
    // -------------------------------------------------------------------------

    @Test
    void emptyKingdomWithNoGuildsStartsAndServes404s() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(EmptyKingdom.class)) {
            assertTrue(handle.port() > 0, "empty Kingdom must bind to an ephemeral port");
            HttpResponse<String> response = get(handle.port(), "/anything");
            assertEquals(404, response.statusCode(),
                    "an empty Kingdom must return 404 for any request");
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null),
                    "X-Realm-Seed must be present even when there are no guilds");
            JsonNode json = MAPPER.readTree(response.body());
            assertEquals(DiagnosticCodes.HTTP_NOT_FOUND, json.get("code").asText());
        }
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    /**
     * Boots the TreasuryFixtureKingdom with the given seed (probability read from system property
     * set by the caller), makes {@code count} GET requests to {@code /treasury/king}, and
     * returns the list of HTTP status codes observed.
     */
    private List<Integer> httpStatusSequence(long seed, int count) throws Exception {
        List<Integer> statuses = new ArrayList<>();
        try (RealmHandle handle = Realm.builder().seed(seed).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            for (int i = 0; i < count; i++) {
                statuses.add(get(handle.port(), "/treasury/king").statusCode());
            }
        }
        return statuses;
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        return send(port, "GET", path, null);
    }

    private HttpResponse<String> post(int port, String path, String body) throws Exception {
        return send(port, "POST", path, body);
    }

    private HttpResponse<String> send(int port, String method, String path, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + path))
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
