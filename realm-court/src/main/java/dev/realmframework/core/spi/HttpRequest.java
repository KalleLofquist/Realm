package dev.realmframework.core.spi;

import java.util.List;
import java.util.Map;

/**
 * Transport-neutral HTTP request handed to the realm's dispatcher.
 *
 * <p>{@code path()} returns the <em>raw</em> (percent-encoded) path as received from the
 * transport, e.g. {@code /gold/%7Bid%7D}. {@link dev.realmframework.core.http.Router} splits the
 * raw path on {@code '/'} and then percent-decodes each segment as UTF-8, so an encoded slash
 * ({@code %2F}) stays inside a single segment and never splits the path. Malformed
 * percent-encoding yields a 400 response. Code that consumes the raw path without the router
 * must percent-decode individual segments itself.
 *
 * <p>{@code rawQuery()} returns the raw (percent-encoded) query string without the leading
 * {@code '?'}, or {@code null} if there is no query string.
 */
public record HttpRequest(
        String method,
        String path,
        String rawQuery,
        Map<String, List<String>> headers,
        byte[] body) {
}
