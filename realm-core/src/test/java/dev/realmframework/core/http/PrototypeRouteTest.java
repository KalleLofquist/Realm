package dev.realmframework.core.http;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.m1prototyperoute.decree.EphemeralDecreeGuild;
import dev.realmframework.fixtures.m1prototyperoute.decree.PrototypeDecreeKingdom;
import dev.realmframework.fixtures.m1prototyperoute.inheriteddecree.InheritedDecreeKingdom;
import dev.realmframework.fixtures.m1prototyperoute.inheriteddecree.InheritingDecreeGuild;
import dev.realmframework.fixtures.m1prototyperoute.privatedecree.HiddenDecreeGuild;
import dev.realmframework.fixtures.m1prototyperoute.privatedecree.PrivateDecreeKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A prototype Guild may not proclaim a {@code @RoyalDecree}; the failure happens after container
 * init and must still abdicate already-created singletons.
 */
class PrototypeRouteTest {

    private String savedProbability;
    private String savedBanner;

    @BeforeEach
    void setUp() {
        savedProbability = System.getProperty(DragonAttack.PROBABILITY_PROPERTY);
        savedBanner = System.getProperty(Realm.BANNER_PROPERTY);
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        resetFixtures();
    }

    @AfterEach
    void tearDown() {
        resetFixtures();
        restoreProperty(DragonAttack.PROBABILITY_PROPERTY, savedProbability);
        restoreProperty(Realm.BANNER_PROPERTY, savedBanner);
    }

    private static void resetFixtures() {
        PrototypeDecreeKingdom.reset();
        EphemeralDecreeGuild.reset();
        HiddenDecreeGuild.reset();
        InheritingDecreeGuild.reset();
    }

    private static void restoreProperty(String key, String saved) {
        if (saved == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, saved);
        }
    }

    @Test
    void prototypeGuildWithRoyalDecreeFailsBootWithRealmHttp005() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(PrototypeDecreeKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.HTTP_ROUTE_CONFIG, diagnostic.code());
        assertEquals("REALM-HTTP-005", diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-HTTP-005"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("EphemeralDecreeGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("@RoyalDecree"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("decree()"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("singleton"), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertTrue(diagnostic.remedy().contains("SINGLETON"), diagnostic.remedy());
        assertEquals(0, EphemeralDecreeGuild.createdCount(), "the rejected prototype must not be created");
    }

    @Test
    void failureAfterContainerInitStillAbdicatesAlreadyCreatedSingletons() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(PrototypeDecreeKingdom.class));

        assertEquals(DiagnosticCodes.HTTP_ROUTE_CONFIG, dispute.diagnostic().code());
        assertEquals(List.of("alpha-away"), List.copyOf(PrototypeDecreeKingdom.ABDICATIONS),
                "a failure after container init must still abdicate already-created singletons");
    }

    @Test
    void prototypeGuildWithOnlyPrivateRoyalDecreeBootsAndIgnoresPrivateDecree() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(PrivateDecreeKingdom.class)) {
            Container container = ((RealmRuntime) handle).container();
            assertEquals(0, HiddenDecreeGuild.createdCount(),
                    "a prototype with only a private decree must not be created at boot");
            assertTrue(container.beans().isEmpty(), "there are no singleton beans in this kingdom");
            assertEquals(1, container.definitions().size(), "the prototype definition is registered");

            HttpClient client = HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();
            HttpResponse<String> response = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + handle.port() + "/hidden"))
                            .timeout(Duration.ofSeconds(10)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(404, response.statusCode(),
                    "a private @RoyalDecree method must not be registered as a route: " + response.body());
            assertTrue(response.body().contains(DiagnosticCodes.HTTP_NOT_FOUND), response.body());
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
        }
    }

    @Test
    void prototypeGuildInheritingPublicRoyalDecreeFailsBootWithRealmHttp005() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(InheritedDecreeKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.HTTP_ROUTE_CONFIG, diagnostic.code());
        assertEquals("REALM-HTTP-005", diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-HTTP-005"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("InheritingDecreeGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("DecreeBase#inheritedDecree()"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("@RoyalDecree"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("singleton"), diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertTrue(diagnostic.remedy().contains("SINGLETON"), diagnostic.remedy());
        assertEquals(0, InheritingDecreeGuild.createdCount(),
                "the rejected prototype must not be created");
    }
}
