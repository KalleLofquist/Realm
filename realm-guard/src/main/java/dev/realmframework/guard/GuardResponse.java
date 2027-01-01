package dev.realmframework.guard;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * An immutable snapshot of an HTTP response observed and optionally decorated by a
 * {@link RoyalGuard}.
 *
 * <p>Guards cannot rewrite status or body; they add or override response headers and hand the
 * updated snapshot back through {@link GuardContext#setResponse(GuardResponse)} or
 * {@link GuardContext#addHeader(String, String)}. {@link #withHeader(String, String)} returns a new
 * response with the header set, replacing any existing header whose name matches
 * case-insensitively.
 *
 * <p>The header map and body bytes are copied defensively; {@link #body()} returns a fresh copy on
 * every call.
 */
public final class GuardResponse {

    private final int status;
    private final Map<String, String> headers;
    private final byte[] body;

    /**
     * Creates a response snapshot.
     *
     * @param status  the HTTP status code (100–599)
     * @param headers response headers; {@code null} is treated as no headers
     * @param body    response body bytes; {@code null} is treated as an empty body
     * @throws IllegalArgumentException when the status is outside 100–599
     */
    public GuardResponse(int status, Map<String, String> headers, byte[] body) {
        if (status < 100 || status > 599) {
            throw new IllegalArgumentException("status must be within 100-599, got: " + status);
        }
        this.status = status;
        this.headers = copyHeaders(headers);
        this.body = body == null ? new byte[0] : body.clone();
    }

    /** The HTTP status code. */
    public int status() {
        return status;
    }

    /** All response headers as an unmodifiable map. */
    public Map<String, String> headers() {
        return headers;
    }

    /** Returns the named header value (case-insensitive), or {@code null} when absent. */
    public String header(String name) {
        Objects.requireNonNull(name, "name");
        String value = headers.get(name);
        if (value != null) {
            return value;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** Returns {@code true} when a header with the given name (case-insensitive) is present. */
    public boolean hasHeader(String name) {
        return header(name) != null;
    }

    /** A fresh copy of the response body bytes; never {@code null} (empty when no body). */
    public byte[] body() {
        return body.clone();
    }

    /**
     * Returns a new response with the same status and body and the named header set to
     * {@code value}, replacing any existing header matching the name case-insensitively. The
     * original response is unchanged.
     */
    public GuardResponse withHeader(String name, String value) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(value, "value");
        Map<String, String> updated = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (!entry.getKey().equalsIgnoreCase(name)) {
                updated.put(entry.getKey(), entry.getValue());
            }
        }
        updated.put(name, value);
        return new GuardResponse(status, updated, body);
    }

    private static Map<String, String> copyHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return Map.of();
        }
        Map<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            String name = Objects.requireNonNull(entry.getKey(), "header name");
            String value = Objects.requireNonNull(entry.getValue(), "header value");
            copy.put(name, value);
        }
        return Collections.unmodifiableMap(copy);
    }
}
