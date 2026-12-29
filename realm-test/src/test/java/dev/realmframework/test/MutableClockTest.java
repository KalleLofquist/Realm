package dev.realmframework.test;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link MutableClock}.
 */
class MutableClockTest {

    // ---------------------------------------------------------------- factories

    @Test
    void atInstantDefaultsToUtc() {
        Instant instant = Instant.parse("2026-06-15T12:00:00Z");
        MutableClock clock = MutableClock.at(instant);

        assertEquals(instant, clock.instant());
        assertEquals(ZoneOffset.UTC, clock.getZone());
    }

    @Test
    void atInstantPreservesCustomZone() {
        Instant instant = Instant.parse("2026-06-15T12:00:00Z");
        ZoneId paris = ZoneId.of("Europe/Paris");
        MutableClock clock = MutableClock.at(instant, paris);

        assertEquals(instant, clock.instant());
        assertEquals(paris, clock.getZone());
    }

    @Test
    void instantNowReflectsCurrentInstant() {
        Instant instant = Instant.parse("2026-01-01T00:00:00Z");
        MutableClock clock = MutableClock.at(instant);

        assertEquals(instant, Instant.now(clock));
    }

    // ---------------------------------------------------------------- setInstant / advance

    @Test
    void setInstantUpdatesInstant() {
        MutableClock clock = MutableClock.at(Instant.EPOCH);
        Instant newInstant = Instant.parse("2026-07-04T10:30:00Z");
        clock.setInstant(newInstant);

        assertEquals(newInstant, clock.instant());
        assertEquals(newInstant, Instant.now(clock));
    }

    @Test
    void advancePositiveDurationMovesClockForward() {
        MutableClock clock = MutableClock.at(Instant.EPOCH);
        clock.advance(Duration.ofSeconds(60));

        assertEquals(Instant.EPOCH.plusSeconds(60), clock.instant());
    }

    @Test
    void advanceNegativeDurationMovesClockBackward() {
        MutableClock clock = MutableClock.at(Instant.parse("2026-01-01T12:00:00Z"));
        clock.advance(Duration.ofHours(-1));

        assertEquals(Instant.parse("2026-01-01T11:00:00Z"), clock.instant());
    }

    @Test
    void advancingMultipleTimesAccumulates() {
        MutableClock clock = MutableClock.at(Instant.EPOCH);
        clock.advance(Duration.ofSeconds(10));
        clock.advance(Duration.ofSeconds(5));
        clock.advance(Duration.ofSeconds(3));

        assertEquals(Instant.EPOCH.plusSeconds(18), clock.instant());
    }

    // ---------------------------------------------------------------- withZone

    @Test
    void withZoneReturnsViewWithRequestedZone() {
        MutableClock clock = MutableClock.at(Instant.EPOCH);
        ZoneId tokyo = ZoneId.of("Asia/Tokyo");
        MutableClock view = clock.withZone(tokyo);

        assertEquals(tokyo, view.getZone());
        assertEquals(ZoneOffset.UTC, clock.getZone(), "original zone unchanged");
    }

    @Test
    void withZoneViewSharesInstantWithOriginal() {
        MutableClock clock = MutableClock.at(Instant.EPOCH);
        MutableClock view = clock.withZone(ZoneId.of("Asia/Tokyo"));

        // Mutate via original -> visible in view
        Instant newInstant = Instant.parse("2026-03-15T08:00:00Z");
        clock.setInstant(newInstant);
        assertEquals(newInstant, view.instant(), "view reflects mutation via original");

        // Mutate via view -> visible in original
        Instant anotherInstant = Instant.parse("2026-11-11T11:11:11Z");
        view.setInstant(anotherInstant);
        assertEquals(anotherInstant, clock.instant(), "original reflects mutation via view");
    }

    @Test
    void withZoneViewSharesAdvanceWithOriginal() {
        MutableClock clock = MutableClock.at(Instant.EPOCH);
        MutableClock view = clock.withZone(ZoneId.of("America/New_York"));

        clock.advance(Duration.ofHours(5));
        assertEquals(Instant.EPOCH.plusSeconds(3600 * 5), view.instant());

        view.advance(Duration.ofHours(3));
        assertEquals(Instant.EPOCH.plusSeconds(3600 * 8), clock.instant());
    }

    @Test
    void withZoneViewPreservesOriginalZone() {
        ZoneId zone = ZoneId.of("Europe/London");
        MutableClock clock = MutableClock.at(Instant.EPOCH, zone);
        clock.withZone(ZoneId.of("America/Los_Angeles"));

        assertEquals(zone, clock.getZone(), "original zone is preserved after withZone");
    }

    // ---------------------------------------------------------------- null validation

    @Test
    void atNullInstantThrowsNpe() {
        assertThrows(NullPointerException.class, () -> MutableClock.at(null));
    }

    @Test
    void atNullInstantWithZoneThrowsNpe() {
        assertThrows(NullPointerException.class, () -> MutableClock.at(null, ZoneOffset.UTC));
    }

    @Test
    void atInstantWithNullZoneThrowsNpe() {
        assertThrows(NullPointerException.class, () -> MutableClock.at(Instant.EPOCH, null));
    }

    @Test
    void setInstantNullThrowsNpe() {
        MutableClock clock = MutableClock.at(Instant.EPOCH);
        assertThrows(NullPointerException.class, () -> clock.setInstant(null));
    }

    @Test
    void advanceNullThrowsNpe() {
        MutableClock clock = MutableClock.at(Instant.EPOCH);
        assertThrows(NullPointerException.class, () -> clock.advance(null));
    }

    @Test
    void withZoneNullThrowsNpe() {
        MutableClock clock = MutableClock.at(Instant.EPOCH);
        assertThrows(NullPointerException.class, () -> clock.withZone(null));
    }

    // ---------------------------------------------------------------- concurrency

    @Test
    void concurrentAdvanceLosesNoUpdates() throws Exception {
        int threads = 4;
        int advancesPerThread = 100;
        Duration step = Duration.ofSeconds(1);

        MutableClock clock = MutableClock.at(Instant.EPOCH);

        ExecutorService executor = Executors.newFixedThreadPool(threads);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                for (int j = 0; j < advancesPerThread; j++) {
                    clock.advance(step);
                }
            }));
        }
        executor.shutdown();
        boolean finished = executor.awaitTermination(10, TimeUnit.SECONDS);
        assertTrue(finished, "executor did not finish in time");

        for (Future<?> f : futures) {
            f.get(); // rethrow any exception
        }

        long expectedSeconds = (long) threads * advancesPerThread;
        assertEquals(Instant.EPOCH.plusSeconds(expectedSeconds), clock.instant(),
                "every advance must be reflected — no lost updates");
    }
}
