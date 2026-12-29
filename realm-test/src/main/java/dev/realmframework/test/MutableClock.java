package dev.realmframework.test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A mutable, thread-safe {@link Clock} for use in tests. The instant can be set or
 * advanced at any time; all views sharing the same state reflect the change immediately.
 *
 * <p>Create instances with {@link #at(Instant)} (UTC) or {@link #at(Instant, ZoneId)}.
 * Use {@link #withZone(ZoneId)} to get a view with a different zone that shares the
 * same underlying instant — mutating either side is immediately visible through both.
 */
public final class MutableClock extends Clock {

    private final AtomicReference<Instant> instantRef;
    private final ZoneId zone;

    // Private constructor — use static factories.
    private MutableClock(Instant instant, ZoneId zone) {
        this.instantRef = new AtomicReference<>(instant);
        this.zone = zone;
    }

    // View constructor — shares the same AtomicReference.
    private MutableClock(AtomicReference<Instant> sharedRef, ZoneId zone) {
        this.instantRef = sharedRef;
        this.zone = zone;
    }

    /**
     * Creates a new {@code MutableClock} starting at {@code instant} in UTC.
     *
     * @throws NullPointerException if {@code instant} is null
     */
    public static MutableClock at(Instant instant) {
        Objects.requireNonNull(instant, "instant");
        return new MutableClock(instant, ZoneOffset.UTC);
    }

    /**
     * Creates a new {@code MutableClock} starting at {@code instant} in {@code zone}.
     *
     * @throws NullPointerException if either argument is null
     */
    public static MutableClock at(Instant instant, ZoneId zone) {
        Objects.requireNonNull(instant, "instant");
        Objects.requireNonNull(zone, "zone");
        return new MutableClock(instant, zone);
    }

    @Override
    public Instant instant() {
        return instantRef.get();
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    /**
     * Returns a view of this clock with {@code zone}. The view shares the same instant
     * state — mutations to either are immediately visible through both.
     *
     * @throws NullPointerException if {@code zone} is null
     */
    @Override
    public MutableClock withZone(ZoneId zone) {
        Objects.requireNonNull(zone, "zone");
        return new MutableClock(this.instantRef, zone);
    }

    /**
     * Sets the current instant to {@code instant}.
     *
     * @throws NullPointerException if {@code instant} is null
     */
    public void setInstant(Instant instant) {
        Objects.requireNonNull(instant, "instant");
        instantRef.set(instant);
    }

    /**
     * Advances the current instant by {@code duration}. Negative durations move the
     * clock backwards. The update is atomic.
     *
     * @throws NullPointerException if {@code duration} is null
     */
    public void advance(Duration duration) {
        Objects.requireNonNull(duration, "duration");
        instantRef.updateAndGet(i -> i.plus(duration));
    }
}
