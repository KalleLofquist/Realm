package dev.realmframework.core.config;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Loads {@link Edicts} from {@code realm.yml}, profile files ({@code realm-{profile}.yml}) and
 * {@code REALM_} environment overrides. Later sources override earlier ones; the environment
 * has the highest precedence.
 */
public final class EdictsLoader {

    public static final String BASE_RESOURCE = "realm.yml";
    public static final String PROFILE_RESOURCE_PATTERN = "realm-%s.yml";
    public static final String ENV_PREFIX = "REALM_";

    private static final Pattern PROFILE_NAME = Pattern.compile("[A-Za-z0-9_-]+");

    private EdictsLoader() {
    }

    /**
     * Loads edicts using profiles resolved from the explicit list when non-null, otherwise the
     * system property value when non-blank, otherwise the environment value when non-blank.
     *
     * @param explicitProfiles explicitly configured profiles, or {@code null} to fall back
     * @param propertyProfiles raw system property value, may be {@code null}
     * @param envProfiles      raw environment variable value, may be {@code null}
     * @param classLoader      class loader used to open classpath resources
     * @param environment      environment overrides applied at the highest precedence
     */
    public static Edicts load(List<String> explicitProfiles, String propertyProfiles, String envProfiles,
                              ClassLoader classLoader, Map<String, String> environment) {
        Objects.requireNonNull(classLoader, "classLoader");
        Objects.requireNonNull(environment, "environment");
        List<String> profiles = resolveProfiles(explicitProfiles, propertyProfiles, envProfiles, environment);
        return load(profiles, environment, classLoader::getResourceAsStream);
    }

    /**
     * Test seam: loads edicts from the given already-resolved active profiles using a resource
     * opener that returns {@code null} when a resource does not exist.
     */
    static Edicts load(List<String> profiles, Map<String, String> environment,
                       Function<String, InputStream> resourceOpener) {
        Objects.requireNonNull(profiles, "profiles");
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(resourceOpener, "resourceOpener");

        List<String> activeProfiles = normalizeExplicitProfiles(profiles);
        Map<String, Object> merged = new LinkedHashMap<>();

        InputStream base = openResource(resourceOpener, BASE_RESOURCE);
        if (base != null) {
            applyResource(BASE_RESOURCE, base, merged);
        }

        for (String profile : activeProfiles) {
            String resource = String.format(PROFILE_RESOURCE_PATTERN, profile);
            InputStream stream = openResource(resourceOpener, resource);
            if (stream == null) {
                throw missingProfileResource(resource, profile);
            }
            applyResource(resource, stream, merged);
        }

        applyEnvironmentOverrides(environment, merged);
        return new Edicts(merged, activeProfiles);
    }

    private static List<String> resolveProfiles(List<String> explicitProfiles, String propertyProfiles,
                                                String envProfiles, Map<String, String> environment) {
        if (explicitProfiles != null) {
            return normalizeExplicitProfiles(explicitProfiles);
        }
        if (propertyProfiles != null && !propertyProfiles.isBlank()) {
            return parseProfileString(propertyProfiles);
        }
        String envValue = envProfiles;
        if (envValue == null || envValue.isBlank()) {
            envValue = environment.get(Edicts.PROFILES_ENV);
        }
        if (envValue != null && !envValue.isBlank()) {
            return parseProfileString(envValue);
        }
        return List.of();
    }

    private static List<String> normalizeExplicitProfiles(List<String> rawProfiles) {
        Set<String> resolved = new LinkedHashSet<>();
        for (String raw : rawProfiles) {
            if (raw == null) {
                throw invalidProfile("null");
            }
            String profile = raw.trim();
            if (profile.isEmpty()) {
                throw invalidProfile(raw);
            }
            validateProfileName(profile);
            resolved.add(profile);
        }
        return List.copyOf(resolved);
    }

    private static List<String> parseProfileString(String rawProfiles) {
        Set<String> resolved = new LinkedHashSet<>();
        for (String segment : rawProfiles.split(",", -1)) {
            String profile = segment.trim();
            if (profile.isEmpty()) {
                continue;
            }
            validateProfileName(profile);
            resolved.add(profile);
        }
        return List.copyOf(resolved);
    }

    private static void validateProfileName(String profile) {
        if (!PROFILE_NAME.matcher(profile).matches()) {
            throw invalidProfile(profile);
        }
    }

