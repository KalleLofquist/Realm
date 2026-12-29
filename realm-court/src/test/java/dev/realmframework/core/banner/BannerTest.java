package dev.realmframework.core.banner;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.fixtures.minimal.MinimalKingdom;
import dev.realmframework.fixtures.treasury.TreasuryFixtureKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BannerTest {

    @AfterEach
    void restoreProperties() {
        System.clearProperty(Realm.BANNER_PROPERTY);
        System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
    }

    @Test
    void verboseBannerHasTheExactProclamationShape() {
        String nl = System.lineSeparator();
        String expected = String.join(nl, List.of(
                "========================================",
                "       THE REALM AWAKENS",
                "========================================",
                "",
                "[REALM] The King has entered the throne room.",
                "[REALM] 2 subjects have been registered.",
                "[REALM] The Guilds have assembled.",
                "[REALM] The Royal Court is open on port 8080.",
                "[REALM] The seed of fate is 42.",
                "",
                "[CALAMITIES] A dragon has been spotted!",
                "[CALAMITIES] Treasury Guild is under attack.",
                "[CALAMITIES] 5% chance of dragon-related disruption.",
                "",
                "========================================",
                "       LONG LIVE THE KING!",
                "========================================")) + nl;

        BannerPrinter.State state = new BannerPrinter.State(2, 8080, 42, 0.05, List.of("Treasury Guild"));
        assertEquals(expected, BannerPrinter.render(state, Banner.VERBOSE));
    }

    @Test
    void quietSuppressesBannerFrameButKeepsLogLines() {
        BannerPrinter.State state = new BannerPrinter.State(2, 8080, 42, 0.05, List.of("Treasury Guild"));
        String quiet = BannerPrinter.render(state, Banner.QUIET);

        assertFalse(quiet.contains("===="));
        assertFalse(quiet.contains("THE REALM AWAKENS"));
        assertFalse(quiet.contains("LONG LIVE THE KING!"));
        assertTrue(quiet.contains("[REALM] The King has entered the throne room."));
        assertTrue(quiet.contains("[REALM] 2 subjects have been registered."));
        assertTrue(quiet.contains("[CALAMITIES] Treasury Guild is under attack."));
        assertTrue(quiet.contains("[CALAMITIES] 5% chance of dragon-related disruption."));
    }

    @Test
    void offPrintsNothing() {
        BannerPrinter.State state = new BannerPrinter.State(1, 9000, 7, 0.05, List.of());
        assertEquals("", BannerPrinter.render(state, Banner.OFF));
    }

    @Test
    void percentFormattingIsReadable() {
        assertEquals("5%", BannerPrinter.percent(0.05));
        assertEquals("2.5%", BannerPrinter.percent(0.025));
        assertEquals("0%", BannerPrinter.percent(0.0));
        assertEquals("100%", BannerPrinter.percent(1.0));
    }

    @Test
    void bootPrintsRealCountsPortAndSeed() throws Exception {
        System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
        String captured;
        int port;
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.VERBOSE)
                    .establish(TreasuryFixtureKingdom.class)) {
                port = handle.port();
            }
        } finally {
            System.setOut(original);
        }
        captured = buffer.toString(StandardCharsets.UTF_8);

        assertTrue(captured.contains("========================================"), captured);
        assertTrue(captured.contains("       THE REALM AWAKENS" + System.lineSeparator()), captured);
        assertTrue(captured.contains("[REALM] The King has entered the throne room."), captured);
        assertTrue(captured.contains("[REALM] 2 subjects have been registered."), captured);
        assertTrue(captured.contains("[REALM] The Guilds have assembled."), captured);
        assertTrue(captured.contains("[REALM] The Royal Court is open on port " + port + "."), captured);
        assertTrue(captured.contains("[REALM] The seed of fate is 42."), captured);
        assertTrue(captured.contains("[CALAMITIES] A dragon has been spotted!"), captured);
        assertTrue(captured.contains("[CALAMITIES] Treasury Fixture Guild is under attack."), captured);
        assertTrue(captured.contains("[CALAMITIES] 5% chance of dragon-related disruption."), captured);
        assertTrue(captured.contains("       LONG LIVE THE KING!"), captured);
    }

    @Test
    void systemPropertyControlsBannerModeByDefault() throws Exception {
        System.setProperty(Realm.BANNER_PROPERTY, "OFF");
        String offOutput = captureBoot(MinimalKingdom.class, null);
        assertEquals("", offOutput, "realm.banner=OFF must print nothing during a clean boot");

        System.setProperty(Realm.BANNER_PROPERTY, "QUIET");
        String quietOutput = captureBoot(MinimalKingdom.class, null);
        assertFalse(quietOutput.contains("===="), quietOutput);
        assertTrue(quietOutput.contains("[REALM] The King has entered the throne room."), quietOutput);
        assertTrue(quietOutput.contains("[REALM] 1 subject has been registered."), quietOutput);

        // Explicit builder configuration wins over the system property.
        System.setProperty(Realm.BANNER_PROPERTY, "OFF");
        String verboseOutput = captureBoot(MinimalKingdom.class, Banner.VERBOSE);
        assertTrue(verboseOutput.contains("THE REALM AWAKENS"), verboseOutput);
        assertTrue(verboseOutput.contains("LONG LIVE THE KING!"), verboseOutput);
    }

    private static String captureBoot(Class<?> kingdom, Banner banner) {
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            Realm.Builder builder = Realm.builder().seed(42).port(0);
            if (banner != null) {
                builder.banner(banner);
            }
            try (RealmHandle handle = builder.establish(kingdom)) {
                assertTrue(handle.port() > 0);
            }
        } finally {
            System.setOut(original);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }
}
