package dev.realmframework.core;

import dev.realmframework.core.diagnostics.Diagnostics;

/**
 * A running Realm.
 *
 * <p>Closing the handle stops the server, releases every thread it started and closes the
 * container, which runs {@code @OnAbdication} hooks on created singleton Guilds. After close,
 * {@link #bean(Class)} and {@link #bean(String)} throw {@link IllegalStateException}, while
 * {@link #diagnostics()} and {@link #ledger()} remain usable.
 */
public interface RealmHandle extends AutoCloseable {

    /** The port the Royal Court is listening on. */
    int port();

    /** The seed of fate used by the calamities. */
    long seed();

    /**
     * Returns the bean assignable to the given type. Singleton beans are cached; prototype beans
     * are created fresh on every call. If no bean is assignable to the type this throws
     * {@link RealmDispute} with {@code REALM-DI-001}; if multiple beans match it throws
     * {@link RealmDispute} with {@code REALM-DI-002}. After {@link #close()} this throws
     * {@link IllegalStateException}. This is primarily intended for tests and diagnostic tools.
     */
    <T> T bean(Class<T> type);

    /**
     * Returns the bean registered under the exact given name. Names are matched
     * case-sensitively without trimming. Singleton beans are cached; prototype beans are created
     * fresh on every call. If no bean has that name this throws {@link RealmDispute} with
     * {@code REALM-DI-001}. After {@link #close()} this throws {@link IllegalStateException}. This
     * is primarily intended for tests and diagnostic tools.
     */
    Object bean(String name);

    /**
     * Returns the diagnostics facility. It remains usable both before and after {@link #close()}.
     * This is primarily intended for tests and diagnostic tools.
     */
    Diagnostics diagnostics();

    /**
     * Returns the bounded calamity ledger recording every calamity decision. It remains readable
     * both before and after {@link #close()}. This is primarily intended for tests and diagnostic
     * tools.
     */
    CalamityLedger ledger();

    /**
     * Stops the server, releases every thread it started and closes the container. Idempotent:
     * calling it more than once has no additional effect.
     */
    @Override
    void close();
}
