package dev.realmframework.core;

import dev.realmframework.core.diagnostics.Diagnostics;

/**
 * A running Realm. Closing the handle stops the server and releases every thread it started.
 */
public interface RealmHandle extends AutoCloseable {

    /** The port the Royal Court is listening on. */
    int port();

    /** The seed of fate used by the calamities. */
    long seed();

    /**
     * Returns the singleton bean of exactly the given type, or throws if none or ambiguous.
     * This is primarily intended for tests and diagnostic tools.
     */
    <T> T bean(Class<T> type);

    /**
     * Returns the diagnostics facility, primarily for tests and diagnostic tools.
     */
    Diagnostics diagnostics();

    @Override
    void close();
}
