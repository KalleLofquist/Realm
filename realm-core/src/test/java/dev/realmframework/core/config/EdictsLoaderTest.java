package dev.realmframework.core.config;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link EdictsLoader}: YAML flattening, scalar normalization, profile merging,
 * environment overrides, profile resolution and all {@code REALM-CFG-003} failure shapes.
 */
class EdictsLoaderTest {

    private static final String BASE_YAML = """
            edicts:
              provider: base
              removed: present
              guards: 12
              levies: 9000000000
              tribute: 2.5
              open: true
              coins:
                - gold
                - silver
              emptyList: []
              nested:
                deep:
                  key: deep-value
              removedInProfile: vanishing
              removedTree:
                alpha: a
                beta: b
            """;

    private static final String DEV_YAML = """
            edicts:
              provider: dev
              removedInProfile: null
              removedTree: null
              devOnly: "dev-only"
              coins:
                - copper
            """;

    private static final String PROD_YAML = """
            edicts:
              provider: prod
              open: false
              prodOnly: "prod-only"
              removedInProfile: restored
            """;

    // ---------------------------------------------------------------- base document

    @Test
    void baseDocumentFlattensNestedMappingsAndNormalizesScalarsWithTextProviders() {
        Edicts edicts = load(Map.of("realm.yml", BASE_YAML), List.of(), Map.of());

        assertEquals(List.of(), edicts.profiles());
        assertEquals(Set.of(
                "edicts.provider",
                "edicts.removed",
                "edicts.guards",
                "edicts.levies",
                "edicts.tribute",
                "edicts.open",
                "edicts.coins",
                "edicts.emptyList",
                "edicts.nested.deep.key",
                "edicts.removedInProfile",
                "edicts.removedTree.alpha",
                "edicts.removedTree.beta"), edicts.keys());

        assertEquals("base", edicts.get("edicts.provider"));
        assertEquals("present", edicts.get("edicts.removed"));
        assertEquals("12", edicts.get("edicts.guards"));
        assertEquals("9000000000", edicts.get("edicts.levies"));
        assertEquals("2.5", edicts.get("edicts.tribute"));
        assertEquals("true", edicts.get("edicts.open"));
        assertEquals(List.of("gold", "silver"), edicts.getList("edicts.coins"));
        assertEquals(List.of(), edicts.getList("edicts.emptyList"));
        assertEquals("deep-value", edicts.get("edicts.nested.deep.key"));

        assertEquals(12, edicts.getInt("edicts.guards"));
        assertEquals(9000000000L, edicts.getLong("edicts.levies"));
        assertEquals(2.5, edicts.getDouble("edicts.tribute"));
        assertTrue(edicts.getBoolean("edicts.open"));

        assertFalse(edicts.has("edicts"), "the parent mapping is not a key");
        assertFalse(edicts.has("edicts.nested"));
        assertFalse(edicts.has("edicts.nested.deep"));
    }

    @Test
    void scalarTypesNormalizeToStringsIncludingListElements() {
        String yaml = """
                values:
                  int: 7
                  negative: -3
                  long: 9000000000
                  double: 2.5
                  boolTrue: true
                  boolFalse: false
                  quotedNumber: "42"
                  list:
                    - 1
                    - 2.5
                    - true
                    - plain
                """;
        Edicts edicts = load(Map.of("realm.yml", yaml), List.of(), Map.of());

        assertEquals("7", edicts.get("values.int"));
        assertEquals("-3", edicts.get("values.negative"));
        assertEquals("9000000000", edicts.get("values.long"));
        assertEquals("2.5", edicts.get("values.double"));
        assertEquals("true", edicts.get("values.boolTrue"));
        assertEquals("false", edicts.get("values.boolFalse"));
        assertEquals("42", edicts.get("values.quotedNumber"));
        assertEquals(List.of("1", "2.5", "true", "plain"), edicts.getList("values.list"));
    }

    @Test
    void nonStringScalarKeysAreConvertedToText() {
        String yaml = """
                flags:
                  1: "one"
                  true: "yes"
                """;
        Edicts edicts = load(Map.of("realm.yml", yaml), List.of(), Map.of());

        assertEquals("one", edicts.get("flags.1"));
        assertEquals("yes", edicts.get("flags.true"));
    }

