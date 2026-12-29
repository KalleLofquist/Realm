package dev.realmframework.core.spi;

/**
 * Handles every request received by a transport.
 */
@FunctionalInterface
public interface HttpRequestHandler {

    HttpResponse handle(HttpRequest request);
}
