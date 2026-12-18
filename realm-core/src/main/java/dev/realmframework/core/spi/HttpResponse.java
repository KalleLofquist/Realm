package dev.realmframework.core.spi;

import java.util.Map;

/**
 * Transport-neutral HTTP response returned by the realm's dispatcher.
 */
public record HttpResponse(
        int status,
        Map<String, String> headers,
        byte[] body) {
}
