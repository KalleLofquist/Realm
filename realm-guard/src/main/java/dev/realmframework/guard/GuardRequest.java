package dev.realmframework.guard;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * An immutable snapshot of the HTTP request handed to a {@link RoyalGuard}, together with the
 * metadata of the matched route.
 *
 * <p>The header map, each header value list and the body bytes are copied defensively on
 * construction, and {@link #body()} returns a fresh copy on every call, so a guard can never
 * mutate the request observed by the rest of the chain.
 *
 * <p>This type lives in {@code realm-guard} and never references the HTTP transport or routing
 * types of {@code realm-court}; the Royal Court maps its own request record onto this snapshot.
 */
public final class GuardRequest {

    private final String method;
    private final String path;
    private final String rawQuery;
    private final Map<String, List<String>> headers;
    private final byte[] body;
    private final String routePattern;
    private final String routeMethod;
    private final Method decree;

    /**
     * Creates a request snapshot.
     *
     * @param method       the HTTP method of the request (required)
     * @param path         the raw (percent-encoded) request path (required)
     * @param rawQuery     the raw query string without the leading {@code '?'}, or {@code null}
     * @param headers      request headers; {@code null} is treated as no headers
     * @param body         request body bytes; {@code null} is treated as an empty body
     * @param routePattern the matched route's path pattern, e.g. {@code /treasury/{id}}
     * @param routeMethod  the matched route's HTTP method name, e.g. {@code GET}
     * @param decree       the matched {@code @RoyalDecree} method, if known
     */
    public GuardRequest(String method, String path, String rawQuery,
                        Map<String, List<String>> headers, byte[] body,
                        String routePattern, String routeMethod, Method decree) {
        this.method = Objects.requireNonNull(method, "method");
        this.path = Objects.requireNonNull(path, "path");
        this.rawQuery = rawQuery;
        this.headers = copyHeaders(headers);
        this.body = body == null ? new byte[0] : body.clone();
        this.routePattern = routePattern;
        this.routeMethod = routeMethod;
        this.decree = decree;
    }

    /** The HTTP method of the request. */
    public String method() {
        return method;
    }

    /** The raw (percent-encoded) request path. */
    public String path() {
        return path;
    }

    /** The raw query string without the leading {@code '?'}, or {@code null} when absent. */
    public String rawQuery() {
        return rawQuery;
    }

    /** All request headers as an unmodifiable map of unmodifiable value lists. */
    public Map<String, List<String>> headers() {
        return headers;
    }

    /**
     * Returns the values of the named header, matching names case-insensitively, or an empty list
     * when the header is absent.
     */
    public List<String> headers(String name) {
        Objects.requireNonNull(name, "name");
        List<String> values = headers.get(name);
        if (values != null) {
            return values;
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return List.of();
    }

    /** Returns the first value of the named header (case-insensitive), or {@code null}. */
    public String header(String name) {
        List<String> values = headers(name);
        return values.isEmpty() ? null : values.get(0);
    }

    /** Returns {@code true} when a header with the given name (case-insensitive) is present. */
    public boolean hasHeader(String name) {
        return !headers(name).isEmpty();
    }

    /** A fresh copy of the request body bytes; never {@code null} (empty when no body was sent). */
    public byte[] body() {
        return body.clone();
    }

    /** The request body decoded as UTF-8 text. */
    public String bodyAsString() {
        return new String(body, StandardCharsets.UTF_8);
    }

    /** The matched route's path pattern, e.g. {@code /treasury/{id}}. */
    public String routePattern() {
        return routePattern;
    }

    /** The matched route's HTTP method name, e.g. {@code GET}. */
    public String routeMethod() {
        return routeMethod;
    }

    /** The matched {@code @RoyalDecree} method, or {@code null} when not built from a route. */
    public Method decree() {
        return decree;
    }

    private static Map<String, List<String>> copyHeaders(Map<String, List<String>> headers) {
        if (headers == null || headers.isEmpty()) {
            return Map.of();
        }
        Map<String, List<String>> copy = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            String name = Objects.requireNonNull(entry.getKey(), "header name");
            List<String> values = entry.getValue();
            copy.put(name, values == null ? List.of() : List.copyOf(values));
        }
        return Collections.unmodifiableMap(copy);
    }
}
