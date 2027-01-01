package dev.realmframework.fixtures.m5metrics.basic;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Shared, resettable record of guard invocations for the health/metrics guard-bypass fixture.
 */
public final class MetricsGuardTrace {

    private static final List<String> ENTRIES = new CopyOnWriteArrayList<>();

    private MetricsGuardTrace() {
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
