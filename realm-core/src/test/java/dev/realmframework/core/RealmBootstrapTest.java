package dev.realmframework.core;

import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.fixtures.minimal.MinimalKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealmBootstrapTest {

    @AfterEach
    void restoreProperties() {
        System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
        System.clearProperty(Realm.BANNER_PROPERTY);
    }

    @Test
    void defaultBuilderUsesSeed42AndAnEphemeralPort() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(MinimalKingdom.class)) {
            assertEquals(42L, handle.seed());
            assertTrue(handle.port() > 0);
        }
        try (RealmHandle handle = Realm.builder().seed(1234L).banner(Banner.OFF).establish(MinimalKingdom.class)) {
            assertEquals(1234L, handle.seed());
        }
    }

    @Test
    void classWithoutKingdomAnnotationFailsFast() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(String.class));
        assertEquals(DiagnosticCodes.CFG_INVALID_KINGDOM, dispute.diagnostic().code());
        assertTrue(dispute.getMessage().contains("REALM-CFG-001"), dispute.getMessage());
        assertTrue(dispute.getMessage().contains("@Kingdom"), dispute.getMessage());
    }

    @Test
    void invalidDragonProbabilitySystemPropertyFailsFast() {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "definitely-not-a-number");
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(MinimalKingdom.class));
        assertEquals(DiagnosticCodes.CFG_INVALID_PROBABILITY, dispute.diagnostic().code());
        assertTrue(dispute.getMessage().contains("REALM-CFG-002"), dispute.getMessage());
    }

    @Test
    void occupiedPortFailsFastWithBindDiagnostic() throws Exception {
        try (ServerSocket blocker = new ServerSocket(0)) {
            int port = blocker.getLocalPort();
            RealmDispute dispute = assertThrows(RealmDispute.class,
                    () -> Realm.builder().port(port).banner(Banner.OFF).establish(MinimalKingdom.class));
            assertEquals(DiagnosticCodes.HTTP_BIND_FAILED, dispute.diagnostic().code());
            assertTrue(dispute.getMessage().contains(String.valueOf(port)), dispute.getMessage());
        }
    }
}
