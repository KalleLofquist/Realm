package dev.realmframework.core.config;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * The Royal Edicts: immutable, thread-safe configuration resolved from {@code realm.yml},
 * profile files and {@code REALM_} environment overrides.
 *
 * <p>Keys are exact, case-sensitive and dot-separated; they are never trimmed. Values are
 * either a {@link String} or a {@link List} of {@link String}s. This service is provided as
 * a framework bean and can be injected into any {@code @Guild}.
 */
public final class Edicts {

    /** System property naming the active comma-separated profiles. */
    public static final String PROFILES_PROPERTY = "realm.profiles.active";

    /** Environment variable naming the active comma-separated profiles. */
    public static final String PROFILES_ENV = "REALM_PROFILES_ACTIVE";

    private final Map<String, Object> values;
    private final List<String> profiles;
    private final Set<String> keys;

    /**
     * Creates an immutable snapshot of resolved edict values and active profiles.
     *
     * @param values   resolved values, each a {@link String} or immutable {@code List<String>}
     * @param profiles active profiles in declaration order
     */
    Edicts(Map<String, Object> values, List<String> profiles) {
        Objects.requireNonNull(values, "values");
        Objects.requireNonNull(profiles, "profiles");

        Map<String, Object> copiedValues = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            String key = Objects.requireNonNull(entry.getKey(), "edict key");
            Object value = Objects.requireNonNull(entry.getValue(), "edict value for '" + key + "'");
            if (value instanceof String string) {
                copiedValues.put(key, string);
            } else if (value instanceof List<?> list) {
                List<String> elements = new ArrayList<>(list.size());
                for (Object element : list) {
                    if (!(element instanceof String stringElement)) {
                        throw new IllegalArgumentException(
                                "Edict '" + key + "' list elements must be Strings");
                    }
                    elements.add(stringElement);
                }
                copiedValues.put(key, List.copyOf(elements));
            } else {
                throw new IllegalArgumentException(
                        "Edict '" + key + "' must be a String or a List<String>");
            }
        }
        this.values = Collections.unmodifiableMap(copiedValues);

