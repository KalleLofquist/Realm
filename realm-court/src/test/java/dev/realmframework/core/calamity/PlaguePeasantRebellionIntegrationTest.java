package dev.realmframework.core.calamity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.calamities.CalamityRoll;
import dev.realmframework.calamities.CalamitySettings;
import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.PeasantRebellionException;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.fixtures.m4plaguepeasant.DualCalamityGuild;
import dev.realmframework.fixtures.m4plaguepeasant.MultiCalamityGuild;
import dev.realmframework.fixtures.m4plaguepeasant.OverrideFixtureGuild;
import dev.realmframework.fixtures.m4plaguepeasant.PeasantFixtureGuild;
import dev.realmframework.fixtures.m4plaguepeasant.PlagueFixtureGuild;
import dev.realmframework.fixtures.m4plaguepeasant.PlaguePeasantKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaguePeasantRebellionIntegrationTest {

    private static final long SEED = 42L;
    private static final String PEASANT_MESSAGE =
            "The peasants have risen against Peasant Decree Guild and cast the request into the mud.";

    private static final List<String> PROPERTY_KEYS = allPropertyKeys();
    private final Map<String, String> savedProperties = new LinkedHashMap<>();
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .build();

    @BeforeEach
    void saveAndClearProperties() {
        savedProperties.clear();
        for (String key : PROPERTY_KEYS) {
            savedProperties.put(key, System.getProperty(key));
            System.clearProperty(key);
        }
    }

    @AfterEach
    void restoreProperties() {
        for (String key : PROPERTY_KEYS) {
            String saved = savedProperties.get(key);
            if (saved == null) {
                System.clearProperty(key);
            } else {
                System.setProperty(key, saved);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Plague
    // -------------------------------------------------------------------------

    @Test
    void plagueProbabilityOneDelaysCoveredCallsAndRecordsDelayedLedger() throws Exception {
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "1000");

        Method method = PlagueFixtureGuild.class.getMethod("work", String.class);
        String signature = DragonAttack.signatureOf(method);

        try (RealmHandle handle = boot(SEED)) {
            PlagueFixtureGuild guild = handle.bean(PlagueFixtureGuild.class);
            long start = System.nanoTime();
            assertEquals("work:x", guild.work("x"));
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;
            assertTrue(elapsedMillis >= 40,
                    "plague with probability 1.0 must delay the call, took " + elapsedMillis + " ms");

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(1, entries.size());
            CalamityLedger.Entry entry = entries.get(0);
            assertEquals(SEED, entry.seed());
            assertEquals(Calamity.PLAGUE, entry.calamity());
            assertEquals("Plague Fixture Guild", entry.guild());
            assertEquals(signature, entry.methodSignature());
            assertEquals(0L, entry.callIndex());
            assertEquals(1.0, entry.probability());
            assertEquals(1.0, entry.severity());
            assertEquals(CalamityRoll.roll(SEED, Calamity.PLAGUE, signature, 0L), entry.roll());
            assertEquals(CalamityLedger.Outcome.DELAYED, entry.outcome());
            assertTrue(entry.detail().contains("60 ms"), entry.detail());
        }
    }

    @Test
    void plagueProbabilityZeroNeverDelaysAndRecordsNotTriggered() {
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "0.0");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "60");

        int calls = 100;
        try (RealmHandle handle = boot(SEED)) {
            PlagueFixtureGuild guild = handle.bean(PlagueFixtureGuild.class);
            long start = System.nanoTime();
            for (int i = 0; i < calls; i++) {
                assertEquals("work:" + i, guild.work(String.valueOf(i)));
            }
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;
            assertTrue(elapsedMillis < 500,
                    "plague at probability 0.0 must not delay calls, took " + elapsedMillis + " ms");

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(calls, entries.size());
            for (CalamityLedger.Entry entry : entries) {
                assertEquals(Calamity.PLAGUE, entry.calamity());
                assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entry.outcome());
                assertEquals(0.0, entry.probability());
            }
        }
    }

    @Test
    void plagueOutcomesAreDeterministicForSameSeedAndDifferBySeed() {
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "0.5");
        System.setProperty(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "0");

        int calls = 200;
        PlagueRun first = plagueRun(SEED, calls);
        PlagueRun second = plagueRun(SEED, calls);
        PlagueRun differentSeed = plagueRun(43L, calls);

        assertEquals(first.outcomes(), second.outcomes(), "same seed must repeat the decisions");
        assertEquals(first.rolls(), second.rolls(), "same seed must repeat the rolls");
        assertNotEquals(first.outcomes(), differentSeed.outcomes(), "different seeds must differ");

        long hits = first.outcomes().stream()
                .filter(outcome -> outcome == CalamityLedger.Outcome.DELAYED)
                .count();
        assertTrue(hits > 0 && hits < calls,
                "expected both delayed and undelayed calls at p=0.5, got " + hits + "/" + calls);
    }

    @Test
    void plagueSeverityZeroDisablesEvenAtProbabilityOne() throws Exception {
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.severityProperty(Calamity.PLAGUE), "0.0");

        Method method = PlagueFixtureGuild.class.getMethod("work", String.class);
        String signature = DragonAttack.signatureOf(method);

        try (RealmHandle handle = boot(SEED)) {
            PlagueFixtureGuild guild = handle.bean(PlagueFixtureGuild.class);
            long start = System.nanoTime();
            for (int i = 0; i < 10; i++) {
                assertEquals("work:" + i, guild.work(String.valueOf(i)));
            }
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;
            assertTrue(elapsedMillis < 500,
                    "severity 0.0 must disable the plague delay, took " + elapsedMillis + " ms");

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(10, entries.size());
            for (int i = 0; i < entries.size(); i++) {
                CalamityLedger.Entry entry = entries.get(i);
                assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entry.outcome());
                assertEquals(1.0, entry.probability());
                assertEquals(0.0, entry.severity());
                assertEquals(CalamityRoll.roll(SEED, Calamity.PLAGUE, signature, i), entry.roll());
            }
        }
    }

    @Test
    void plagueSeverityHalfScalesEffectiveProbability() {
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.PLAGUE), "0.5");
        System.setProperty(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "0");

        int calls = 200;
        try (RealmHandle handle = boot(SEED)) {
            PlagueFixtureGuild guild = handle.bean(PlagueFixtureGuild.class);
            for (int i = 0; i < calls; i++) {
                guild.work(String.valueOf(i));
            }
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(calls, entries.size());
            int hits = 0;
            for (CalamityLedger.Entry entry : entries) {
                boolean expected = entry.roll() < 0.5;
                assertEquals(expected
                                ? CalamityLedger.Outcome.DELAYED
                                : CalamityLedger.Outcome.NOT_TRIGGERED,
                        entry.outcome(),
                        "severity 0.5 must halve probability 1.0 to 0.5");
                assertEquals(1.0, entry.probability());
                assertEquals(0.5, entry.severity());
                if (expected) {
                    hits++;
                }
            }
            assertTrue(hits > 0 && hits < calls,
                    "expected both hits and misses at effective p=0.5, got " + hits + "/" + calls);
        }
    }

    @Test
    void plagueSeverityHalfScalesDelay() {
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "100");
        System.setProperty(CalamitySettings.severityProperty(Calamity.PLAGUE), "0.5");
        System.setProperty(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "1000");

        try (RealmHandle handle = boot(SEED)) {
            PlagueFixtureGuild guild = handle.bean(PlagueFixtureGuild.class);
            long start = System.nanoTime();
            assertEquals("work:x", guild.work("x"));
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;
            assertTrue(elapsedMillis >= 30,
                    "severity 0.5 should delay ~50 ms, took " + elapsedMillis + " ms");
            CalamityLedger.Entry entry = handle.ledger().entries().get(0);
            assertEquals(CalamityLedger.Outcome.DELAYED, entry.outcome());
            assertTrue(entry.detail().contains("50 ms"), entry.detail());
        }
    }

    @Test
    void plagueMaxDelayCapIsRespectedAndReportedInLedger() {
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "500");
        System.setProperty(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY, "10");

        try (RealmHandle handle = boot(SEED)) {
            PlagueFixtureGuild guild = handle.bean(PlagueFixtureGuild.class);
            long start = System.nanoTime();
            assertEquals("work:x", guild.work("x"));
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;
            assertTrue(elapsedMillis < 400,
                    "the 500 ms base delay must be capped to 10 ms, took " + elapsedMillis + " ms");
            CalamityLedger.Entry entry = handle.ledger().entries().get(0);
            assertEquals(CalamityLedger.Outcome.DELAYED, entry.outcome());
            assertTrue(entry.detail().contains("10 ms"), entry.detail());
        }
    }

    // -------------------------------------------------------------------------
    // Peasant Rebellion
    // -------------------------------------------------------------------------

    @Test
    void peasantProbabilityOneAlwaysThrowsWithRealmCal004() throws Exception {
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "1.0");

        Method method = PeasantFixtureGuild.class.getMethod("toil", String.class);
        String signature = DragonAttack.signatureOf(method);
        int calls = 5;

        try (RealmHandle handle = boot(SEED)) {
            PeasantFixtureGuild guild = handle.bean(PeasantFixtureGuild.class);
            for (int i = 0; i < calls; i++) {
                PeasantRebellionException e = assertThrows(PeasantRebellionException.class,
                        () -> guild.toil("x"), "call " + i + " must rebel at probability 1.0");
                RealmDiagnostic diagnostic = e.diagnostic();
                assertEquals(DiagnosticCodes.CAL_PEASANT_REBELLION, diagnostic.code());
                assertEquals(Severity.WARN, diagnostic.severity());
                assertTrue(diagnostic.medieval().contains("Peasant Fixture Guild"), diagnostic.medieval());
                assertTrue(diagnostic.remedy().contains("peasant-rebellion.probability=0"),
                        diagnostic.remedy());
            }

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(calls, entries.size());
            for (int i = 0; i < calls; i++) {
                CalamityLedger.Entry entry = entries.get(i);
                assertEquals(Calamity.PEASANT_REBELLION, entry.calamity());
                assertEquals("Peasant Fixture Guild", entry.guild());
                assertEquals(signature, entry.methodSignature());
                assertEquals(i, entry.callIndex());
                assertEquals(1.0, entry.probability());
                assertEquals(1.0, entry.severity());
                assertEquals(CalamityRoll.roll(SEED, Calamity.PEASANT_REBELLION, signature, i),
                        entry.roll());
                assertEquals(CalamityLedger.Outcome.TRIGGERED, entry.outcome());
                assertFalse(entry.detail().isBlank());
            }
        }
    }

    @Test
    void peasantProbabilityZeroNeverFails() {
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "0.0");

        int calls = 100;
        try (RealmHandle handle = boot(SEED)) {
            PeasantFixtureGuild guild = handle.bean(PeasantFixtureGuild.class);
            for (int i = 0; i < calls; i++) {
                assertEquals("toil:" + i, guild.toil(String.valueOf(i)));
            }
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(calls, entries.size());
            for (CalamityLedger.Entry entry : entries) {
                assertEquals(Calamity.PEASANT_REBELLION, entry.calamity());
                assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entry.outcome());
                assertEquals(0.0, entry.probability());
            }
        }
    }

    @Test
    void peasantSeverityZeroDisablesEvenAtProbabilityOne() {
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.PEASANT_REBELLION), "0.0");

        try (RealmHandle handle = boot(SEED)) {
            PeasantFixtureGuild guild = handle.bean(PeasantFixtureGuild.class);
            for (int i = 0; i < 10; i++) {
                assertEquals("toil:" + i, guild.toil(String.valueOf(i)));
            }
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(10, entries.size());
            for (CalamityLedger.Entry entry : entries) {
                assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entry.outcome());
                assertEquals(0.0, entry.severity());
            }
        }
    }

    @Test
    void peasantRebellionMapsToHttp503WithCalamityHeader() throws Exception {
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED)) {
            HttpResponse<String> response = get(handle.port(), "/peasant");
            assertEquals(503, response.statusCode());
            assertEquals("PEASANT_REBELLION",
                    response.headers().firstValue("X-Realm-Calamity").orElse(null));
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
            assertTrue(response.headers().firstValue("Content-Type").orElse("")
                    .startsWith("application/json"));
            JsonNode json = mapper.readTree(response.body());
            assertEquals(DiagnosticCodes.CAL_PEASANT_REBELLION, json.get("code").asText());
            assertEquals(PEASANT_MESSAGE, json.get("message").asText());
            assertFalse(response.body().contains("at dev.realmframework"), "no stack traces in client body");
        }
    }

    // -------------------------------------------------------------------------
    // Chain composition, overrides and independent counters
    // -------------------------------------------------------------------------

    @Test
    void multipleCalamitiesAppendBothDecisionsInChainOrder() {
        // Plague hits, peasant misses: both decisions appear, Plague first.
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "0");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "0.0");

        try (RealmHandle handle = boot(SEED)) {
            MultiCalamityGuild guild = handle.bean(MultiCalamityGuild.class);
            assertEquals("multi:x", guild.work("x"));

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(2, entries.size());
            assertEquals(Calamity.PLAGUE, entries.get(0).calamity());
            assertEquals(CalamityLedger.Outcome.DELAYED, entries.get(0).outcome());
            assertEquals(0L, entries.get(0).callIndex());
            assertEquals(Calamity.PEASANT_REBELLION, entries.get(1).calamity());
            assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entries.get(1).outcome());
            assertEquals(0L, entries.get(1).callIndex());
        }

        // Plague misses, peasant hits: both decisions appear, then the call throws.
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "0.0");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED)) {
            MultiCalamityGuild guild = handle.bean(MultiCalamityGuild.class);
            assertThrows(PeasantRebellionException.class, () -> guild.work("y"));

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(2, entries.size());
            assertEquals(Calamity.PLAGUE, entries.get(0).calamity());
            assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entries.get(0).outcome());
            assertEquals(Calamity.PEASANT_REBELLION, entries.get(1).calamity());
            assertEquals(CalamityLedger.Outcome.TRIGGERED, entries.get(1).outcome());
        }
    }

    @Test
    void methodLevelUnderSiegeOverridesClassLevel() {
        // Class declares dragon; rebel() overrides to peasant only, dragon() keeps class dragon.
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "0.0");

        try (RealmHandle handle = boot(SEED)) {
            OverrideFixtureGuild guild = handle.bean(OverrideFixtureGuild.class);
            assertEquals("rebel:a", guild.rebel("a"), "method-level peasant hides the class dragon");
            assertThrows(DragonAttackException.class, () -> guild.dragon("b"));

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(2, entries.size());
            assertEquals(Calamity.PEASANT_REBELLION, entries.get(0).calamity());
            assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entries.get(0).outcome());
            assertEquals(Calamity.DRAGON_ATTACK, entries.get(1).calamity());
            assertEquals(CalamityLedger.Outcome.TRIGGERED, entries.get(1).outcome());
        }

        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED)) {
            OverrideFixtureGuild guild = handle.bean(OverrideFixtureGuild.class);
            assertThrows(PeasantRebellionException.class, () -> guild.rebel("c"));
            assertEquals("dragon:d", guild.dragon("d"), "class-level dragon still covers dragon()");

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(2, entries.size());
            assertEquals(Calamity.PEASANT_REBELLION, entries.get(0).calamity());
            assertEquals(CalamityLedger.Outcome.TRIGGERED, entries.get(0).outcome());
            assertEquals(Calamity.DRAGON_ATTACK, entries.get(1).calamity());
            assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entries.get(1).outcome());
        }
    }

    @Test
    void dragonTakesPrecedenceWhenBothDragonAndPeasantTrigger() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED)) {
            HttpResponse<String> response = get(handle.port(), "/dual");
            assertEquals(503, response.statusCode());
            assertEquals("DRAGON_ATTACK",
                    response.headers().firstValue("X-Realm-Calamity").orElse(null));
            JsonNode json = mapper.readTree(response.body());
            assertEquals(DiagnosticCodes.CAL_DRAGON_ATTACK, json.get("code").asText());
            assertEquals("A dragon has descended upon Dual Decree Guild and reduced the request to ash.",
                    json.get("message").asText());

            List<CalamityLedger.Entry> httpEntries = handle.ledger().entries();
            assertEquals(1, httpEntries.size(), "the dragon throws before the peasant link is reached");
            assertEquals(Calamity.DRAGON_ATTACK, httpEntries.get(0).calamity());
            assertEquals(CalamityLedger.Outcome.TRIGGERED, httpEntries.get(0).outcome());

            DualCalamityGuild guild = handle.bean(DualCalamityGuild.class);
            assertThrows(DragonAttackException.class, () -> guild.work("x"));
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(2, entries.size());
            assertEquals(Calamity.DRAGON_ATTACK, entries.get(1).calamity());
            assertEquals(CalamityLedger.Outcome.TRIGGERED, entries.get(1).outcome());
        }
    }

    @Test
    void declaringAndTriggeringPeasantDoesNotShiftDragonIndices() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.5");
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "0.0");
        int calls = 200;
        Method method = DualCalamityGuild.class.getMethod("work", String.class);
        String signature = DragonAttack.signatureOf(method);

        List<Long> hitsWithoutPeasant;
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = boot(SEED)) {
            DualCalamityGuild guild = handle.bean(DualCalamityGuild.class);
            for (int i = 0; i < calls; i++) {
                try {
                    guild.work(String.valueOf(i));
                } catch (DragonAttackException ignored) {
                    // expected on a dragon hit
                }
            }
            List<CalamityLedger.Entry> dragonEntries = entriesFor(handle, Calamity.DRAGON_ATTACK);
            assertEquals(calls, dragonEntries.size());
            assertDragonIndicesMatch(dragonEntries, signature);
            hitsWithoutPeasant = hitIndices(dragonEntries);
            assertFalse(hitsWithoutPeasant.isEmpty());
            assertTrue(hitsWithoutPeasant.size() < calls);
        }

        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = boot(SEED)) {
            DualCalamityGuild guild = handle.bean(DualCalamityGuild.class);
            int dragonHits = 0;
            int peasantHits = 0;
            for (int i = 0; i < calls; i++) {
                try {
                    guild.work(String.valueOf(i));
                } catch (DragonAttackException e) {
                    dragonHits++;
                } catch (PeasantRebellionException e) {
                    peasantHits++;
                }
            }
            List<CalamityLedger.Entry> dragonEntries = entriesFor(handle, Calamity.DRAGON_ATTACK);
            assertEquals(calls, dragonEntries.size(), "dragon must see every covered call in order");
            assertDragonIndicesMatch(dragonEntries, signature);
            assertEquals(hitsWithoutPeasant, hitIndices(dragonEntries),
                    "declaring/triggering peasant must not shift dragon hit indices");

            List<CalamityLedger.Entry> peasantEntries =
                    entriesFor(handle, Calamity.PEASANT_REBELLION);
            assertEquals(calls - dragonHits, peasantEntries.size());
            assertEquals(peasantHits, peasantEntries.size());
            for (int i = 0; i < peasantEntries.size(); i++) {
                CalamityLedger.Entry entry = peasantEntries.get(i);
                assertEquals(i, entry.callIndex(),
                        "peasant counters advance only on calls the dragon did not end");
                assertEquals(CalamityLedger.Outcome.TRIGGERED, entry.outcome());
            }
        }
    }

    @Test
    void globalKillSwitchSuppressesPlagueAndPeasant() {
        System.setProperty(CalamitySettings.ENABLED_PROPERTY, "false");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "60");
        System.setProperty(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED)) {
            PlagueFixtureGuild plague = handle.bean(PlagueFixtureGuild.class);
            PeasantFixtureGuild peasant = handle.bean(PeasantFixtureGuild.class);
            MultiCalamityGuild multi = handle.bean(MultiCalamityGuild.class);
            assertNotEquals(PlagueFixtureGuild.class, plague.getClass(), "still proxied");
            assertNotEquals(PeasantFixtureGuild.class, peasant.getClass(), "still proxied");

            long start = System.nanoTime();
            for (int i = 0; i < 5; i++) {
                assertEquals("work:" + i, plague.work(String.valueOf(i)));
                assertEquals("toil:" + i, peasant.toil(String.valueOf(i)));
                assertEquals("multi:" + i, multi.work(String.valueOf(i)));
            }
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;
            assertTrue(elapsedMillis < 500, "kill switch must suppress turmoil delays");
            assertEquals(0, handle.ledger().count());
            assertTrue(handle.ledger().entries().isEmpty());
        }
    }

    @Test
    void invalidPlagueAndPeasantSettingsFailBootWithCfg006() {
        assertBootFailure(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "2.0",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY, "-1",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY, "-0.1",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(DragonAttack.PROBABILITY_PROPERTY, "2.0",
                DiagnosticCodes.CFG_INVALID_PROBABILITY);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private record PlagueRun(List<CalamityLedger.Outcome> outcomes, List<Double> rolls) {
    }

    private static PlagueRun plagueRun(long seed, int calls) {
        try (RealmHandle handle = boot(seed)) {
            PlagueFixtureGuild guild = handle.bean(PlagueFixtureGuild.class);
            for (int i = 0; i < calls; i++) {
                guild.work(String.valueOf(i));
            }
            List<CalamityLedger.Outcome> outcomes = new ArrayList<>(calls);
            List<Double> rolls = new ArrayList<>(calls);
            for (CalamityLedger.Entry entry : handle.ledger().entries()) {
                outcomes.add(entry.outcome());
                rolls.add(entry.roll());
            }
            return new PlagueRun(List.copyOf(outcomes), List.copyOf(rolls));
        }
    }

    private static void assertDragonIndicesMatch(List<CalamityLedger.Entry> entries, String signature) {
        for (int i = 0; i < entries.size(); i++) {
            CalamityLedger.Entry entry = entries.get(i);
            assertEquals(i, entry.callIndex(), "dragon call indices must be 0..N-1");
            assertEquals(DragonAttack.roll(SEED, signature, i), entry.roll());
            assertEquals(DragonAttack.fires(SEED, signature, i, 0.5) ? CalamityLedger.Outcome.TRIGGERED
                            : CalamityLedger.Outcome.NOT_TRIGGERED,
                    entry.outcome());
        }
    }

    private static List<Long> hitIndices(List<CalamityLedger.Entry> entries) {
        List<Long> hits = new ArrayList<>();
        for (CalamityLedger.Entry entry : entries) {
            if (entry.outcome() == CalamityLedger.Outcome.TRIGGERED) {
                hits.add(entry.callIndex());
            }
        }
        return List.copyOf(hits);
    }

    private static List<CalamityLedger.Entry> entriesFor(RealmHandle handle, Calamity calamity) {
        return handle.ledger().entries().stream()
                .filter(entry -> entry.calamity() == calamity)
                .toList();
    }

    private static void assertBootFailure(String key, String value, String expectedCode) {
        System.setProperty(key, value);
        try {
            RealmDispute dispute = assertThrows(RealmDispute.class, () -> boot(SEED));
            RealmDiagnostic diagnostic = dispute.diagnostic();
            assertEquals(expectedCode, diagnostic.code());
            assertEquals(Severity.ERROR, diagnostic.severity());
            assertFalse(diagnostic.technical().isBlank());
            assertFalse(diagnostic.medieval().isBlank());
            assertFalse(diagnostic.remedy().isBlank());
        } finally {
            System.clearProperty(key);
        }
    }

    private static RealmHandle boot(long seed) {
        return Realm.builder()
                .seed(seed)
                .port(0)
                .banner(Banner.OFF)
                .profiles()
                .establish(PlaguePeasantKingdom.class);
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static List<String> allPropertyKeys() {
        List<String> keys = new ArrayList<>();
        keys.add(CalamitySettings.ENABLED_PROPERTY);
        keys.add(CalamitySettings.MAX_DELAY_MILLIS_PROPERTY);
        keys.add(CalamitySettings.LEDGER_CAPACITY_PROPERTY);
        keys.add(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY);
        keys.add(CalamitySettings.PLAGUE_DELAY_MILLIS_PROPERTY);
        keys.add(CalamitySettings.PEASANT_REBELLION_PROBABILITY_PROPERTY);
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }
}
