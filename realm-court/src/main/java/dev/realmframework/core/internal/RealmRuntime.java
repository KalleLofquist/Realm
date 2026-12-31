package dev.realmframework.core.internal;

import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.spi.HttpTransport;
import dev.realmframework.guilds.RoyalCalendar;
import dev.realmframework.guilds.TownCrier;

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
    private final RoyalCalendar calendar;
    private final TownCrier townCrier;
    private final Container container;
    private final Diagnostics diagnostics;
    private final CalamityLedger ledger;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public RealmRuntime(int port, long seed, HttpTransport transport, RoyalCalendar calendar,
                        TownCrier townCrier, Container container, Diagnostics diagnostics,
                        CalamityLedger ledger) {
        this.port = port;
        this.seed = seed;
        this.transport = Objects.requireNonNull(transport, "transport");
        this.calendar = Objects.requireNonNull(calendar, "calendar");
        this.townCrier = Objects.requireNonNull(townCrier, "townCrier");
        this.container = Objects.requireNonNull(container, "container");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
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

    @Override
    public CalamityLedger ledger() {
        return ledger;
    }

    public boolean closed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            try { transport.close(); } catch (RuntimeException | Error ignored) {}
            try { calendar.close(); } catch (RuntimeException | Error ignored) {}
            try { townCrier.close(); } catch (RuntimeException | Error ignored) {}
            container.close(); // runs @OnAbdication hooks; never throws
        }
    }
}