    @Test
    void emptyNestedMappingsContributeNoKeys() {
        String yaml = """
                edicts:
                  empty: {}
                  kept: "yes"
                """;
        Edicts edicts = load(Map.of("realm.yml", yaml), List.of(), Map.of());

        assertEquals(Set.of("edicts.kept"), edicts.keys());
        assertFalse(edicts.has("edicts.empty"));
    }

    @Test
    void missingBaseResourceYieldsEmptyEdicts() {
        Edicts edicts = load(Map.of(), List.of(), Map.of());

        assertTrue(edicts.keys().isEmpty());
        assertFalse(edicts.has("edicts.provider"));
        assertEquals(List.of(), edicts.profiles());
    }

    @Test
    void emptyAndNullDocumentsAreEmptyOverlays() {
        for (String document : List.of("", "# only a comment\n   \n", "null", "~", "{}\n")) {
            Edicts edicts = load(Map.of("realm.yml", document), List.of(), Map.of());
            assertTrue(edicts.keys().isEmpty(), "document [" + document + "] must be empty");
            assertEquals(List.of(), edicts.profiles());
        }
    }

    // ---------------------------------------------------------------- CFG-003 failure shapes

    @Test
    void missingProfileResourceFailsWithCfg003() {
        RealmDispute dispute = assertCfg003(
                () -> load(Map.of("realm.yml", BASE_YAML), List.of("missing"), Map.of()));

        assertTrue(dispute.diagnostic().technical().contains("realm-missing.yml"),
                dispute.diagnostic().technical());
        assertTrue(dispute.diagnostic().technical().contains("missing"),
                dispute.diagnostic().technical());
    }

    @Test
    void malformedYamlFailsWithCfg003AndPreservesTheCause() {
        RealmDispute baseBroken = assertCfg003(
                () -> load(Map.of("realm.yml", "edicts:\n  broken: [unclosed\n"), List.of(), Map.of()));
        assertTrue(baseBroken.diagnostic().technical().contains("realm.yml"));
        assertNotNull(baseBroken.getCause(), "the YAML parse cause should be preserved");

        RealmDispute profileBroken = assertCfg003(() -> load(
                Map.of("realm.yml", BASE_YAML, "realm-broken.yml", "edicts:\n  broken: [unclosed\n"),
                List.of("broken"), Map.of()));
        assertTrue(profileBroken.diagnostic().technical().contains("realm-broken.yml"),
                profileBroken.diagnostic().technical());
    }

    @Test
    void nonMappingRootFailsWithCfg003() {
        RealmDispute sequenceRoot = assertCfg003(
                () -> load(Map.of("realm.yml", "- one\n- two\n"), List.of(), Map.of()));
        assertTrue(sequenceRoot.diagnostic().technical().contains("realm.yml"));

        RealmDispute scalarRoot = assertCfg003(
                () -> load(Map.of("realm.yml", "just-a-scalar\n"), List.of(), Map.of()));
        assertTrue(scalarRoot.diagnostic().technical().contains("realm.yml"));
    }

