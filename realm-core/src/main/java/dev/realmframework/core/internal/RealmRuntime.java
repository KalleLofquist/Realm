package dev.realmframework.core.internal;

import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.spi.HttpTransport;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The handle returned by {@link dev.realmframework.core.Realm#establish(Class)}.
 *
 * <p>The extra accessors are deliberately on the implementation, not on {@link RealmHandle}, so the
 * public handle stays minimal. Tests in realm-core use them to observe beans, diagnostics and
 * shutdown behaviour.
 */
public final class RealmRuntime implements RealmHandle {

    private final int port;
    private final long seed;
    private final HttpTransport transport;
    private final Container container;
    private final Diagnostics diagnostics;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public RealmRuntime(int port, long seed, HttpTransport transport, Container container, Diagnostics diagnostics) {
        this.port = port;
        this.seed = seed;
        this.transport = Objects.requireNonNull(transport, "transport");
        this.container = Objects.requireNonNull(container, "container");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override
    public int port() {
        return port;
    }

    @Override
    public long seed() {
        return seed;
    }

    public Container container() {
        return container;
    }

    @Override
    public <T> T bean(Class<T> type) {
        return container.get(type);
    }

    @Override
    public Object bean(String name) {
        return container.get(name);
    }

    @Override
    public Diagnostics diagnostics() {
        return diagnostics;
    }

    public boolean closed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            try {
                transport.close();
            } finally {
                container.close();
            }
        }
    }
}
