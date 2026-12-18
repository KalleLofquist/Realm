package dev.realmframework.core.spi;

import java.util.List;
import java.util.Map;

/**
 * Transport-neutral HTTP request handed to the realm's dispatcher.
 *
 * <p>{@code path()} returns the <em>raw</em> (percent-encoded) path as received from the
 * transport, e.g. {@code /gold/%7Bid%7D}. Callers must percent-decode individual path segments
 * themselves when needed. {@link dev.realmframework.core.http.Router} handles this internally
 * when matching and extracting path variables.
 */
public record HttpRequest(
        String method,
        String path,
        Map<String, List<String>> headers,
        byte[] body) {
}
