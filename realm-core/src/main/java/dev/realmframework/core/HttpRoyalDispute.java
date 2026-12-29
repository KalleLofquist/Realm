package dev.realmframework.core;

import java.util.Objects;

/**
 * Thrown by a {@code @RoyalDecree} method to signal a specific HTTP status code.
 * The HTTP layer maps this to a JSON error response with the given status, code and message.
 *
 * <p>Example:
 * <pre>{@code
 * @RoyalDecree(path = "/treasury/{id}")
 * public Gold getTreasury(String id) {
 *     Gold gold = treasury.lookup(id);
 *     if (gold == null) {
 *         throw new HttpRoyalDispute(404, "REALM-HTTP-002", "No treasury for '" + id + "'.");
 *     }
 *     return gold;
 * }
 * }</pre>
 */
public final class HttpRoyalDispute extends RuntimeException {

    private final int statusCode;
    private final String code;

    public HttpRoyalDispute(int statusCode, String code, String message) {
        super(message);
        if (statusCode < 400 || statusCode > 599) {
            throw new IllegalArgumentException("statusCode must be 4xx or 5xx, got: " + statusCode);
        }
        this.statusCode = statusCode;
        this.code = Objects.requireNonNull(code, "code");
    }

    public int statusCode() {
        return statusCode;
    }

    public String code() {
        return code;
    }
}
