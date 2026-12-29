package dev.realmframework.core.spi;

/**
 * The embedded HTTP server seam. M0 ships a JDK {@code HttpServer} implementation; future
 * transports (or fakes) implement this interface without touching routing or the framework.
 */
public interface HttpTransport extends AutoCloseable {

    /** Installs the single request handler. Must be called before {@link #start()}. */
    void handler(HttpRequestHandler handler);

    /** Binds and starts serving. */
    void start();

    /** The port actually bound, valid after {@link #start()}. */
    int port();

    /** Stops the transport and releases every thread it owns. Idempotent. */
    @Override
    void close();
}
