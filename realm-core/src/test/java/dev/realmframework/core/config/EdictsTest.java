package dev.realmframework.core.config;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the immutable {@link Edicts} service: typed lookups, fallbacks, diagnostics
 * ({@code REALM-CFG-004}/{@code REALM-CFG-005}) and defensive immutability.
 */
class EdictsTest {

    // ---------------------------------------------------------------- reading values

    @Test
    void scalarsAndTypedGettersReadConfiguredValues() {
        Edicts edicts = sample();

        assertEquals("hello", edicts.get("text"));
        assertEquals(" 42 ", edicts.get("spacedInt"), "get() returns the raw scalar without trimming");
        assertEquals(42, edicts.getInt("int"));
        assertEquals(42, edicts.getInt("spacedInt"), "typed parsing trims the string first");
        assertEquals(9000000000L, edicts.getLong("long"));
        assertEquals(2.5, edicts.getDouble("double"));
        assertTrue(edicts.getBoolean("boolTrue"));
        assertFalse(edicts.getBoolean("boolFalse"));
        assertTrue(edicts.getBoolean("spacedBool"), "booleans are trimmed and case-insensitive");
        assertEquals(42.0, edicts.getDouble("int"), "an int scalar converts to double");
        assertEquals(2147483648L, edicts.getLong("intOverflow"), "an int overflow is a valid long");
        assertEquals(List.of("a", "b"), edicts.getList("list"));
        assertEquals(List.of(), edicts.getList("empty"), "an empty list is a configured list");
    }

    @Test
    void hasReportsOnlyConfiguredKeysAndIsCaseSensitive() {
        Edicts edicts = sample();

        assertTrue(edicts.has("text"));
        assertTrue(edicts.has("list"));
        assertTrue(edicts.has("empty"));
        assertFalse(edicts.has("missing"));
        assertFalse(edicts.has("TEXT"), "keys are case-sensitive");
        assertFalse(edicts.has("Text"));
        assertFalse(edicts.has("text "), "keys are never trimmed");
        assertFalse(edicts.has(" text"));
        assertFalse(edicts.has(""), "a blank key is never present");
        assertFalse(edicts.has("   "));
    }

    @Test
    void keysAreSortedAndUnmodifiable() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("b", "2");
        values.put("a", "1");
        values.put("c.d", "3");
        values.put("c.a", "4");
        Edicts edicts = new Edicts(values, List.of());

