package dev.realmframework.fixtures.m1scope.concurrent;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;

import java.util.concurrent.atomic.AtomicInteger;

/** A thread-safe prototype fixture for concurrent lookup tests; every instance has a unique id. */
@Guild(scope = Scope.PROTOTYPE)
public class ConcurrentPrototypeGuild {

    private static final AtomicInteger CREATED = new AtomicInteger();

    private final int id;

    public ConcurrentPrototypeGuild() {
        id = CREATED.incrementAndGet();
    }

    public int id() {
        return id;
    }

    public static int createdCount() {
        return CREATED.get();
    }

    public static void reset() {
        CREATED.set(0);
    }
}
