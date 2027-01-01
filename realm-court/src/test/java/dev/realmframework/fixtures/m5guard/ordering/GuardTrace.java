package dev.realmframework.fixtures.m5guard.ordering;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Shared, resettable record of guard and route execution order for the guard ordering fixture.
 */
public final class GuardTrace {

    private static final List<String> ENTRIES = new CopyOnWriteArrayList<>();

    private GuardTrace() {
    }

    public static void add(String entry) {
        ENTRIES.add(entry);
    }

    public static List<String> entries() {
        return List.copyOf(ENTRIES);
    }

    public static void clear() {
        ENTRIES.clear();
    }
}
