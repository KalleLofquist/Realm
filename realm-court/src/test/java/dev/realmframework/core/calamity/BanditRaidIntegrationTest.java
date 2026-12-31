package dev.realmframework.core.calamity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.calamities.BanditRaid;
import dev.realmframework.calamities.CalamityRoll;
import dev.realmframework.calamities.CalamitySettings;
import dev.realmframework.calamities.DragonAttack;
import dev.realmframework.core.BanditRaidException;
import dev.realmframework.core.Banner;
import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.m4bandit.basic.BanditBasicKingdom;
import dev.realmframework.fixtures.m4bandit.basic.BanditConsumerGuild;
import dev.realmframework.fixtures.m4bandit.basic.BanditDependencyGuild;
import dev.realmframework.fixtures.m4bandit.combo.BanditComboDependencyGuild;
import dev.realmframework.fixtures.m4bandit.combo.BanditComboGuild;
import dev.realmframework.fixtures.m4bandit.combo.BanditComboKingdom;
import dev.realmframework.fixtures.m4bandit.contract.BanditContract;
import dev.realmframework.fixtures.m4bandit.contract.BanditContractConsumerGuild;
import dev.realmframework.fixtures.m4bandit.contract.BanditContractDependencyGuild;
import dev.realmframework.fixtures.m4bandit.contract.BanditContractKingdom;
import dev.realmframework.fixtures.m4bandit.finaldep.BanditFinalConsumerGuild;
import dev.realmframework.fixtures.m4bandit.finaldep.BanditFinalDependencyGuild;
import dev.realmframework.fixtures.m4bandit.finaldep.BanditFinalKingdom;
import dev.realmframework.fixtures.m4bandit.nested.BanditNestedAGuild;
import dev.realmframework.fixtures.m4bandit.nested.BanditNestedBGuild;
import dev.realmframework.fixtures.m4bandit.nested.BanditNestedCGuild;
import dev.realmframework.fixtures.m4bandit.nested.BanditNestedDGuild;
import dev.realmframework.fixtures.m4bandit.nested.BanditNestedKingdom;
import dev.realmframework.fixtures.m4bandit.override.BanditMethodOnlyGuild;
import dev.realmframework.fixtures.m4bandit.override.BanditOverrideDependencyGuild;
import dev.realmframework.fixtures.m4bandit.override.BanditOverrideGuild;
import dev.realmframework.fixtures.m4bandit.override.BanditOverrideKingdom;
import dev.realmframework.fixtures.m4bandit.prototype.BanditPrototypeConsumerGuild;
import dev.realmframework.fixtures.m4bandit.prototype.BanditPrototypeDependencyGuild;
import dev.realmframework.fixtures.m4bandit.prototype.BanditPrototypeKingdom;
import dev.realmframework.fixtures.m4bandit.two.BanditLeftGuild;
import dev.realmframework.fixtures.m4bandit.two.BanditOtherConsumerGuild;
import dev.realmframework.fixtures.m4bandit.two.BanditRightGuild;
import dev.realmframework.fixtures.m4bandit.two.BanditTwoConsumerGuild;
import dev.realmframework.fixtures.m4bandit.two.BanditTwoKingdom;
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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BanditRaidIntegrationTest {

    private static final long SEED = 42L;
    private static final String BANDIT_MESSAGE =
            "Bandits have cut the road between Bandit Consumer Guild and Bandit Dependency Guild; "
                    + "the request could not pass.";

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
    void banditRaidCutsEdgeThrowsAndMapsToHttp503WithHeaderAndJsonCode() throws Exception {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");
        Clock fixedClock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

        try (RealmHandle handle = boot(SEED, fixedClock, BanditBasicKingdom.class)) {
            BanditConsumerGuild consumer = handle.bean(BanditConsumerGuild.class);
            BanditDependencyGuild dependency = handle.bean(BanditDependencyGuild.class);
            assertNotEquals(BanditConsumerGuild.class, consumer.getClass(), "consumer is proxied");
            assertNotEquals(BanditDependencyGuild.class, dependency.getClass(),
                    "bandit-edge dependency is proxied even without @UnderSiege");

            BanditRaidException failure = assertThrows(BanditRaidException.class,
                    () -> consumer.fetch("king"));
            RealmDiagnostic diagnostic = failure.diagnostic();
            assertEquals(DiagnosticCodes.CAL_BANDIT_RAID, diagnostic.code());
            assertEquals(Severity.WARN, diagnostic.severity());
            assertTrue(diagnostic.medieval().contains("Bandit Consumer Guild"), diagnostic.medieval());
            assertTrue(diagnostic.medieval().contains("Bandit Dependency Guild"), diagnostic.medieval());
            assertTrue(diagnostic.remedy().contains("realm.calamities.bandit-raid.probability"),
                    diagnostic.remedy());
            assertTrue(diagnostic.remedy().contains("realm.calamities.bandit-raid.severity"),
                    diagnostic.remedy());
            assertTrue(diagnostic.remedy().contains("road between Guilds was cut"),
                    diagnostic.remedy());

            Method fetch = BanditConsumerGuild.class.getMethod("fetch", String.class);
            Method work = BanditDependencyGuild.class.getMethod("work", String.class);
            String fetchSignature = DragonAttack.signatureOf(fetch);
            String workSignature = DragonAttack.signatureOf(work);
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(2, entries.size());
            for (CalamityLedger.Entry entry : entries) {
                assertEquals(fixedClock.instant(), entry.timestamp());
                assertEquals(SEED, entry.seed());
                assertEquals(Calamity.BANDIT_RAID, entry.calamity());
                assertEquals(1.0, entry.probability());
                assertEquals(1.0, entry.severity());
                assertEquals(CalamityLedger.Outcome.EDGE_CUT, entry.outcome());
                assertTrue(entry.detail().contains("Bandit Consumer Guild -> Bandit Dependency Guild"),
                        entry.detail());
            }
            CalamityLedger.Entry outgoing = entries.get(0);
            assertEquals("Bandit Consumer Guild", outgoing.guild());
            assertEquals(fetchSignature, outgoing.methodSignature());
            assertEquals(0L, outgoing.callIndex());
            assertEquals(CalamityRoll.roll(SEED, Calamity.BANDIT_RAID, fetchSignature, 0L),
                    outgoing.roll());
            CalamityLedger.Entry incoming = entries.get(1);
            assertEquals("Bandit Dependency Guild", incoming.guild());
            assertEquals(workSignature, incoming.methodSignature());
            assertEquals(0L, incoming.callIndex());
            assertEquals(outgoing.roll(), incoming.roll());

            // Direct call to the dependency succeeds with no active cut edge.
            assertEquals("dep:direct", dependency.work("direct"));
            assertEquals("pong", dependency.ping());

            // HTTP route on the consumer maps to 503 + X-Realm-Calamity: BANDIT_RAID + REALM-CAL-006.
            HttpResponse<String> response = get(handle.port(), "/bandit");
            assertEquals(503, response.statusCode());
            assertEquals("BANDIT_RAID",
                    response.headers().firstValue("X-Realm-Calamity").orElse(null));
            assertEquals("42", response.headers().firstValue("X-Realm-Seed").orElse(null));
            assertTrue(response.headers().firstValue("Content-Type").orElse("")
                    .startsWith("application/json"));
            JsonNode json = mapper.readTree(response.body());
            assertEquals(DiagnosticCodes.CAL_BANDIT_RAID, json.get("code").asText());
            assertEquals(BANDIT_MESSAGE, json.get("message").asText());
            assertFalse(response.body().contains("at dev.realmframework"),
                    "no stack traces in client body");
            assertEquals(4, handle.ledger().count(), "two entries for fetch, two for the route");
            assertEquals(0, entriesFor(handle, "Bandit Dependency Guild").stream()
                    .filter(entry -> entry.methodSignature().equals(
                            signatureOf(BanditDependencyGuild.class, "ping")))
                    .count(), "direct ping must produce no bandit ledger entry");
        }
    }

    @Test
    void probabilityZeroNeverCutsAndDirectCallsAlwaysSucceed() {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "0.0");

        try (RealmHandle handle = boot(SEED, BanditBasicKingdom.class)) {
            BanditConsumerGuild consumer = handle.bean(BanditConsumerGuild.class);
            BanditDependencyGuild dependency = handle.bean(BanditDependencyGuild.class);
            for (int i = 0; i < 5; i++) {
                assertEquals("consumer->dep:v" + i, consumer.fetch("v" + i));
            }
            assertEquals("dep:direct", dependency.work("direct"));
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(5, entries.size());
            for (CalamityLedger.Entry entry : entries) {
                assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entry.outcome());
                assertEquals("Bandit Consumer Guild", entry.guild());
                assertEquals(0.0, entry.probability());
            }
        }

        // With probability 1.0 a direct dependency call still succeeds.
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = boot(SEED, BanditBasicKingdom.class)) {
            BanditDependencyGuild dependency = handle.bean(BanditDependencyGuild.class);
            BanditConsumerGuild consumer = handle.bean(BanditConsumerGuild.class);
            assertEquals("dep:direct", dependency.work("direct"));
            assertThrows(BanditRaidException.class, () -> consumer.fetch("x"));
            assertEquals("dep:after", dependency.work("after"),
                    "a failed cut call must not leak context to later direct calls");
        }
    }

    @Test
    void twoDependencySelectionIsDeterministicPerSignatureAndOnlySelectedEdgeIsCut() throws Exception {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED, BanditTwoKingdom.class)) {
            BanditTwoConsumerGuild consumer = handle.bean(BanditTwoConsumerGuild.class);
            BanditLeftGuild left = handle.bean(BanditLeftGuild.class);
            BanditRightGuild right = handle.bean(BanditRightGuild.class);
            BanditOtherConsumerGuild other = handle.bean(BanditOtherConsumerGuild.class);

            Method callLeft = BanditTwoConsumerGuild.class.getMethod("callLeft", String.class);
            Method callRight = BanditTwoConsumerGuild.class.getMethod("callRight", String.class);
            String leftSignature = DragonAttack.signatureOf(callLeft);
            String rightSignature = DragonAttack.signatureOf(callRight);
            List<Class<?>> dependencies = List.of(BanditLeftGuild.class, BanditRightGuild.class);

            Set<Class<?>> selectedLeftOverCalls = new java.util.LinkedHashSet<>();
            Set<Class<?>> selectedRightOverCalls = new java.util.LinkedHashSet<>();
            for (int i = 0; i < 16; i++) {
                Class<?> expectedLeft = BanditRaid.selectDependency(
                        SEED, leftSignature, i, dependencies);
                selectedLeftOverCalls.add(expectedLeft);
                String leftArg = "v" + i;
                if (expectedLeft == BanditLeftGuild.class) {
                    assertThrows(BanditRaidException.class,
                            () -> consumer.callLeft(leftArg),
                            "callLeft #" + i + " should cut the selected Left edge");
                } else {
                    assertEquals("consumer->left:v" + i, consumer.callLeft(leftArg),
                            "callLeft #" + i + " saw a cut to Right, so Left succeeds");
                }
                // The other consumer of Left is unaffected by the consumer's cut edge.
                assertEquals("other->left:o" + i, other.useLeft("o" + i));

                Class<?> expectedRight = BanditRaid.selectDependency(
                        SEED, rightSignature, i, dependencies);
                selectedRightOverCalls.add(expectedRight);
                String rightArg = "v" + i;
                if (expectedRight == BanditRightGuild.class) {
                    assertThrows(BanditRaidException.class,
                            () -> consumer.callRight(rightArg),
                            "callRight #" + i + " should cut the selected Right edge");
                } else {
                    assertEquals("consumer->right:v" + i, consumer.callRight(rightArg),
                            "callRight #" + i + " saw a cut to Left, so Right succeeds");
                }
            }
            assertEquals(Set.of(BanditLeftGuild.class, BanditRightGuild.class),
                    selectedLeftOverCalls, "over the calls both edges are selected deterministically");
            assertTrue(selectedRightOverCalls.contains(BanditRightGuild.class),
                    "Right must be selected at least once");
            assertTrue(selectedRightOverCalls.contains(BanditLeftGuild.class),
                    "Left must be selected at least once");

            // Direct calls to both dependencies still succeed with no active cut.
            assertEquals("left:direct", left.work("direct"));
            assertEquals("right:direct", right.work("direct"));

            List<CalamityLedger.Entry> outgoing = handle.ledger().entries().stream()
                    .filter(entry -> entry.guild().equals("Bandit Two Consumer Guild")).toList();
            assertEquals(32, outgoing.size(), "16 callLeft + 16 callRight decisions");
            for (CalamityLedger.Entry entry : outgoing) {
                assertEquals(CalamityLedger.Outcome.EDGE_CUT, entry.outcome());
                boolean expectsLeft = entry.methodSignature().equals(leftSignature);
                Class<?> expected = BanditRaid.selectDependency(SEED, entry.methodSignature(),
                        entry.callIndex(), dependencies);
                String expectedDisplay = expected == BanditLeftGuild.class
                        ? "Bandit Left Guild" : "Bandit Right Guild";
                assertTrue(entry.detail().contains(
                                "Bandit Two Consumer Guild -> " + expectedDisplay),
                        entry.detail());
                assertEquals(expectsLeft, entry.methodSignature().equals(leftSignature));
            }
        }
    }

    @Test
    void selectedEdgeThatIsNeverCalledDoesNotFailTheConsumer() throws Exception {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED, BanditTwoKingdom.class)) {
            BanditTwoConsumerGuild consumer = handle.bean(BanditTwoConsumerGuild.class);
            BanditLeftGuild left = handle.bean(BanditLeftGuild.class);
            BanditRightGuild right = handle.bean(BanditRightGuild.class);
            Method callNone = BanditTwoConsumerGuild.class.getMethod("callNone", String.class);
            String signature = DragonAttack.signatureOf(callNone);
            Class<?> selected = BanditRaid.selectDependency(SEED, signature, 0L,
                    List.of(BanditLeftGuild.class, BanditRightGuild.class));
            String selectedDisplay = selected == BanditLeftGuild.class
                    ? "Bandit Left Guild" : "Bandit Right Guild";

            assertEquals("none:v", consumer.callNone("v"));
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(1, entries.size(), "no incoming failure because the cut edge was uncalled");
            CalamityLedger.Entry entry = entries.get(0);
            assertEquals(CalamityLedger.Outcome.EDGE_CUT, entry.outcome());
            assertEquals("Bandit Two Consumer Guild", entry.guild());
            assertTrue(entry.detail().contains(
                    "Bandit Two Consumer Guild -> " + selectedDisplay), entry.detail());
            assertEquals("left:after", left.work("after"));
            assertEquals("right:after", right.work("after"));
        }
    }

    @Test
    void nestedBanditConsumersCleanUpTheContextStackAfterFailures() throws Exception {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED, BanditNestedKingdom.class)) {
            BanditNestedAGuild a = handle.bean(BanditNestedAGuild.class);
            BanditNestedBGuild b = handle.bean(BanditNestedBGuild.class);
            BanditNestedCGuild c = handle.bean(BanditNestedCGuild.class);
            BanditNestedDGuild d = handle.bean(BanditNestedDGuild.class);
            Method callB = BanditNestedAGuild.class.getMethod("callB", String.class);
            String signature = DragonAttack.signatureOf(callB);
            List<Class<?>> aDependencies = List.of(BanditNestedBGuild.class, BanditNestedDGuild.class);

            for (int i = 0; i < 12; i++) {
                Class<?> selectedByA = BanditRaid.selectDependency(SEED, signature, i, aDependencies);
                String nestedArg = "v" + i;
                assertThrows(BanditRaidException.class, () -> a.callB(nestedArg),
                        "nested cut must fail at call #" + i);
                // After every failure, the stack is clean: direct dependency calls succeed.
                assertEquals("c:direct" + i, c.work("direct" + i));
                assertEquals("d:direct" + i, d.work("direct" + i));
                if (selectedByA == BanditNestedDGuild.class) {
                    // A cut A->D but called B, so B's own bandit outgoing cut B->C and failed at C.
                    assertTrue(handle.ledger().entries().stream()
                                    .anyMatch(entry -> entry.guild().equals("Bandit Nested B Guild")
                                            && entry.outcome() == CalamityLedger.Outcome.EDGE_CUT),
                            "expected B's outgoing cut to be recorded when A selected D");
                }
            }

            // Direct call to B triggers B's own outgoing edge to C, then cleans up.
            assertThrows(BanditRaidException.class, () -> b.run("x"));
            assertEquals("c:after", c.work("after"));
            assertEquals("d:after", d.work("after"));

            // Calling a non-dependency method on A cuts an uncalled edge and succeeds.
            assertEquals("A-none:y", a.callNone("y"));
            assertEquals("c:final", c.work("final"));
            assertEquals("d:final", d.work("final"));
        }
    }

    @Test
    void methodLevelUnderSiegeOverridesClassLevelAndMethodOnlyDeclarationsWork() {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.PLAGUE_PROBABILITY_PROPERTY, "0.0");

        try (RealmHandle handle = boot(SEED, BanditOverrideKingdom.class)) {
            BanditOverrideGuild override = handle.bean(BanditOverrideGuild.class);
            BanditOverrideDependencyGuild dependency = handle.bean(BanditOverrideDependencyGuild.class);
            assertThrows(BanditRaidException.class, () -> override.covered("x"));
            assertEquals("plague->dep:y", override.plagueOnly("y"),
                    "method-level PLAGUE hides the class-level BANDIT_RAID");

            BanditMethodOnlyGuild methodOnly = handle.bean(BanditMethodOnlyGuild.class);
            assertThrows(BanditRaidException.class, () -> methodOnly.fetch("x"));
            assertEquals("open->dep:z", methodOnly.open("z"),
                    "an unannotated method is not covered even if another method declares BANDIT_RAID");
            assertEquals("dep:direct", dependency.work("direct"));

            List<CalamityLedger.Entry> banditEntries = entriesForCalamity(handle,
                    Calamity.BANDIT_RAID);
            assertTrue(banditEntries.stream().allMatch(entry ->
                    entry.methodSignature().equals(signatureOf(BanditOverrideGuild.class, "covered",
                            String.class))
                            || entry.methodSignature().equals(signatureOf(
                            BanditMethodOnlyGuild.class, "fetch", String.class))
                            || entry.guild().equals("Bandit Override Dependency Guild")),
                    "only covered methods produce bandit entries");
            assertTrue(banditEntries.stream().noneMatch(entry ->
                    entry.methodSignature().equals(signatureOf(BanditOverrideGuild.class,
                            "plagueOnly", String.class))
                            || entry.methodSignature().equals(signatureOf(BanditMethodOnlyGuild.class,
                            "open", String.class))), "uncovered methods must produce no bandit entries");
        }
    }

    @Test
    void multipleCalamitiesKeepDragonBeforeBanditOutgoingInFixedChainOrder() {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED, BanditComboKingdom.class)) {
            BanditComboGuild guild = handle.bean(BanditComboGuild.class);
            assertThrows(DragonAttackException.class, () -> guild.work("x"));
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(1, entries.size(), "the dragon throws before Bandit outgoing runs");
            assertEquals(Calamity.DRAGON_ATTACK, entries.get(0).calamity());
            assertEquals(CalamityLedger.Outcome.TRIGGERED, entries.get(0).outcome());
            assertEquals("dep:direct", handle.bean(BanditComboDependencyGuild.class).work("direct"));
        }

        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        try (RealmHandle handle = boot(SEED, BanditComboKingdom.class)) {
            BanditComboGuild guild = handle.bean(BanditComboGuild.class);
            assertThrows(BanditRaidException.class, () -> guild.work("x"));
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(3, entries.size());
            assertEquals(Calamity.DRAGON_ATTACK, entries.get(0).calamity());
            assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entries.get(0).outcome());
            assertEquals(Calamity.BANDIT_RAID, entries.get(1).calamity());
            assertEquals(CalamityLedger.Outcome.EDGE_CUT, entries.get(1).outcome());
            assertEquals("Bandit Combo Guild", entries.get(1).guild());
            assertEquals(Calamity.BANDIT_RAID, entries.get(2).calamity());
            assertEquals(CalamityLedger.Outcome.EDGE_CUT, entries.get(2).outcome());
            assertEquals("Bandit Combo Dependency Guild", entries.get(2).guild());
        }
    }

    @Test
    void unproxyableFinalDependencyWarnsOnceAndStartupContinuesWithUnwrappedCalls() {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED, BanditFinalKingdom.class)) {
            RealmDiagnostic sealed = handle.diagnostics().recorded().stream()
                    .filter(diagnostic -> diagnostic.code().equals(DiagnosticCodes.CAL_SEALED_GUILD))
                    .findFirst().orElse(null);
            assertTrue(sealed != null, "final bandit dependency must emit REALM-CAL-001");
            assertEquals(Severity.WARN, sealed.severity());
            assertTrue(sealed.technical().contains("final"), sealed.technical());

            BanditFinalDependencyGuild dependency = handle.bean(BanditFinalDependencyGuild.class);
            BanditFinalConsumerGuild consumer = handle.bean(BanditFinalConsumerGuild.class);
            assertEquals(BanditFinalDependencyGuild.class, dependency.getClass(),
                    "the final dependency stays unwrapped");
            assertEquals("consumer->final-dep:x", consumer.fetch("x"),
                    "an unwrapped dependency cannot be cut, so the call succeeds");
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(1, entries.size(), "outgoing cut was marked but no incoming guard existed");
            assertEquals("Bandit Final Consumer Guild", entries.get(0).guild());
            assertEquals(CalamityLedger.Outcome.EDGE_CUT, entries.get(0).outcome());
            assertEquals("final-dep:direct", dependency.work("direct"));
        }
    }

    @Test
    void prototypeConsumerAndDependencyGetFreshInstancesAndChainsPerLookup() {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED, BanditPrototypeKingdom.class)) {
            BanditPrototypeConsumerGuild first = handle.bean(BanditPrototypeConsumerGuild.class);
            BanditPrototypeConsumerGuild second = handle.bean(BanditPrototypeConsumerGuild.class);
            assertNotSame(first, second);
            assertNotEquals(BanditPrototypeConsumerGuild.class, first.getClass());
            assertNotEquals(BanditPrototypeConsumerGuild.class, second.getClass());
            assertNotSame(handle.bean(BanditPrototypeDependencyGuild.class),
                    handle.bean(BanditPrototypeDependencyGuild.class));
            BanditPrototypeDependencyGuild direct = handle.bean(BanditPrototypeDependencyGuild.class);
            assertNotEquals(BanditPrototypeDependencyGuild.class, direct.getClass(),
                    "prototype bandit-edge dependency is proxied fresh per lookup");
            assertEquals("proto-dep:direct", direct.work("direct"));

            assertThrows(BanditRaidException.class, () -> first.fetch("a"));
            assertThrows(BanditRaidException.class, () -> second.fetch("b"));

            List<CalamityLedger.Entry> outgoing = handle.ledger().entries().stream()
                    .filter(entry -> entry.guild().equals("Bandit Prototype Consumer Guild"))
                    .toList();
            assertEquals(2, outgoing.size());
            for (CalamityLedger.Entry entry : outgoing) {
                assertEquals(0L, entry.callIndex(),
                        "fresh prototype chains start their counters at call index 0");
                assertEquals(CalamityLedger.Outcome.EDGE_CUT, entry.outcome());
            }
            List<CalamityLedger.Entry> incoming = handle.ledger().entries().stream()
                    .filter(entry -> entry.guild().equals("Bandit Prototype Dependency Guild"))
                    .toList();
            assertEquals(2, incoming.size());
            for (CalamityLedger.Entry entry : incoming) {
                assertEquals(0L, entry.callIndex());
                assertEquals(CalamityLedger.Outcome.EDGE_CUT, entry.outcome());
            }
        }
    }

    @Test
    void interfaceDependencyResolvesToConcreteGuildForGraphAndIncomingGuard() {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");

        try (RealmHandle handle = boot(SEED, BanditContractKingdom.class)) {
            Map<Class<?>, Set<Class<?>>> graph =
                    ((RealmRuntime) handle).container().dependencyGraph();
            assertEquals(Set.of(BanditContractDependencyGuild.class),
                    graph.get(BanditContractConsumerGuild.class),
                    "interface dependency resolves to the unique concrete Guild bean type");

            BanditContractConsumerGuild consumer = handle.bean(BanditContractConsumerGuild.class);
            BanditRaidException failure = assertThrows(BanditRaidException.class,
                    () -> consumer.fetch("x"));
            assertTrue(failure.diagnostic().medieval().contains("Bandit Contract Consumer Guild"),
                    failure.diagnostic().medieval());
            assertTrue(failure.diagnostic().medieval().contains("Bandit Contract Dependency Guild"),
                    failure.diagnostic().medieval());
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(2, entries.size());
            assertEquals(CalamityLedger.Outcome.EDGE_CUT, entries.get(0).outcome());
            assertEquals(CalamityLedger.Outcome.EDGE_CUT, entries.get(1).outcome());
            BanditContract direct = handle.bean(BanditContract.class);
            assertEquals("contract-dep:direct", direct.work("direct"));
        }
    }

    @Test
    void globalKillSwitchSuppressesBanditRaidAndSeverityScalesOrDisablesCuts() throws Exception {
        System.setProperty(CalamitySettings.ENABLED_PROPERTY, "false");
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");
        try (RealmHandle handle = boot(SEED, BanditBasicKingdom.class)) {
            BanditConsumerGuild consumer = handle.bean(BanditConsumerGuild.class);
            assertNotEquals(BanditConsumerGuild.class, consumer.getClass(),
                    "besieged consumer is still proxied under the kill switch");
            assertEquals("consumer->dep:x", consumer.fetch("x"));
            assertEquals(0, handle.ledger().count());
        }

        System.setProperty(CalamitySettings.ENABLED_PROPERTY, "true");
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "0.0");
        try (RealmHandle handle = boot(SEED, BanditBasicKingdom.class)) {
            BanditConsumerGuild consumer = handle.bean(BanditConsumerGuild.class);
            for (int i = 0; i < 5; i++) {
                assertEquals("consumer->dep:v" + i, consumer.fetch("v" + i));
            }
            List<CalamityLedger.Entry> entries = handle.ledger().entries();
            assertEquals(5, entries.size());
            for (CalamityLedger.Entry entry : entries) {
                assertEquals(CalamityLedger.Outcome.NOT_TRIGGERED, entry.outcome());
                assertEquals(0.0, entry.severity());
            }
        }

        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.0");
        System.setProperty(CalamitySettings.severityProperty(Calamity.BANDIT_RAID), "0.5");
        try (RealmHandle handle = boot(SEED, BanditBasicKingdom.class)) {
            BanditConsumerGuild consumer = handle.bean(BanditConsumerGuild.class);
            Method fetch = BanditConsumerGuild.class.getMethod("fetch", String.class);
            String signature = DragonAttack.signatureOf(fetch);
            int hits = 0;
            int misses = 0;
            for (int i = 0; i < 100; i++) {
                boolean expectedHit = BanditRaid.fires(SEED, signature, i, 0.5);
                try {
                    assertEquals("consumer->dep:v" + i, consumer.fetch("v" + i));
                    assertFalse(expectedHit, "call #" + i + " must be a miss at effective 0.5");
                    misses++;
                } catch (BanditRaidException e) {
                    assertTrue(expectedHit, "call #" + i + " must not be cut at effective 0.5");
                    hits++;
                }
            }
            assertTrue(hits > 0 && misses > 0, "severity 0.5 must both cut and spare some calls");
            List<CalamityLedger.Entry> outgoing = handle.ledger().entries().stream()
                    .filter(entry -> entry.guild().equals("Bandit Consumer Guild")).toList();
            assertEquals(100, outgoing.size());
            for (CalamityLedger.Entry entry : outgoing) {
                assertEquals(1.0, entry.probability());
                assertEquals(0.5, entry.severity());
                assertEquals(BanditRaid.fires(SEED, signature, entry.callIndex(), 0.5)
                                ? CalamityLedger.Outcome.EDGE_CUT
                                : CalamityLedger.Outcome.NOT_TRIGGERED,
                        entry.outcome());
            }
            assertEquals("dep:after", handle.bean(BanditDependencyGuild.class).work("after"));
        }
    }

    @Test
    void invalidBanditProbabilityFailsBootWithCfg006() {
        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "1.5");
        RealmDispute tooHigh = assertThrows(RealmDispute.class,
                () -> boot(SEED, BanditBasicKingdom.class));
        assertEquals(DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING,
                tooHigh.diagnostic().code());

        System.setProperty(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY, "often");
        RealmDispute unparsable = assertThrows(RealmDispute.class,
                () -> boot(SEED, BanditBasicKingdom.class));
        assertEquals(DiagnosticCodes.CFG_INVALID_CALAMITY_SETTING,
                unparsable.diagnostic().code());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static RealmHandle boot(long seed, Class<?> kingdom) {
        return boot(seed, Clock.systemUTC(), kingdom);
    }

    private static RealmHandle boot(long seed, Clock clock, Class<?> kingdom) {
        return Realm.builder()
                .seed(seed)
                .clock(clock)
                .port(0)
                .banner(Banner.OFF)
                .profiles()
                .establish(kingdom);
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String signatureOf(Class<?> type, String name, Class<?>... parameters) {
        try {
            return DragonAttack.signatureOf(type.getMethod(name, parameters));
        } catch (NoSuchMethodException e) {
            throw new AssertionError(e);
        }
    }

    private static List<CalamityLedger.Entry> entriesFor(RealmHandle handle, String guild) {
        return handle.ledger().entries().stream()
                .filter(entry -> entry.guild().equals(guild)).toList();
    }

    private static List<CalamityLedger.Entry> entriesForCalamity(RealmHandle handle,
                                                                 Calamity calamity) {
        return handle.ledger().entries().stream()
                .filter(entry -> entry.calamity() == calamity).toList();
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
        keys.add(CalamitySettings.BANDIT_RAID_PROBABILITY_PROPERTY);
        keys.add(DragonAttack.PROBABILITY_PROPERTY);
        for (Calamity calamity : Calamity.values()) {
            keys.add(CalamitySettings.severityProperty(calamity));
        }
        return List.copyOf(keys);
    }
}
