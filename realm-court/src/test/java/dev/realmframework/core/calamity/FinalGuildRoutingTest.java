package dev.realmframework.core.calamity;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.fixtures.sealedroute.SealedDecreeGuild;
import dev.realmframework.fixtures.sealedroute.SealedDecreeKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A final, besieged Guild must produce REALM-CAL-001 and be left unwrapped, but the application
 * must not silently lose it: its state and its Royal Decrees must still work.
 */
class FinalGuildRoutingTest {

    @AfterEach
    void restoreProperty() {
        System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
    }

    @Test
    void finalGuildIsUnwrappedButStillServesItsRoutes() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(SealedDecreeKingdom.class)) {
            assertTrue(handle.diagnostics().recorded().stream()
                            .anyMatch(d -> d.code().equals(DiagnosticCodes.CAL_SEALED_GUILD)),
                    "a final Guild must emit REALM-CAL-001");

            SealedDecreeGuild guild = handle.bean(SealedDecreeGuild.class);
            assertEquals(SealedDecreeGuild.class, guild.getClass(), "final Guild must be unwrapped");
            assertEquals("sealed-but-serving", guild.decree().get("status"));

            HttpClient client = HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();
            HttpResponse<String> response = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + handle.port() + "/sealed/decree"))
                            .timeout(Duration.ofSeconds(10)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), response.body());
            assertEquals("sealed-but-serving",
                    new ObjectMapper().readTree(response.body()).get("status").asText());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
        }
    }
}