    @Test
    void duplicateKeysFailWithCfg003() {
        String yaml = """
                edicts:
                  dup: first
                  dup: second
                """;
        assertCfg003(() -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));
    }

    @Test
    void flattenedKeyCollisionFailsWithCfg003() {
        String yaml = """
                edicts:
                  a.b: one
                  a:
                    b: two
                """;
        RealmDispute dispute = assertCfg003(
                () -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));
        assertTrue(dispute.diagnostic().technical().contains("edicts.a.b"),
                dispute.diagnostic().technical());
    }

    @Test
    void unsupportedListShapesFailWithCfg003() {
        List<String> documents = List.of(
                "edicts:\n  bad:\n    - [one, two]\n",
                "edicts:\n  bad:\n    - key: value\n",
                "edicts:\n  bad:\n    - ~\n");
        for (String yaml : documents) {
            assertCfg003(() -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));
        }
    }

    @Test
    void unsupportedScalarValueTypesFailWithCfg003() {
        String yaml = "edicts:\n  binary: !!binary R0lGODlh\n";
        assertCfg003(() -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));
    }

    @Test
    void blankKeysFailWithCfg003() {
        List<String> documents = List.of(
                "edicts:\n  \" \": blank-key\n",
                "\"\": top-blank\n",
                "edicts:\n  nested:\n    \"\": inner-blank\n");
        for (String yaml : documents) {
            assertCfg003(() -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));
        }
    }

    @Test
    void resourceOpenerFailuresBecomeCfg003() {
        RealmDispute dispute = assertCfg003(() -> EdictsLoader.load(List.of(), Map.of(), name -> {
            throw new IllegalStateException("boom");
        }));
        assertTrue(dispute.diagnostic().technical().contains("realm.yml"),
                dispute.diagnostic().technical());
        assertTrue(dispute.diagnostic().technical().contains("boom"),
                dispute.diagnostic().technical());
        assertNotNull(dispute.getCause());
    }

    // ---------------------------------------------------------------- merging

    @Test
    void profileOverridesBaseAndRemovesNullLeavesAndSubtrees() {
        Edicts dev = load(
                Map.of("realm.yml", BASE_YAML, "realm-dev.yml", DEV_YAML),
                List.of("dev"), Map.of());

        assertEquals(List.of("dev"), dev.profiles());
        assertEquals("dev", dev.get("edicts.provider"));
        assertEquals("dev-only", dev.get("edicts.devOnly"));
        assertEquals(List.of("copper"), dev.getList("edicts.coins"));

        assertFalse(dev.has("edicts.removedInProfile"), "a null leaf removes the key");
        assertFalse(dev.has("edicts.removedTree"), "a null nested map removes the subtree key");
        assertFalse(dev.has("edicts.removedTree.alpha"), "a null nested map removes its children");
        assertFalse(dev.has("edicts.removedTree.beta"));

        assertTrue(dev.has("edicts.removed"), "unrelated base keys survive");
        assertEquals("present", dev.get("edicts.removed"));
        assertTrue(dev.getBoolean("edicts.open"), "untouched base values survive");
        assertEquals(12, dev.getInt("edicts.guards"));
    }

    @Test
    void laterProfilesOverrideEarlierOnesAndCanRestoreRemovedKeys() {
        Map<String, String> resources = Map.of(
                "realm.yml", BASE_YAML,
                "realm-dev.yml", DEV_YAML,
                "realm-prod.yml", PROD_YAML);

        Edicts devThenProd = load(resources, List.of("dev", "prod"), Map.of());
        assertEquals(List.of("dev", "prod"), devThenProd.profiles());
        assertEquals("prod", devThenProd.get("edicts.provider"));
        assertFalse(devThenProd.getBoolean("edicts.open"));
        assertEquals("prod-only", devThenProd.get("edicts.prodOnly"));
        assertEquals("dev-only", devThenProd.get("edicts.devOnly"),
                "a key from an earlier profile survives a later profile");
        assertEquals("restored", devThenProd.get("edicts.removedInProfile"),
                "a later profile can restore a key removed by an earlier one");
        assertEquals(List.of("copper"), devThenProd.getList("edicts.coins"));
        assertFalse(devThenProd.has("edicts.removedTree"));

        Edicts prodThenDev = load(resources, List.of("prod", "dev"), Map.of());
        assertEquals(List.of("prod", "dev"), prodThenDev.profiles());
        assertEquals("dev", prodThenDev.get("edicts.provider"), "the later profile wins");
        assertFalse(prodThenDev.getBoolean("edicts.open"), "prod's value survives when dev omits it");
        assertEquals("prod-only", prodThenDev.get("edicts.prodOnly"));
        assertFalse(prodThenDev.has("edicts.removedInProfile"),
                "dev removes what prod restored");
        assertEquals(List.of("copper"), prodThenDev.getList("edicts.coins"));
    }

    @Test
    void nullLeafInBaseAloneYieldsAbsentKey() {
        String yaml = """
                edicts:
                  vanish: null
                  kept: stay
                """;
        Edicts edicts = load(Map.of("realm.yml", yaml), List.of(), Map.of());

        assertFalse(edicts.has("edicts.vanish"));
        assertEquals(Set.of("edicts.kept"), edicts.keys());
    }

    @Test
    void missingBaseIsAllowedWhenAProfileSuppliesValues() {
        Edicts edicts = load(Map.of("realm-dev.yml", DEV_YAML), List.of("dev"), Map.of());

        assertEquals(List.of("dev"), edicts.profiles());
        assertEquals("dev", edicts.get("edicts.provider"));
        assertEquals("dev-only", edicts.get("edicts.devOnly"));
    }

    @Test
    void emptyProfileResourceIsAnEmptyOverlayThatKeepsBaseValues() {
        Edicts edicts = load(
                Map.of("realm.yml", BASE_YAML, "realm-empty.yml", "# The empty profile.\n   \n"),
                List.of("empty"), Map.of());

        assertEquals(List.of("empty"), edicts.profiles());
        assertEquals("base", edicts.get("edicts.provider"));
        assertTrue(edicts.has("edicts.removedTree.alpha"));
        assertEquals(12, edicts.getInt("edicts.guards"));
    }

    // ---------------------------------------------------------------- environment overrides

    @Test
    void environmentOverridesHaveHighestPrecedenceAndMapToDottedLowercaseKeys() {
        Map<String, String> env = new LinkedHashMap<>();
        env.put("REALM_EDICTS_PROVIDER", "env");
        env.put("REALM_EDICTS_NEW_KEY", "fresh");
        env.put("REALM_EDICTS_NESTED_DEEP_KEY", "from-env");
        env.put("REALM_EDICTS_GUARDS", " 77 ");
        env.put("REALM_", "ignored-prefix-only");
        env.put("OTHER_EDICTS_PROVIDER", "ignored");
        env.put("PATH", "/usr/bin");

        Edicts edicts = load(
                Map.of("realm.yml", BASE_YAML, "realm-dev.yml", DEV_YAML),
                List.of("dev"), env);

        assertEquals("env", edicts.get("edicts.provider"), "env beats the active profile");
        assertEquals("fresh", edicts.get("edicts.new.key"));
        assertEquals("from-env", edicts.get("edicts.nested.deep.key"));
        assertEquals(" 77 ", edicts.get("edicts.guards"), "env values are stored raw");
        assertEquals(77, edicts.getInt("edicts.guards"), "typed parsing trims the raw value");
        assertFalse(edicts.has("other.edicts.provider"));
        assertFalse(edicts.has("path"));
        assertFalse(edicts.has("REALM_"));
    }

    @Test
    void profilesActiveEnvironmentVariableIsReservedAndNotLoadedAsAKey() {
        Edicts edicts = load(
                Map.of("realm.yml", BASE_YAML),
                List.of(),
                Map.of("REALM_PROFILES_ACTIVE", "dev"));

        assertEquals(List.of(), edicts.profiles());
        assertFalse(edicts.has("profiles.active"));
        assertTrue(edicts.keys().stream().noneMatch(key -> key.startsWith("profiles")),
                "REALM_PROFILES_ACTIVE must never become an edict key: " + edicts.keys());
    }

    @Test
    void environmentEntriesWithNullKeysOrValuesAreSkipped() {
        Map<String, String> env = new HashMap<>();
        env.put(null, "ignored");
        env.put("REALM_EDICTS_NULL_VALUE", null);
        env.put("REALM_EDICTS_PROVIDER", "env");

        Edicts edicts = load(Map.of("realm.yml", BASE_YAML), List.of(), env);

        assertEquals("env", edicts.get("edicts.provider"));
        assertFalse(edicts.has("edicts.null.value"));
    }

    // ---------------------------------------------------------------- profile resolution

    @Test
    void propertyProfilesAreSplitTrimmedAndDeduplicated() {
        ClassLoader loader = classLoader(baseResources());

        Edicts edicts = EdictsLoader.load(null, " dev , prod , dev ", null, loader, Map.of());
        assertEquals(List.of("dev", "prod"), edicts.profiles());
        assertEquals("prod", edicts.get("edicts.provider"));

        Edicts blanksSkipped = EdictsLoader.load(null, " , dev , , ", null, loader, Map.of());
        assertEquals(List.of("dev"), blanksSkipped.profiles());

        Edicts onlyCommas = EdictsLoader.load(null, " , , ", null, loader, Map.of());
        assertEquals(List.of(), onlyCommas.profiles());
        assertEquals("base", onlyCommas.get("edicts.provider"));
    }

    @Test
    void explicitProfilesWinOverPropertyAndEnvironment() {
        ClassLoader loader = classLoader(baseResources());

        Edicts explicitEmpty = EdictsLoader.load(
                List.of(), "prod", "dev", loader, Map.of("REALM_PROFILES_ACTIVE", "dev"));
        assertEquals(List.of(), explicitEmpty.profiles(),
                "an explicit empty list means no profiles and must not fall back");
        assertEquals("base", explicitEmpty.get("edicts.provider"));

        Edicts explicitDev = EdictsLoader.load(
                List.of("dev"), "prod", "prod", loader, Map.of("REALM_PROFILES_ACTIVE", "prod"));
        assertEquals(List.of("dev"), explicitDev.profiles());
        assertEquals("dev", explicitDev.get("edicts.provider"));
    }

    @Test
    void explicitProfilesAreDeduplicatedPreservingOrder() {
        ClassLoader loader = classLoader(baseResources());

        Edicts edicts = EdictsLoader.load(
                List.of("prod", "dev", "prod"), null, null, loader, Map.of());

        assertEquals(List.of("prod", "dev"), edicts.profiles());
        assertEquals("dev", edicts.get("edicts.provider"), "the later profile wins");
        assertFalse(edicts.has("edicts.removedInProfile"));
    }

    @Test
    void propertyTakesPrecedenceOverEnvironmentProfiles() {
        ClassLoader loader = classLoader(baseResources());

        Edicts propertyWins = EdictsLoader.load(
                null, "prod", "dev", loader, Map.of("REALM_PROFILES_ACTIVE", "dev"));
        assertEquals(List.of("prod"), propertyWins.profiles());
        assertEquals("prod", propertyWins.get("edicts.provider"));

        Edicts blankPropertyFallsBack = EdictsLoader.load(null, "   ", "dev", loader, Map.of());
        assertEquals(List.of("dev"), blankPropertyFallsBack.profiles());
        assertEquals("dev", blankPropertyFallsBack.get("edicts.provider"));
    }

    @Test
    void environmentMapProfilesAreUsedWhenPropertyAndParameterAreAbsentOrBlank() {
        ClassLoader loader = classLoader(baseResources());

        Edicts fromEnvMap = EdictsLoader.load(
                null, null, null, loader, Map.of("REALM_PROFILES_ACTIVE", " dev ,prod"));
        assertEquals(List.of("dev", "prod"), fromEnvMap.profiles());
        assertEquals("prod", fromEnvMap.get("edicts.provider"));

        Edicts blankParamFallsBackToEnvMap = EdictsLoader.load(
                null, null, "   ", loader, Map.of("REALM_PROFILES_ACTIVE", "prod"));
        assertEquals(List.of("prod"), blankParamFallsBackToEnvMap.profiles());

        Edicts blankEnvMap = EdictsLoader.load(
                null, null, "  ", loader, Map.of("REALM_PROFILES_ACTIVE", "  "));
        assertEquals(List.of(), blankEnvMap.profiles());
        assertEquals("base", blankEnvMap.get("edicts.provider"));

        Edicts noSources = EdictsLoader.load(null, null, null, loader, Map.of());
        assertEquals(List.of(), noSources.profiles());
        assertEquals("base", noSources.get("edicts.provider"));
    }

    @Test
    void invalidProfileNamesFailWithCfg003FromEverySource() {
        ClassLoader loader = classLoader(baseResources());
        List<String> invalidNames = List.of("bad name", "../etc", "a/b", ".", "..", "a b", "dev..east");

        for (String name : invalidNames) {
            RealmDispute viaProperty = assertCfg003(
                    () -> EdictsLoader.load(null, name, null, loader, Map.of()));
            assertTrue(viaProperty.diagnostic().technical().contains(name),
                    "technical should name the bad profile: " + viaProperty.diagnostic().technical());

            RealmDispute viaExplicit = assertCfg003(
                    () -> EdictsLoader.load(List.of(name), null, null, loader, Map.of()));
            assertTrue(viaExplicit.diagnostic().technical().contains(name));

            RealmDispute viaEnv = assertCfg003(
                    () -> EdictsLoader.load(null, null, name, loader, Map.of()));
            assertTrue(viaEnv.diagnostic().technical().contains(name));

            RealmDispute viaEnvMap = assertCfg003(
                    () -> EdictsLoader.load(null, null, null, loader,
                            Map.of("REALM_PROFILES_ACTIVE", name)));
            assertTrue(viaEnvMap.diagnostic().technical().contains(name));
        }
    }

    @Test
    void blankAndNullExplicitProfileEntriesFailWithCfg003InsteadOfNpe() {
        ClassLoader loader = classLoader(baseResources());

        assertCfg003(() -> EdictsLoader.load(List.of(" "), null, null, loader, Map.of()));
        assertCfg003(() -> EdictsLoader.load(List.of(""), null, null, loader, Map.of()));
        assertCfg003(() -> EdictsLoader.load(
                Arrays.asList("dev", null), null, null, loader, Map.of()));

        // Same rules through the package-private seam.
        assertCfg003(() -> load(Map.of("realm.yml", BASE_YAML), List.of(" "), Map.of()));
        assertCfg003(() -> load(Map.of("realm.yml", BASE_YAML), Arrays.asList("dev", null), Map.of()));
    }

    @Test
    void missingProfileResourceViaPublicLoaderFailsWithCfg003() {
        ClassLoader loader = classLoader(baseResources());
        RealmDispute dispute = assertCfg003(
                () -> EdictsLoader.load(List.of("missing"), null, null, loader, Map.of()));
        assertTrue(dispute.diagnostic().technical().contains("realm-missing.yml"));
    }

    @Test
    void publicLoaderReadsRealClasspathTestResources() {
        ClassLoader classLoader = EdictsLoaderTest.class.getClassLoader();

        Edicts base = EdictsLoader.load(List.of(), null, null, classLoader, Map.of());
        assertEquals(List.of(), base.profiles());
        assertEquals("base", base.get("edicts.provider"));
        assertEquals(12, base.getInt("edicts.guards"));

        Edicts dev = EdictsLoader.load(List.of("dev"), null, null, classLoader, Map.of());
        assertEquals(List.of("dev"), dev.profiles());
        assertEquals("dev", dev.get("edicts.provider"));
    }

    // ---------------------------------------------------------------- review-fix regressions

    @Test
    void cyclicYamlAnchorMappingsFailWithCfg003InsteadOfOverflowingTheStack() {
        String yaml = """
                a: &x
                  b: *x
                """;
        RealmDispute dispute = assertCfg003(
                () -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));

        assertTrue(dispute.diagnostic().technical().contains("cyclic"),
                dispute.diagnostic().technical());
        assertTrue(dispute.diagnostic().technical().contains("realm.yml"),
                dispute.diagnostic().technical());
    }

    @Test
    void nestedCyclicYamlAnchorMappingFailsWithCfg003() {
        String yaml = """
                edicts:
                  cyclic: &loop
                    self: *loop
                """;
        RealmDispute dispute = assertCfg003(
                () -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));

        assertTrue(dispute.diagnostic().technical().contains("cyclic"),
                dispute.diagnostic().technical());
        assertTrue(dispute.diagnostic().technical().contains("edicts.cyclic.self"),
                dispute.diagnostic().technical());
    }

    @Test
    void nonCyclicAnchorReuseAcrossSiblingsLoadsSuccessfully() {
        String yaml = """
                base: &shared
                  key: value
                first: *shared
                second: *shared
                coins: &coins
                  - gold
                  - silver
                moreCoins: *coins
                """;
        Edicts edicts = load(Map.of("realm.yml", yaml), List.of(), Map.of());

        assertEquals("value", edicts.get("base.key"));
        assertEquals("value", edicts.get("first.key"));
        assertEquals("value", edicts.get("second.key"));
        assertEquals(List.of("gold", "silver"), edicts.getList("coins"));
        assertEquals(List.of("gold", "silver"), edicts.getList("moreCoins"));
        assertEquals(Set.of("base.key", "coins", "first.key", "moreCoins", "second.key"),
                edicts.keys());
    }

    @Test
    void degenerateEnvironmentDerivedKeysAreSkipped() {
        Map<String, String> env = new LinkedHashMap<>();
        env.put("REALM__", "dot-only");
        env.put("REALM_TREASURY_", "trailing-dot");
        env.put("REALM_A__B", "empty-segment");
        env.put("REALM_A_B", "valid");

        Edicts edicts = load(Map.of("realm.yml", "edicts:\n  kept: value\n"), List.of(), env);

        assertEquals(Set.of("a.b", "edicts.kept"), edicts.keys());
        assertEquals("valid", edicts.get("a.b"));
        assertFalse(edicts.has("."));
        assertFalse(edicts.has("treasury."));
        assertFalse(edicts.has("a..b"));
    }

    @Test
    void unquotedTimestampScalarFailsWithCfg003Deterministically() {
        String yaml = "when: 2026-01-01\n";
        TimeZone original = TimeZone.getDefault();
        String utcTechnical;
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            RealmDispute utc = assertCfg003(
                    () -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));
            utcTechnical = utc.diagnostic().technical();

            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"));
            RealmDispute paris = assertCfg003(
                    () -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));

            assertEquals(utcTechnical, paris.diagnostic().technical(),
                    "timestamp diagnostics must not depend on the default time zone");
            assertEquals(utc.diagnostic().medieval(), paris.diagnostic().medieval(),
                    "timestamp diagnostics must not depend on the default time zone");
            assertEquals(utc.diagnostic().remedy(), paris.diagnostic().remedy());
        } finally {
            TimeZone.setDefault(original);
        }

        assertTrue(utcTechnical.contains("when"), utcTechnical);
        assertTrue(utcTechnical.contains("timestamp"), utcTechnical);
        assertTrue(utcTechnical.contains("quote"), utcTechnical);
        assertTrue(utcTechnical.contains("2026-01-01"), utcTechnical);
        assertFalse(utcTechnical.contains("CET"), utcTechnical);
        assertFalse(utcTechnical.contains("00:00:00"), utcTechnical);
    }

    @Test
    void unquotedTimestampInsideAListFailsWithCfg003() {
        String yaml = """
                edicts:
                  whens:
                    - 2026-01-01
                """;
        RealmDispute dispute = assertCfg003(
                () -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));

        assertTrue(dispute.diagnostic().technical().contains("timestamp"),
                dispute.diagnostic().technical());
        assertTrue(dispute.diagnostic().technical().contains("quote"),
                dispute.diagnostic().technical());
    }

    @Test
    void quotedTimestampScalarsLoadAsStrings() {
        String yaml = """
                edicts:
                  when: "2026-01-01"
                  at: '2026-01-01T12:30:00Z'
                """;
        Edicts edicts = load(Map.of("realm.yml", yaml), List.of(), Map.of());

        assertEquals("2026-01-01", edicts.get("edicts.when"));
        assertEquals("2026-01-01T12:30:00Z", edicts.get("edicts.at"));
    }

    @Test
    void sameResourceNullAndChildPathConflictFailsWithCfg003InBothOrders() {
        List<String> documents = List.of(
                "t: null\nt.child: x\n",
                "t.child: x\nt: null\n",
                "outer:\n  t: null\n  t.child: x\n",
                "outer:\n  t.child: x\n  t: null\n");
        for (String yaml : documents) {
            RealmDispute dispute = assertCfg003(
                    () -> load(Map.of("realm.yml", yaml), List.of(), Map.of()));
            assertTrue(dispute.diagnostic().technical().contains("conflicts"),
                    dispute.diagnostic().technical());
        }
    }

    @Test
    void nullInALaterProfileRemovesADottedChildKeyFromBase() {
        String base = """
                t.child: x
                keep: value
                """;
        String profile = """
                t: null
                """;
        Edicts edicts = load(
                Map.of("realm.yml", base, "realm-prune.yml", profile),
                List.of("prune"), Map.of());

        assertFalse(edicts.has("t"));
        assertFalse(edicts.has("t.child"));
        assertEquals("value", edicts.get("keep"));
        assertEquals(Set.of("keep"), edicts.keys());
        assertEquals(List.of("prune"), edicts.profiles());
    }

    // ---------------------------------------------------------------- helpers

    private static Map<String, String> baseResources() {
        return Map.of(
                "realm.yml", BASE_YAML,
                "realm-dev.yml", DEV_YAML,
                "realm-prod.yml", PROD_YAML);
    }

    private static Edicts load(Map<String, String> resources, List<String> profiles,
                               Map<String, String> environment) {
        Map<String, byte[]> bytes = new HashMap<>();
        resources.forEach((name, content) -> bytes.put(name, content.getBytes(StandardCharsets.UTF_8)));
        return EdictsLoader.load(profiles, environment, name -> {
            byte[] data = bytes.get(name);
            return data == null ? null : new ByteArrayInputStream(data);
        });
    }

    private static ClassLoader classLoader(Map<String, String> resources) {
        Map<String, byte[]> bytes = new HashMap<>();
        resources.forEach((name, content) -> bytes.put(name, content.getBytes(StandardCharsets.UTF_8)));
        return new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                byte[] data = bytes.get(name);
                return data == null ? null : new ByteArrayInputStream(data);
            }
        };
    }

    private static RealmDispute assertCfg003(Executable executable) {
        RealmDispute dispute = assertThrows(RealmDispute.class, executable);
        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.CFG_INVALID_CONFIG, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertFalse(diagnostic.technical().isBlank(), "technical must not be blank");
        assertFalse(diagnostic.medieval().isBlank(), "medieval must not be blank");
        assertFalse(diagnostic.remedy().isBlank(), "remedy must not be blank");
        return dispute;
    }
}