        assertEquals(List.of("a", "b", "c.a", "c.d"), new ArrayList<>(edicts.keys()));
        assertThrows(UnsupportedOperationException.class, () -> edicts.keys().add("z"));
        assertThrows(UnsupportedOperationException.class, () -> edicts.keys().remove("a"));
        assertThrows(UnsupportedOperationException.class, () -> edicts.keys().clear());
    }

    @Test
    void profilesPreserveDeclarationOrderAndAreUnmodifiable() {
        Edicts edicts = new Edicts(Map.of(), List.of("dev", "prod"));

        assertEquals(List.of("dev", "prod"), edicts.profiles());
        assertThrows(UnsupportedOperationException.class, () -> edicts.profiles().add("extra"));
        assertEquals(List.of(), new Edicts(Map.of(), List.of()).profiles());
    }

    @Test
    void getListReturnsImmutableList() {
        Edicts edicts = sample();

        List<String> list = edicts.getList("list");
        assertThrows(UnsupportedOperationException.class, () -> list.add("c"));
        assertThrows(UnsupportedOperationException.class, () -> list.remove("a"));
    }

    // ---------------------------------------------------------------- fallbacks

    @Test
    void fallbackOverloadsReturnFallbackWhenKeyIsAbsent() {
        Edicts edicts = sample();

        assertEquals("fallback", edicts.get("missing", "fallback"));
        assertEquals(7, edicts.getInt("missing", 7));
        assertEquals(7L, edicts.getLong("missing", 7L));
        assertEquals(7.5, edicts.getDouble("missing", 7.5));
        assertTrue(edicts.getBoolean("missing", true));
        assertFalse(edicts.getBoolean("missing", false));
        assertEquals(List.of("x", "y"), edicts.getList("missing", List.of("x", "y")));
    }

    @Test
    void fallbackOverloadsReturnPresentValues() {
        Edicts edicts = sample();

        assertEquals("hello", edicts.get("text", "fallback"));
        assertEquals(42, edicts.getInt("int", 7));
        assertEquals(9000000000L, edicts.getLong("long", 7L));
        assertEquals(2.5, edicts.getDouble("double", 7.5));
        assertTrue(edicts.getBoolean("boolTrue", false));
        assertEquals(List.of("a", "b"), edicts.getList("list", List.of("x")));
    }

    @Test
    void getListFallbackIsCopiedDefensively() {
        Edicts edicts = sample();
        List<String> fallback = new ArrayList<>(List.of("x"));

        List<String> result = edicts.getList("missing", fallback);
        fallback.add("y");

        assertEquals(List.of("x"), result, "the fallback must be copied when returned");
        assertThrows(UnsupportedOperationException.class, () -> result.add("z"));
    }

    // ---------------------------------------------------------------- missing keys (CFG-004)

    @Test
    void requiredGettersFailWithCfg004WhenKeyIsMissing() {
        Edicts edicts = sample();

        assertCfg004(() -> edicts.get("missing"));
        assertCfg004(() -> edicts.getInt("missing"));
        assertCfg004(() -> edicts.getLong("missing"));
        assertCfg004(() -> edicts.getDouble("missing"));
        assertCfg004(() -> edicts.getBoolean("missing"));
        assertCfg004(() -> edicts.getList("missing"));
    }

    @Test
    void requiredGettersFailWithCfg004OnBlankKeys() {
        Edicts edicts = sample();

        assertCfg004(() -> edicts.get(""));
        assertCfg004(() -> edicts.get("   "));
        assertCfg004(() -> edicts.getInt(""));
        assertCfg004(() -> edicts.getLong("   "));
        assertCfg004(() -> edicts.getDouble(""));
        assertCfg004(() -> edicts.getBoolean("  "));
        assertCfg004(() -> edicts.getList(""));
    }

    @Test
    void fallbackOverloadsRejectBlankKeysWithCfg004() {
        Edicts edicts = sample();

        assertCfg004(() -> edicts.get("", "fallback"));
        assertCfg004(() -> edicts.get("   ", "fallback"));
        assertCfg004(() -> edicts.getInt("", 3));
        assertCfg004(() -> edicts.getInt("   ", 3));
        assertCfg004(() -> edicts.getLong("", 4L));
        assertCfg004(() -> edicts.getLong("   ", 4L));
        assertCfg004(() -> edicts.getDouble("", 1.5));
        assertCfg004(() -> edicts.getDouble("   ", 1.5));
        assertCfg004(() -> edicts.getBoolean("", true));
        assertCfg004(() -> edicts.getBoolean("   ", true));
        assertCfg004(() -> edicts.getList("", List.of("a")));
        assertCfg004(() -> edicts.getList("   ", List.of("a")));
    }

    @Test
    void keysAreNotTrimmedOnLookup() {
        Edicts edicts = sample();

        assertCfg004(() -> edicts.get(" text"));
        assertCfg004(() -> edicts.get("text "));
        assertCfg004(() -> edicts.getInt(" int"));
    }

    // ---------------------------------------------------------------- invalid values (CFG-005)

    @Test
    void invalidIntValuesFailWithCfg005() {
        Edicts edicts = sample();

        assertCfg005(() -> edicts.getInt("badInt"));
        assertCfg005(() -> edicts.getInt("floatAsInt"));
        assertCfg005(() -> edicts.getInt("intOverflow"));
        assertCfg005(() -> edicts.getInt("long"));
        assertCfg005(() -> edicts.getInt("blank"));
        assertCfg005(() -> edicts.getInt("emptyString"));
        assertCfg005(() -> edicts.getInt("badInt", 7), "a present but invalid value must not fall back");
        assertCfg005(() -> edicts.getInt("blank", 7));
    }

    @Test
    void invalidLongValuesFailWithCfg005() {
        Edicts edicts = sample();

        assertCfg005(() -> edicts.getLong("badLong"));
        assertCfg005(() -> edicts.getLong("longOverflow"));
        assertCfg005(() -> edicts.getLong("floatAsInt"));
        assertCfg005(() -> edicts.getLong("blank"));
        assertCfg005(() -> edicts.getLong("emptyString"));
        assertCfg005(() -> edicts.getLong("badLong", 7L));
    }

    @Test
    void invalidDoubleValuesFailWithCfg005() {
        Edicts edicts = sample();

        assertCfg005(() -> edicts.getDouble("badDouble"));
        assertCfg005(() -> edicts.getDouble("blank"));
        assertCfg005(() -> edicts.getDouble("emptyString"));
        assertCfg005(() -> edicts.getDouble("badDouble", 1.0));
    }

    @Test
    void invalidBooleanValuesFailWithCfg005() {
        Edicts edicts = sample();

        assertCfg005(() -> edicts.getBoolean("nonBool"));
        assertCfg005(() -> edicts.getBoolean("trueish"));
        assertCfg005(() -> edicts.getBoolean("blank"));
        assertCfg005(() -> edicts.getBoolean("emptyString"));
        assertCfg005(() -> edicts.getBoolean("int"));
        assertCfg005(() -> edicts.getBoolean("nonBool", false));
    }

    @Test
    void listValueRequestedAsScalarFailsWithCfg005() {
        Edicts edicts = sample();

        assertCfg005(() -> edicts.get("list"));
        assertCfg005(() -> edicts.get("list", "fallback"), "get(key, fallback) on a list must fail");
        assertCfg005(() -> edicts.get("empty"));
        assertCfg005(() -> edicts.getInt("list"));
        assertCfg005(() -> edicts.getInt("list", 7));
        assertCfg005(() -> edicts.getLong("list"));
        assertCfg005(() -> edicts.getLong("list", 7L));
        assertCfg005(() -> edicts.getDouble("list"));
        assertCfg005(() -> edicts.getDouble("list", 7.5));
        assertCfg005(() -> edicts.getBoolean("list"));
        assertCfg005(() -> edicts.getBoolean("list", true));
    }

    @Test
    void scalarRequestedAsListFailsWithCfg005() {
        Edicts edicts = sample();

        assertCfg005(() -> edicts.getList("text"));
        assertCfg005(() -> edicts.getList("text", List.of("fallback")),
                "getList(key, fallback) on a scalar must fail");
        assertCfg005(() -> edicts.getList("int"));
    }

    @Test
    void listAsScalarDiagnosticTellsCallerToUseGetList() {
        Edicts edicts = sample();

        RealmDispute dispute = assertCfg005(() -> edicts.get("list"));
        assertTrue(dispute.diagnostic().technical().contains("list"));
        assertTrue(dispute.diagnostic().remedy().contains("getList(\"list\")"),
                "remedy should point at getList: " + dispute.diagnostic().remedy());
    }

    @Test
    void scalarAsListDiagnosticTellsCallerToUseGet() {
        Edicts edicts = sample();

        RealmDispute dispute = assertCfg005(() -> edicts.getList("text"));
        assertTrue(dispute.diagnostic().remedy().contains("get(\"text\")"),
                "remedy should point at get: " + dispute.diagnostic().remedy());
    }

    // ---------------------------------------------------------------- null arguments

    @Test
    void nullKeysAreRejectedWithNullPointerException() {
        Edicts edicts = sample();

        assertThrows(NullPointerException.class, () -> edicts.has(null));
        assertThrows(NullPointerException.class, () -> edicts.get(null));
        assertThrows(NullPointerException.class, () -> edicts.get(null, "fallback"));
        assertThrows(NullPointerException.class, () -> edicts.getInt(null));
        assertThrows(NullPointerException.class, () -> edicts.getInt(null, 1));
        assertThrows(NullPointerException.class, () -> edicts.getLong(null));
        assertThrows(NullPointerException.class, () -> edicts.getLong(null, 1L));
        assertThrows(NullPointerException.class, () -> edicts.getDouble(null));
        assertThrows(NullPointerException.class, () -> edicts.getDouble(null, 1.0));
        assertThrows(NullPointerException.class, () -> edicts.getBoolean(null));
        assertThrows(NullPointerException.class, () -> edicts.getBoolean(null, true));
        assertThrows(NullPointerException.class, () -> edicts.getList(null));
        assertThrows(NullPointerException.class, () -> edicts.getList(null, List.of()));
    }

    @Test
    void nullFallbacksAreRejectedWithNullPointerException() {
        Edicts edicts = sample();

        assertThrows(NullPointerException.class, () -> edicts.get("text", null));
        assertThrows(NullPointerException.class, () -> edicts.getList("list", null));
    }

    // ---------------------------------------------------------------- construction and immutability

    @Test
    void constructorCopiesValuesAndProfilesDefensively() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("scalar", "original");
        List<String> coins = new ArrayList<>(List.of("gold"));
        values.put("coins", coins);
        List<String> profiles = new ArrayList<>(List.of("dev"));

        Edicts edicts = new Edicts(values, profiles);
        values.put("scalar", "mutated");
        values.put("added", "added");
        coins.add("silver");
        profiles.add("prod");

        assertEquals("original", edicts.get("scalar"));
        assertFalse(edicts.has("added"));
        assertEquals(List.of("gold"), edicts.getList("coins"));
        assertEquals(List.of("dev"), edicts.profiles());
    }

    @Test
    void constructorRejectsNullArgumentsAndUnsupportedValueTypes() {
        Map<String, Object> valid = Map.of("key", "value");

        assertThrows(NullPointerException.class, () -> new Edicts(null, List.of()));
        assertThrows(NullPointerException.class, () -> new Edicts(valid, null));

        Map<String, Object> nullKey = new HashMap<>();
        nullKey.put(null, "value");
        assertThrows(NullPointerException.class, () -> new Edicts(nullKey, List.of()));

        Map<String, Object> nullValue = new HashMap<>();
        nullValue.put("key", null);
        assertThrows(NullPointerException.class, () -> new Edicts(nullValue, List.of()));

        Map<String, Object> intValue = new HashMap<>();
        intValue.put("key", 42);
        assertThrows(IllegalArgumentException.class, () -> new Edicts(intValue, List.of()));

        Map<String, Object> nonStringList = new HashMap<>();
        nonStringList.put("key", List.of(1));
        assertThrows(IllegalArgumentException.class, () -> new Edicts(nonStringList, List.of()));

        List<String> profilesWithNull = new ArrayList<>();
        profilesWithNull.add(null);
        assertThrows(NullPointerException.class, () -> new Edicts(valid, profilesWithNull));
    }

    // ---------------------------------------------------------------- helpers

    private static Edicts sample() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("text", "hello");
        values.put("list", List.of("a", "b"));
        values.put("empty", List.of());
        values.put("int", "42");
        values.put("long", "9000000000");
        values.put("double", "2.5");
        values.put("boolTrue", "true");
        values.put("boolFalse", "false");
        values.put("spacedInt", " 42 ");
        values.put("spacedBool", " TrUe ");
        values.put("badInt", "abc");
        values.put("badLong", "abc");
        values.put("badDouble", "abc");
        values.put("blank", "   ");
        values.put("emptyString", "");
        values.put("nonBool", "yes");
        values.put("trueish", "1");
        values.put("intOverflow", "2147483648");
        values.put("longOverflow", "99999999999999999999");
        values.put("floatAsInt", "1.5");
        return new Edicts(values, List.of("dev"));
    }

    private static RealmDispute assertCfg004(Executable executable) {
        return assertDispute(DiagnosticCodes.CFG_MISSING_KEY, executable);
    }

    private static RealmDispute assertCfg005(Executable executable) {
        return assertDispute(DiagnosticCodes.CFG_INVALID_VALUE, executable);
    }

    private static RealmDispute assertCfg005(Executable executable, String message) {
        RealmDispute dispute = assertThrows(RealmDispute.class, executable, message);
        assertDiagnostic(DiagnosticCodes.CFG_INVALID_VALUE, dispute.diagnostic());
        return dispute;
    }

    private static RealmDispute assertDispute(String expectedCode, Executable executable) {
        RealmDispute dispute = assertThrows(RealmDispute.class, executable);
        assertDiagnostic(expectedCode, dispute.diagnostic());
        return dispute;
    }

    private static void assertDiagnostic(String expectedCode, RealmDiagnostic diagnostic) {
        assertEquals(expectedCode, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertFalse(diagnostic.technical().isBlank(), "technical must not be blank");
        assertFalse(diagnostic.medieval().isBlank(), "medieval must not be blank");
        assertFalse(diagnostic.remedy().isBlank(), "remedy must not be blank");
    }
}