        List<String> copiedProfiles = new ArrayList<>(profiles.size());
        for (String profile : profiles) {
            copiedProfiles.add(Objects.requireNonNull(profile, "profile"));
        }
        this.profiles = List.copyOf(copiedProfiles);
        this.keys = Collections.unmodifiableSet(new TreeSet<>(copiedValues.keySet()));
    }

    /**
     * Returns true when the exact key has a configured value (scalar or list).
     * Blank keys are never configured and return false.
     */
    public boolean has(String key) {
        Objects.requireNonNull(key, "key");
        return values.containsKey(key);
    }

    /**
     * Returns the scalar value for a required key.
     *
     * @throws RealmDispute {@code REALM-CFG-004} when the key is missing or blank;
     *                       {@code REALM-CFG-005} when the value is a list
     */
    public String get(String key) {
        Objects.requireNonNull(key, "key");
        requireNonBlankKey(key);
        Object value = values.get(key);
        if (value == null) {
            throw missingKey(key);
        }
        if (value instanceof List<?>) {
            throw listAsScalar(key, "String");
        }
        return (String) value;
    }

    /**
     * Returns the scalar value for a key, or {@code fallback} when absent.
     *
     * @throws RealmDispute {@code REALM-CFG-004} when the key is blank;
     *                       {@code REALM-CFG-005} when the value is a list
     */
    public String get(String key, String fallback) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(fallback, "fallback");
        requireNonBlankKey(key);
        Object value = values.get(key);
        if (value == null) {
            return fallback;
        }
        if (value instanceof List<?>) {
            throw listAsScalar(key, "String");
        }
        return (String) value;
    }

    /**
     * Returns the required int value for the key. Blank or missing keys fail {@code REALM-CFG-004};
     * list values or unparseable values fail {@code REALM-CFG-005}.
     */
    public int getInt(String key) {
        Objects.requireNonNull(key, "key");
        String raw = requireScalar(key, "int");
        return parseInt(key, raw);
    }

    /** Returns the int value for the key, or {@code fallback} when absent. Blank keys fail {@code REALM-CFG-004}. */
    public int getInt(String key, int fallback) {
        Objects.requireNonNull(key, "key");
        requireNonBlankKey(key);
        Object value = values.get(key);
        if (value == null) {
            return fallback;
        }
        return parseInt(key, requireScalarValue(key, value, "int"));
    }

    /**
     * Returns the required long value for the key. Blank or missing keys fail {@code REALM-CFG-004};
     * list values or unparseable values fail {@code REALM-CFG-005}.
     */
    public long getLong(String key) {
        Objects.requireNonNull(key, "key");
        String raw = requireScalar(key, "long");
        return parseLong(key, raw);
    }

    /** Returns the long value for the key, or {@code fallback} when absent. Blank keys fail {@code REALM-CFG-004}. */
    public long getLong(String key, long fallback) {
        Objects.requireNonNull(key, "key");
        requireNonBlankKey(key);
        Object value = values.get(key);
        if (value == null) {
            return fallback;
        }
        return parseLong(key, requireScalarValue(key, value, "long"));
    }

    /**
     * Returns the required double value for the key. Blank or missing keys fail {@code REALM-CFG-004};
     * list values or unparseable values fail {@code REALM-CFG-005}.
     */
    public double getDouble(String key) {
        Objects.requireNonNull(key, "key");
        String raw = requireScalar(key, "double");
        return parseDouble(key, raw);
    }

    /** Returns the double value for the key, or {@code fallback} when absent. Blank keys fail {@code REALM-CFG-004}. */
    public double getDouble(String key, double fallback) {
        Objects.requireNonNull(key, "key");
        requireNonBlankKey(key);
        Object value = values.get(key);
        if (value == null) {
            return fallback;
        }
        return parseDouble(key, requireScalarValue(key, value, "double"));
    }

    /**
     * Returns the required boolean value for the key. Blank or missing keys fail {@code REALM-CFG-004};
     * list values or values other than true/false fail {@code REALM-CFG-005}.
     */
    public boolean getBoolean(String key) {
        Objects.requireNonNull(key, "key");
        String raw = requireScalar(key, "boolean");
        return parseBoolean(key, raw);
    }

    /** Returns the boolean value for the key, or {@code fallback} when absent. Blank keys fail {@code REALM-CFG-004}. */
    public boolean getBoolean(String key, boolean fallback) {
        Objects.requireNonNull(key, "key");
        requireNonBlankKey(key);
        Object value = values.get(key);
        if (value == null) {
            return fallback;
        }
        return parseBoolean(key, requireScalarValue(key, value, "boolean"));
    }

    /**
     * Returns the required list value for the key. Blank or missing keys fail {@code REALM-CFG-004};
     * scalar values fail {@code REALM-CFG-005}.
     */
    public List<String> getList(String key) {
        Objects.requireNonNull(key, "key");
        requireNonBlankKey(key);
        Object value = values.get(key);
        if (value == null) {
            throw missingKey(key);
        }
        return requireListValue(key, value);
    }

    /**
     * Returns the list value for the key, or a defensive copy of {@code fallback} when absent.
     * Blank keys fail {@code REALM-CFG-004}.
     */
    public List<String> getList(String key, List<String> fallback) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(fallback, "fallback");
        requireNonBlankKey(key);
        Object value = values.get(key);
        if (value == null) {
            return List.copyOf(fallback);
        }
        return requireListValue(key, value);
    }

    /** Returns the active profiles in declaration order. */
    public List<String> profiles() {
        return profiles;
    }

    /** Returns every configured key in sorted unmodifiable order. */
    public Set<String> keys() {
        return keys;
    }

    private String requireScalar(String key, String expectedType) {
        requireNonBlankKey(key);
        Object value = values.get(key);
        if (value == null) {
            throw missingKey(key);
        }
        return requireScalarValue(key, value, expectedType);
    }

    private String requireScalarValue(String key, Object value, String expectedType) {
        if (value instanceof List<?>) {
            throw listAsScalar(key, expectedType);
        }
        return (String) value;
    }

    @SuppressWarnings("unchecked")
    private List<String> requireListValue(String key, Object value) {
        if (!(value instanceof List<?>)) {
            throw scalarForList(key, value);
        }
        return (List<String>) value;
    }

    private static void requireNonBlankKey(String key) {
        if (key.isBlank()) {
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.CFG_MISSING_KEY,
                    Severity.ERROR,
                    "Required edict key is blank.",
                    "The King called for an edict, but the herald carried an empty scroll.",
                    "Use a non-blank, dot-separated edict key such as \"treasury.taxRate\"."));
        }
    }

    private static int parseInt(String key, String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw invalidValue(key, raw, "an int");
        }
        try {
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            throw invalidValue(key, raw, "an int", e);
        }
    }

    private static long parseLong(String key, String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw invalidValue(key, raw, "a long");
        }
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException e) {
            throw invalidValue(key, raw, "a long", e);
        }
    }

    private static double parseDouble(String key, String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw invalidValue(key, raw, "a double");
        }
        try {
            return Double.parseDouble(trimmed);
        } catch (NumberFormatException e) {
            throw invalidValue(key, raw, "a double", e);
        }
    }

    private static boolean parseBoolean(String key, String raw) {
        String trimmed = raw.trim();
        if (trimmed.equalsIgnoreCase("true")) {
            return true;
        }
        if (trimmed.equalsIgnoreCase("false")) {
            return false;
        }
        throw invalidValue(key, raw, "a boolean (true or false)");
    }

    private static RealmDispute missingKey(String key) {
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.CFG_MISSING_KEY,
                Severity.ERROR,
                "Required edict key '" + key + "' is not configured in realm.yml, an active profile, "
                        + "or the environment.",
                "The King demanded the edict '" + key + "', but no herald ever proclaimed it.",
                "Add '" + key + "' to realm.yml, an active realm-<profile>.yml, or set its REALM_ environment "
                        + "override, or use a getter overload that provides a default."));
    }

    private static RealmDispute listAsScalar(String key, String expected) {
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.CFG_INVALID_VALUE,
                Severity.ERROR,
                "Edict '" + key + "' is a list, but a " + expected + " scalar value was requested.",
                "The scroll for '" + key + "' bears a long list of decrees where the King expected a single "
                        + expected + ".",
                "Read '" + key + "' with getList(\"" + key + "\"), or change '" + key
                        + "' in realm.yml to a single " + expected + " value."));
    }

    private static RealmDispute scalarForList(String key, Object value) {
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.CFG_INVALID_VALUE,
                Severity.ERROR,
                "Edict '" + key + "' is a scalar value '" + value + "', but a list was requested.",
                "The scroll for '" + key + "' holds a single decree, but the King called for a whole list.",
                "Read '" + key + "' with get(\"" + key + "\"), or change '" + key
                        + "' in realm.yml to a YAML list."));
    }

    private static RealmDispute invalidValue(String key, String raw, String expected) {
        return invalidValue(key, raw, expected, null);
    }

    private static RealmDispute invalidValue(String key, String raw, String expected, Throwable cause) {
        RealmDiagnostic diagnostic = new RealmDiagnostic(
                DiagnosticCodes.CFG_INVALID_VALUE,
                Severity.ERROR,
                "Edict '" + key + "' has value '" + raw + "' which cannot be converted to " + expected + ".",
                "The decree '" + key + "' reads '" + raw
                        + "', which the King's scribes cannot reckon as " + expected + ".",
                "Correct '" + key + "' in realm.yml (or its REALM_ environment override) to a valid "
                        + expected + " value.");
        return cause == null ? new RealmDispute(diagnostic) : new RealmDispute(diagnostic, cause);
    }
}