    private static InputStream openResource(Function<String, InputStream> resourceOpener, String resource) {
        try {
            return resourceOpener.apply(resource);
        } catch (RealmDispute dispute) {
            throw dispute;
        } catch (RuntimeException e) {
            throw invalidResource(resource, "could not be opened: " + e.getMessage(), e);
        }
    }

    private static void applyResource(String resourceName, InputStream input, Map<String, Object> merged) {
        Object root;
        try (InputStream stream = input;
             Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            Yaml yaml = new Yaml(new SafeConstructor(options));
            root = yaml.load(reader);
        } catch (YAMLException e) {
            throw invalidResource(resourceName, "malformed YAML: " + e.getMessage(), e);
        } catch (IOException | RuntimeException e) {
            throw invalidResource(resourceName, "could not be read: " + e.getMessage(), e);
        }

        if (root == null) {
            return;
        }
        if (!(root instanceof Map<?, ?> mapping)) {
            throw invalidResource(resourceName,
                    "root document must be a YAML mapping but was " + root.getClass().getName(), null);
        }

        Map<String, Object> flattened = new LinkedHashMap<>();
        Set<Map<?, ?>> ancestors = Collections.newSetFromMap(new IdentityHashMap<>());
        flattenMapping(resourceName, mapping, "", flattened, ancestors);
        validateNullConflicts(resourceName, flattened);

        for (Map.Entry<String, Object> entry : flattened.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value == null) {
                merged.keySet().removeIf(existing -> existing.equals(key) || existing.startsWith(key + "."));
            } else {
                merged.put(key, value);
            }
        }
    }

    private static void flattenMapping(String resourceName, Map<?, ?> mapping, String prefix,
                                       Map<String, Object> flattened, Set<Map<?, ?>> ancestors) {
        if (!ancestors.add(mapping)) {
            throw invalidEntry(resourceName, "cyclic YAML anchor detected at key '"
                    + (prefix.isEmpty() ? "(root)" : prefix) + "'");
        }
        try {
            for (Map.Entry<?, ?> entry : mapping.entrySet()) {
                String keyPart = keyToString(resourceName, entry.getKey());
                String fullKey = prefix.isEmpty() ? keyPart : prefix + "." + keyPart;
                Object value = entry.getValue();
                if (value == null) {
                    addFlattened(resourceName, flattened, fullKey, null);
                } else if (value instanceof Map<?, ?> nested) {
                    // Empty nested maps contribute no keys.
                    flattenMapping(resourceName, nested, fullKey, flattened, ancestors);
                } else if (value instanceof List<?> list) {
                    addFlattened(resourceName, flattened, fullKey, normalizeList(resourceName, fullKey, list));
                } else {
                    addFlattened(resourceName, flattened, fullKey, normalizeScalar(resourceName, fullKey, value));
                }
            }
        } finally {
            ancestors.remove(mapping);
        }
    }

    private static void validateNullConflicts(String resourceName, Map<String, Object> flattened) {
        for (Map.Entry<String, Object> entry : flattened.entrySet()) {
            if (entry.getValue() != null) {
                continue;
            }
            String nullKey = entry.getKey();
            String childPrefix = nullKey + ".";
            for (String otherKey : flattened.keySet()) {
                if (otherKey.startsWith(childPrefix)) {
                    throw invalidEntry(resourceName, "null value at key '" + nullKey
                            + "' conflicts with key '" + otherKey
                            + "' declared in the same resource");
                }
            }
        }
    }

    private static String keyToString(String resourceName, Object key) {
        String converted;
        if (key instanceof String string) {
            converted = string;
        } else if (key instanceof Boolean || key instanceof Number) {
            converted = String.valueOf(key);
        } else {
            throw invalidEntry(resourceName, "mapping key '" + key + "' is not a scalar string-compatible key");
        }
        if (converted.isBlank()) {
            throw invalidEntry(resourceName, "mapping key '" + converted + "' must not be blank");
        }
        return converted;
    }

    private static void addFlattened(String resourceName, Map<String, Object> flattened,
                                     String key, Object value) {
        if (flattened.containsKey(key)) {
            throw invalidEntry(resourceName, "flattened key '" + key
                    + "' is declared more than once in this resource");
        }
        flattened.put(key, value);
    }

    private static List<String> normalizeList(String resourceName, String key, List<?> list) {
        List<String> normalized = new ArrayList<>(list.size());
        for (Object element : list) {
            if (element == null) {
                throw invalidEntry(resourceName, "list for key '" + key + "' contains a null element");
            }
            if (element instanceof Map<?, ?> || element instanceof List<?>) {
                throw invalidEntry(resourceName, "list for key '" + key + "' contains '" + element
                        + "'; only scalar elements are allowed");
            }
            normalized.add(normalizeScalar(resourceName, key, element));
        }
        return List.copyOf(normalized);
    }

    private static String normalizeScalar(String resourceName, String key, Object value) {
        if (value instanceof String string) {
            return string;
        }
        if (value instanceof Boolean bool) {
            return bool.toString();
        }
        if (value instanceof Number number) {
            return number.toString();
        }
        if (value instanceof java.util.Date) {
            throw invalidEntry(resourceName, "key '" + key
                    + "' has a timestamp value; quote it as a string (for example \"2026-01-01\") "
                    + "to keep it as text");
        }
        throw invalidEntry(resourceName, "key '" + key + "' has unsupported value '" + value
                + "' of type " + value.getClass().getName()
                + "'; only strings, numbers, booleans and lists of those are allowed");
    }

    private static void applyEnvironmentOverrides(Map<String, String> environment, Map<String, Object> merged) {
        Map<String, String> ordered = new TreeMap<>();
        for (Map.Entry<String, String> entry : environment.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || value == null) {
                continue;
            }
            if (key.equals(Edicts.PROFILES_ENV)) {
                continue;
            }
            if (!key.startsWith(ENV_PREFIX) || key.length() <= ENV_PREFIX.length()) {
                continue;
            }
            ordered.put(key, value);
        }
        for (Map.Entry<String, String> entry : ordered.entrySet()) {
            String key = entry.getKey().substring(ENV_PREFIX.length())
                    .toLowerCase(Locale.ROOT)
                    .replace('_', '.');
            if (key.isBlank() || key.startsWith(".") || key.endsWith(".") || key.contains("..")) {
                continue;
            }
            merged.put(key, entry.getValue());
        }
    }

    private static RealmDispute invalidProfile(String profile) {
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.CFG_INVALID_CONFIG,
                Severity.ERROR,
                "Invalid active profile name '" + profile + "'; profile names must match [A-Za-z0-9_-]+.",
                "The herald announced a profile '" + profile + "' that no scribe of the realm can read.",
                "Use only letters, digits, '_' and '-' in active profile names (for example 'dev' or "
                        + "'prod-eu'), and remove blank or null profile entries."));
    }

    private static RealmDispute missingProfileResource(String resource, String profile) {
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.CFG_INVALID_CONFIG,
                Severity.ERROR,
                "Active profile '" + profile + "' requires classpath resource '" + resource
                        + "', but it was not found.",
                "The realm was told to follow the ways of '" + profile
                        + "', but no such scroll ('" + resource + "') could be found.",
                "Add '" + resource + "' to the classpath, or remove '" + profile
                        + "' from realm.profiles.active / " + Edicts.PROFILES_ENV + "."));
    }

    private static RealmDispute invalidEntry(String resourceName, String detail) {
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.CFG_INVALID_CONFIG,
                Severity.ERROR,
                "Invalid configuration entry in '" + resourceName + "': " + detail,
                "The scribes of '" + resourceName + "' penned an entry the King cannot accept: " + detail,
                "Rewrite '" + resourceName + "' using string-compatible scalar keys and scalar or "
                        + "scalar-list values, or remove the offending entry."));
    }

    private static RealmDispute invalidResource(String resourceName, String detail, Throwable cause) {
        RealmDiagnostic diagnostic = new RealmDiagnostic(
                DiagnosticCodes.CFG_INVALID_CONFIG,
                Severity.ERROR,
                "Invalid configuration resource '" + resourceName + "': " + detail,
                "The royal edict '" + resourceName + "' could not be read in the King's court: " + detail,
                "Correct '" + resourceName + "' so it is a YAML mapping of scalar or scalar-list edicts, "
                        + "or remove it from the classpath.");
        return cause == null ? new RealmDispute(diagnostic) : new RealmDispute(diagnostic, cause);
    }
}
