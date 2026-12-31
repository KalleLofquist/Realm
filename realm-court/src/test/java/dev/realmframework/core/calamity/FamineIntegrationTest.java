package dev.realmframework.core.calamity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.calamities.CalamitySettings;
import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.FamineException;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.fixtures.m4famine.FamineDualGuild;
import dev.realmframework.fixtures.m4famine.FamineFixtureGuild;
import dev.realmframework.fixtures.m4famine.FamineKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FamineIntegrationTest {

    private static final long SEED = 42L;
    private static final String FAMINE_MESSAGE =
            "The granaries of Famine Fixture Guild are empty; the Guild can take no more petitioners.";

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

    @Test
    void concurrencyAdmitsQueuesAndRefusesWithLedgerOutcomes() throws Exception {
        configureFamine("1", "1", "2000", "1.0");
        Clock fixedClock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        Method holdMethod = FamineFixtureGuild.class.getMethod("hold", String.class);
        String holdSignature = DragonAttack.signatureOf(holdMethod);

        try (RealmHandle handle = boot(SEED, fixedClock)) {
            FamineFixtureGuild guild = handle.bean(FamineFixtureGuild.class);
            assertNotEquals(FamineFixtureGuild.class, guild.getClass(), "Famine Guild is proxied");
            guild.arm(1);

            AtomicReference<Object> holderResult = new AtomicReference<>();
            AtomicReference<Throwable> holderFailure = new AtomicReference<>();
            Thread holder = new Thread(() -> invoke(() -> guild.hold("a"), holderResult, holderFailure),
                    "famine-holder");
            AtomicReference<Object> waiterResult = new AtomicReference<>();
            AtomicReference<Throwable> waiterFailure = new AtomicReference<>();
            Thread waiter = new Thread(() -> invoke(() -> guild.hold("b"), waiterResult, waiterFailure),
                    "famine-waiter");
            try {
                holder.start();
                assertTrue(guild.awaitEntered(2_000L), "the holder must enter the covered method");
                waiter.start();
                awaitWaiting(waiter, "the second caller must queue for a slot");

                FamineException refused = assertThrows(FamineException.class, () -> guild.hold("c"));
                RealmDiagnostic diagnostic = refused.diagnostic();
                assertEquals(DiagnosticCodes.CAL_FAMINE, diagnostic.code());
                assertEquals(Severity.WARN, diagnostic.severity());
                assertTrue(diagnostic.medieval().contains("Famine Fixture Guild"),
                        diagnostic.medieval());
                assertTrue(diagnostic.medieval().contains("granaries"), diagnostic.medieval());
                assertTrue(diagnostic.remedy().contains("realm.calamities.famine."),
                        diagnostic.remedy());
                assertTrue(diagnostic.remedy().contains("severity"), diagnostic.remedy());
                assertTrue(diagnostic.technical().contains("queue full"), diagnostic.technical());
                assertTrue(diagnostic.technical().contains("capacity 1"), diagnostic.technical());

                guild.open();
                holder.join(2_000L);
                waiter.join(2_000L);
            } finally {
                guild.open();
                holder.join(2_000L);
                waiter.join(2_000L);
            }

            assertFalse(holder.isAlive(), "holder must terminate");
            assertFalse(waiter.isAlive(), "waiter must terminate");
            assertTrue(holderFailure.get() == null, "unexpected holder failure: " + holderFailure.get());
            assertTrue(waiterFailure.get() == null, "unexpected waiter failure: " + waiterFailure.get());
            assertEquals("hold:a", holderResult.get());
            assertEquals("hold:b", waiterResult.get());

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(3, entries.size());
            CalamityLedger.Entry admitted = entryWithCallIndex(entries, 0L);
            CalamityLedger.Entry queued = entryWithCallIndex(entries, 1L);
            CalamityLedger.Entry refusedEntry = entryWithCallIndex(entries, 2L);
            assertEquals(CalamityLedger.Outcome.ADMITTED, admitted.outcome());
            assertEquals(CalamityLedger.Outcome.QUEUED, queued.outcome());
            assertEquals(CalamityLedger.Outcome.REFUSED, refusedEntry.outcome());
            for (CalamityLedger.Entry entry : entries) {
                assertEquals(fixedClock.instant(), entry.timestamp());
                assertEquals(SEED, entry.seed());
                assertEquals(Calamity.FAMINE, entry.calamity());
                assertEquals("Famine Fixture Guild", entry.guild());
                assertEquals(holdSignature, entry.methodSignature());
                assertEquals(1.0, entry.probability());
                assertEquals(1.0, entry.severity());
                assertEquals(1.0, entry.roll());
                assertTrue(entry.detail().contains("capacity 1"), entry.detail());
                assertTrue(entry.detail().contains("wait"), entry.detail());
            }
            assertTrue(admitted.detail().contains("active 1"), admitted.detail());
            assertTrue(refusedEntry.detail().contains("queue full"), refusedEntry.detail());
        }
    }

    @Test
    void refusedRouteMapsToHttp503WithFamineHeaderAndJsonCode() throws Exception {
        configureFamine("1", "0", "0", "1.0");

        try (RealmHandle handle = boot(SEED)) {
            FamineFixtureGuild guild = handle.bean(FamineFixtureGuild.class);
            HttpResponse<String> healthy = get(handle.port(), "/famine");
            assertEquals(200, healthy.statusCode(), "an admitted route still serves normally");
            assertEquals("fed", mapper.readTree(healthy.body()).get("status").asText());

            guild.arm(1);
            AtomicReference<Object> holderResult = new AtomicReference<>();
            AtomicReference<Throwable> holderFailure = new AtomicReference<>();
            Thread holder = new Thread(() -> invoke(() -> guild.hold("held"), holderResult, holderFailure),
                    "famine-http-holder");
            try {
                holder.start();
                assertTrue(guild.awaitEntered(2_000L), "the holder must occupy the only slot");

                HttpResponse<String> response = get(handle.port(), "/famine");
                assertEquals(503, response.statusCode());
                assertEquals("FAMINE", response.headers().firstValue("X-Realm-Calamity").orElse(null));
                assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
                assertTrue(response.headers().firstValue("Content-Type").orElse("")
                        .startsWith("application/json"));
                JsonNode json = mapper.readTree(response.body());
                assertEquals(DiagnosticCodes.CAL_FAMINE, json.get("code").asText());
                assertEquals(FAMINE_MESSAGE, json.get("message").asText());
                assertFalse(response.body().contains("at dev.realmframework"),
                        "no stack traces in client body");
            } finally {
                guild.open();
                holder.join(2_000L);
            }
            assertTrue(holderFailure.get() == null, "unexpected holder failure: " + holderFailure.get());
            assertEquals("hold:held", holderResult.get());

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(3, entries.size(), "healthy ADMITTED + holder ADMITTED + route REFUSED");
            assertEquals(CalamityLedger.Outcome.REFUSED, entries.get(entries.size() - 1).outcome());
            assertEquals("Famine Fixture Guild", entries.get(entries.size() - 1).guild());
        }
    }

    @Test
    void throwingGuildMethodStillReleasesTheFamineSlot() {
        configureFamine("1", "0", "0", "1.0");

        try (RealmHandle handle = boot(SEED)) {
            FamineFixtureGuild guild = handle.bean(FamineFixtureGuild.class);
            for (int i = 0; i < 3; i++) {
                IllegalStateException failure = assertThrows(IllegalStateException.class,
                        () -> guild.explode("x"));
                assertEquals("business failure: x", failure.getMessage());
            }
            // If a slot leaked, this call would be refused with FamineException.
            assertEquals("work:ok", guild.work("ok"));

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(4, entries.size());
            for (CalamityLedger.Entry entry : entries) {
                assertEquals(Calamity.FAMINE, entry.calamity());
                assertEquals(CalamityLedger.Outcome.ADMITTED, entry.outcome());
            }
        }
    }

    @Test
    void globalKillSwitchSuppressesFamine() throws Exception {
        System.setProperty(CalamitySettings.ENABLED_PROPERTY, "false");
        configureFamine("1", "0", "0", "1.0");

        try (RealmHandle handle = boot(SEED)) {
            FamineFixtureGuild guild = handle.bean(FamineFixtureGuild.class);
            assertNotEquals(FamineFixtureGuild.class, guild.getClass(), "still proxied");
            guild.arm(1);
            AtomicReference<Object> holderResult = new AtomicReference<>();
            AtomicReference<Throwable> holderFailure = new AtomicReference<>();
            Thread holder = new Thread(() -> invoke(() -> guild.hold("a"), holderResult, holderFailure),
                    "famine-killswitch-holder");
            try {
                holder.start();
                assertTrue(guild.awaitEntered(2_000L), "holder enters the covered method");
                assertEquals("work:b", guild.work("b"),
                        "kill switch must disable Famine admission control");
                assertEquals("work:c", guild.work("c"));
            } finally {
                guild.open();
                holder.join(2_000L);
            }
            assertTrue(holderFailure.get() == null, "unexpected holder failure: " + holderFailure.get());
            assertEquals("hold:a", holderResult.get());
            assertEquals(0, handle.ledger().count());
            assertTrue(handle.ledger().entries().isEmpty());
        }
    }

    @Test
    void severityZeroDisablesFamine() throws Exception {
        configureFamine("1", "0", "0", "0.0");

        try (RealmHandle handle = boot(SEED)) {
            FamineFixtureGuild guild = handle.bean(FamineFixtureGuild.class);
            guild.arm(2);
            AtomicReference<Object> first = new AtomicReference<>();
            AtomicReference<Object> second = new AtomicReference<>();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread one = new Thread(() -> invoke(() -> guild.hold("a"), first, failure), "famine-zero-1");
            Thread two = new Thread(() -> invoke(() -> guild.hold("b"), second, failure), "famine-zero-2");
            try {
                one.start();
                two.start();
                assertTrue(guild.awaitEntered(2_000L),
                        "severity 0.0 must disable admission control so both callers enter");
            } finally {
                guild.open();
                one.join(2_000L);
                two.join(2_000L);
            }
            assertTrue(failure.get() == null, "unexpected failure: " + failure.get());
            assertEquals("hold:a", first.get());
            assertEquals("hold:b", second.get());
            assertEquals(0, handle.ledger().count());
        }
    }

    @Test
    void severityShrinksFamineCapacity() throws Exception {
        // Base capacity 4 with severity 0.5 -> max(1, round(4 - 0.5 * 3)) = 3.
        configureFamine("4", "0", "0", "0.5");

        try (RealmHandle handle = boot(SEED)) {
            FamineFixtureGuild guild = handle.bean(FamineFixtureGuild.class);
            guild.arm(3);
            List<Thread> holders = new ArrayList<>();
            List<AtomicReference<Object>> results = new ArrayList<>();
            List<AtomicReference<Throwable>> failures = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                String value = "h" + i;
                AtomicReference<Object> result = new AtomicReference<>();
                AtomicReference<Throwable> failure = new AtomicReference<>();
                results.add(result);
                failures.add(failure);
                Thread thread = new Thread(() -> invoke(() -> guild.hold(value), result, failure),
                        "famine-shrink-" + i);
                holders.add(thread);
            }
            try {
                holders.forEach(Thread::start);
                assertTrue(guild.awaitEntered(2_000L),
                        "three callers must fit the severity-shrunk capacity of 3");

                FamineException refused = assertThrows(FamineException.class,
                        () -> guild.hold("overflow"));
                assertTrue(refused.diagnostic().technical().contains("capacity 3"),
                        refused.diagnostic().technical());
            } finally {
                guild.open();
                for (Thread holder : holders) {
                    holder.join(2_000L);
                }
            }
            for (int i = 0; i < holders.size(); i++) {
                assertFalse(holders.get(i).isAlive(), "holder " + i + " must terminate");
                assertTrue(failures.get(i).get() == null,
                        "unexpected failure: " + failures.get(i).get());
                assertEquals("hold:h" + i, results.get(i).get());
            }
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(4, entries.size());
            assertEquals(3, entries.stream()
                    .filter(entry -> entry.outcome() == CalamityLedger.Outcome.ADMITTED).count());
            assertEquals(1, entries.stream()
                    .filter(entry -> entry.outcome() == CalamityLedger.Outcome.REFUSED).count());
        }

        // Base capacity 4 with severity 1.0 shrinks to 1.
        configureFamine("4", "0", "0", "1.0");
        try (RealmHandle handle = boot(SEED)) {
            FamineFixtureGuild guild = handle.bean(FamineFixtureGuild.class);
            guild.arm(1);
            AtomicReference<Object> holderResult = new AtomicReference<>();
            AtomicReference<Throwable> holderFailure = new AtomicReference<>();
            Thread holder = new Thread(() -> invoke(() -> guild.hold("a"), holderResult, holderFailure),
                    "famine-shrink-one");
            try {
                holder.start();
                assertTrue(guild.awaitEntered(2_000L));
                FamineException refused = assertThrows(FamineException.class,
                        () -> guild.work("b"));
                assertTrue(refused.diagnostic().technical().contains("capacity 1"),
                        refused.diagnostic().technical());
            } finally {
                guild.open();
                holder.join(2_000L);
            }
            assertTrue(holderFailure.get() == null, "unexpected holder failure: " + holderFailure.get());
            assertEquals("hold:a", holderResult.get());
        }
    }

    @Test
    void famineIsOutermostInMultiCalamityChainWithDragon() throws Exception {
        // Phase A: admitted calls can throw the dragon and still release the Famine slot.
        configureFamine("1", "0", "0", "1.0");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = boot(SEED)) {
            FamineDualGuild guild = handle.bean(FamineDualGuild.class);
            assertThrows(DragonAttackException.class, () -> guild.work("a"));
            assertThrows(DragonAttackException.class, () -> guild.work("b"));

            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(4, entries.size());
            assertEquals(List.of(Calamity.FAMINE, Calamity.DRAGON_ATTACK,
                            Calamity.FAMINE, Calamity.DRAGON_ATTACK),
                    entries.stream().map(CalamityLedger.Entry::calamity).toList());
            assertEquals(List.of(CalamityLedger.Outcome.ADMITTED, CalamityLedger.Outcome.TRIGGERED,
                            CalamityLedger.Outcome.ADMITTED, CalamityLedger.Outcome.TRIGGERED),
                    entries.stream().map(CalamityLedger.Entry::outcome).toList());
            assertEquals(0L, entries.get(0).callIndex());
            assertEquals(1L, entries.get(2).callIndex());
            assertEquals(0L, entries.get(1).callIndex());
            assertEquals(1L, entries.get(3).callIndex());
        }

        // Phase B: a refused call never reaches the dragon, and the slot is released afterwards.
        configureFamine("1", "0", "0", "1.0");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = boot(SEED)) {
            FamineDualGuild guild = handle.bean(FamineDualGuild.class);
            guild.arm(1);
            AtomicReference<Object> holderResult = new AtomicReference<>();
            AtomicReference<Throwable> holderFailure = new AtomicReference<>();
            Thread holder = new Thread(() -> invoke(() -> guild.hold("a"), holderResult, holderFailure),
                    "famine-dual-holder");
            try {
                holder.start();
                assertTrue(guild.awaitEntered(2_000L));
                assertThrows(FamineException.class, () -> guild.work("refused"));

                List<CalamityLedger.Entry> beforeRelease = handle.ledger().entries();
                List<CalamityLedger.Entry> dragonEntries = entriesFor(beforeRelease,
                        Calamity.DRAGON_ATTACK);
                assertEquals(1, dragonEntries.size(),
                        "a refused call must not reach the dragon link");
                assertEquals(0L, dragonEntries.get(0).callIndex());
                List<CalamityLedger.Entry> famineEntries = entriesFor(beforeRelease, Calamity.FAMINE);
                assertEquals(2, famineEntries.size());
                assertEquals(CalamityLedger.Outcome.ADMITTED, famineEntries.get(0).outcome());
                assertEquals(CalamityLedger.Outcome.REFUSED, famineEntries.get(1).outcome());
            } finally {
                guild.open();
                holder.join(2_000L);
            }
            assertTrue(holderFailure.get() == null, "unexpected holder failure: " + holderFailure.get());
            assertEquals("hold:a", holderResult.get());

            assertEquals("dual:c", guild.work("c"));
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(2, entriesFor(entries, Calamity.DRAGON_ATTACK).size());
            assertEquals(3, entriesFor(entries, Calamity.FAMINE).size());
            assertEquals(CalamityLedger.Outcome.ADMITTED,
                    entriesFor(entries, Calamity.FAMINE).get(2).outcome());
        }
    }

    @Test
    void invalidFamineSettingsFailBootWithCfg006() {
        assertBootFailure(CalamitySettings.FAMINE_CAPACITY_PROPERTY, "0",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.FAMINE_CAPACITY_PROPERTY, "many",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.FAMINE_QUEUE_PROPERTY, "-1",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY, "-5",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY, "soon",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
        assertBootFailure(CalamitySettings.severityProperty(Calamity.FAMINE), "1.5",
                DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    @FunctionalInterface
    private interface ThrowingCall {
        Object call() throws Throwable;
    }

    private static void invoke(ThrowingCall call, AtomicReference<Object> result,
                               AtomicReference<Throwable> failure) {
        try {
            result.set(call.call());
        } catch (Throwable t) {
            failure.set(t);
        }
    }

    private static void configureFamine(String capacity, String queue, String waitMillis,
                                        String severity) {
        System.setProperty(CalamitySettings.FAMINE_CAPACITY_PROPERTY, capacity);
        System.setProperty(CalamitySettings.FAMINE_QUEUE_PROPERTY, queue);
        System.setProperty(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY, waitMillis);
        System.setProperty(CalamitySettings.severityProperty(Calamity.FAMINE), severity);
    }

    private static void awaitWaiting(Thread thread, String message) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (System.nanoTime() < deadline) {
            Thread.State state = thread.getState();
            if (state == Thread.State.TIMED_WAITING || state == Thread.State.WAITING) {
                return;
            }
            Thread.sleep(2L);
        }
        throw new AssertionError(message + " (state was " + thread.getState() + ")");
    }

    private static CalamityLedger.Entry entryWithCallIndex(List<CalamityLedger.Entry> entries,
                                                           long callIndex) {
        return entries.stream()
                .filter(entry -> entry.callIndex() == callIndex)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no Famine entry with call index " + callIndex));
    }

    private static List<CalamityLedger.Entry> entriesFor(List<CalamityLedger.Entry> entries,
                                                         Calamity calamity) {
        return entries.stream().filter(entry -> entry.calamity() == calamity).toList();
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
                .establish(FamineKingdom.class);
    }

    private static RealmHandle boot(long seed, Clock clock) {
        return Realm.builder()
                .seed(seed)
                .port(0)
                .banner(Banner.OFF)
                .profiles()
                .clock(clock)
                .establish(FamineKingdom.class);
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
        keys.add(CalamitySettings.FAMINE_CAPACITY_PROPERTY);
        keys.add(CalamitySettings.FAMINE_QUEUE_PROPERTY);
        keys.add(CalamitySettings.FAMINE_WAIT_MILLIS_PROPERTY);
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }
}
