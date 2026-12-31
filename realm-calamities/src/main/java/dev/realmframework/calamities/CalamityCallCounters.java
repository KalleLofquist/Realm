package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Per-proxied-instance call counters keyed by {@code (calamity, method signature)}. Counters are
 * handed out atomically so each calamity keeps an independent sequence while still using every
 * index in {@code 0..N-1} exactly once under concurrent calls.
 */
final class CalamityCallCounters {

    private final ConcurrentMap<Key, AtomicLong> counters = new ConcurrentHashMap<>();

    long next(Calamity calamity, String signature) {
        Objects.requireNonNull(calamity, "calamity");
        Objects.requireNonNull(signature, "signature");
        return counters.computeIfAbsent(new Key(calamity, signature), ignored -> new AtomicLong())
                .getAndIncrement();
    }

    private record Key(Calamity calamity, String signature) {
    }
}
