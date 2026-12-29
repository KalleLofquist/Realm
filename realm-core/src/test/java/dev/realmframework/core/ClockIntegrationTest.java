package dev.realmframework.core;

import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.m1clock.basic.ClockGuild;
import dev.realmframework.fixtures.m1clock.basic.ClockKingdom;
import dev.realmframework.fixtures.m1clock.prototype.PrototypeClockGuild;
import dev.realmframework.fixtures.m1clock.prototype.PrototypeClockKingdom;
import dev.realmframework.fixtures.m1clock.qualified.QualifiedBeanGuild;
import dev.realmframework.fixtures.m1clock.qualified.QualifiedClockKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests for the M1 testable clock: a {@link Clock} is provided by the Realm as an
 * injectable framework bean, defaulting to {@link Clock#systemUTC()} and overridable via
 * {@link Realm.Builder#clock(Clock)}. It is resolved by exact type for singleton and prototype
 * Guild constructors and excluded from container metadata and banner subject counts.
 */
class ClockIntegrationTest {

    private String savedProfilesProperty;
    private String savedBannerProperty;

    @BeforeEach
    void setUp() {
        savedProfilesProperty = System.getProperty(Realm.PROFILES_PROPERTY);
        savedBannerProperty = System.getProperty(Realm.BANNER_PROPERTY);
        System.clearProperty(Realm.PROFILES_PROPERTY);
        System.setProperty(Realm.BANNER_PROPERTY, "OFF");
    }

    @AfterEach
    void tearDown() {
        restoreProperty(Realm.PROFILES_PROPERTY, savedProfilesProperty);
        restoreProperty(Realm.BANNER_PROPERTY, savedBannerProperty);
    }

    // ---------------------------------------------------------------- custom clocks

    @Test
    void fixedClockIsProvidedSingletonAndInjectedIntoGuild() {
        Instant instant = Instant.parse("2026-12-29T12:34:56.789Z");
        Clock fixed = Clock.fixed(instant, ZoneOffset.UTC);

        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).clock(fixed)
                .establish(ClockKingdom.class)) {
            ClockGuild guild = handle.bean(ClockGuild.class);

            assertSame(fixed, guild.clock(), "the Guild constructor receives the provided clock");
            assertSame(fixed, handle.bean(Clock.class), "the provided clock is a framework bean");
            assertSame(fixed, ((RealmRuntime) handle).container().get(Clock.class),
                    "container lookup returns the provided clock");

            assertEquals(instant, guild.now(), "the Guild sees the exact fixed instant");
            assertEquals(ZoneOffset.UTC, guild.zone(), "the Guild sees the fixed UTC zone");
            assertEquals(instant, fixed.instant(), "instant() is preserved");
            assertEquals(ZoneOffset.UTC, fixed.getZone(), "getZone() is preserved");
        }
    }

    @Test
    void customZoneFromProvidedClockIsPreserved() {
        Instant instant = Instant.parse("2026-03-01T00:00:00Z");
        ZoneId paris = ZoneId.of("Europe/Paris");
        Clock fixed = Clock.fixed(instant, paris);

        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).clock(fixed)
                .establish(ClockKingdom.class)) {
            ClockGuild guild = handle.bean(ClockGuild.class);

            assertSame(fixed, guild.clock());
            assertSame(fixed, handle.bean(Clock.class));
            assertEquals(instant, guild.now());
            assertEquals(paris, guild.zone(), "the custom zone is preserved");
            assertEquals(paris, fixed.getZone());
            assertEquals(instant, fixed.instant());
        }
    }

    // ---------------------------------------------------------------- default clock

    @Test
    void defaultClockIsSystemUtc() {
        Instant before = Instant.now();
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(ClockKingdom.class)) {
            ClockGuild guild = handle.bean(ClockGuild.class);
            Clock provided = handle.bean(Clock.class);
            Instant now = guild.now();
            Instant after = Instant.now();

            assertNotNull(provided, "a default clock is provided");
            assertSame(provided, guild.clock(), "the Guild receives the provided default clock");
            assertSame(provided, ((RealmRuntime) handle).container().get(Clock.class));
            assertEquals(ZoneOffset.UTC, guild.zone(), "the default clock uses UTC");
            assertEquals(ZoneOffset.UTC, provided.getZone());

            assertFalse(now.isBefore(before), "the default clock is not before boot: " + now);
            assertFalse(now.isAfter(after), "the default clock is not after boot: " + now);
        }
    }

    @Test
    void establishUsesTheDefaultSystemUtcClock() {
        Instant before = Instant.now();
        try (RealmHandle handle = Realm.establish(ClockKingdom.class)) {
            ClockGuild guild = handle.bean(ClockGuild.class);
            Clock provided = handle.bean(Clock.class);
            Instant now = guild.now();
            Instant after = Instant.now();

            assertNotNull(provided);
            assertSame(provided, guild.clock());
            assertEquals(ZoneOffset.UTC, guild.zone());

            assertFalse(now.isBefore(before), "the default clock is not before boot: " + now);
            assertFalse(now.isAfter(after), "the default clock is not after boot: " + now);
        }
    }

    // ---------------------------------------------------------------- isolation

    @Test
    void twoRealmsKeepIndependentClocks() {
        Instant firstInstant = Instant.parse("2001-01-01T01:01:01Z");
        Instant secondInstant = Instant.parse("2042-02-02T02:02:02Z");
        Clock firstClock = Clock.fixed(firstInstant, ZoneOffset.UTC);
        Clock secondClock = Clock.fixed(secondInstant, ZoneId.of("Europe/Paris"));

        RealmHandle first = Realm.builder().banner(Banner.OFF).clock(firstClock)
                .establish(ClockKingdom.class);
        RealmHandle second = null;
        try {
            second = Realm.builder().banner(Banner.OFF).clock(secondClock)
                    .establish(ClockKingdom.class);

            ClockGuild firstGuild = first.bean(ClockGuild.class);
            ClockGuild secondGuild = second.bean(ClockGuild.class);

            assertSame(firstClock, firstGuild.clock());
            assertSame(secondClock, secondGuild.clock());
            assertNotSame(firstGuild.clock(), secondGuild.clock(),
                    "each realm injects its own clock");
            assertEquals(firstInstant, firstGuild.now());
            assertEquals(secondInstant, secondGuild.now());
            assertEquals(ZoneOffset.UTC, firstGuild.zone());
            assertEquals(ZoneId.of("Europe/Paris"), secondGuild.zone());

            first.close();

            assertSame(secondClock, second.bean(Clock.class),
                    "closing the first realm does not affect the second realm's bean");
            assertSame(secondClock, secondGuild.clock());
            assertEquals(secondInstant, secondGuild.now(),
                    "the surviving realm's Guild is still usable");
            assertEquals(ZoneId.of("Europe/Paris"), secondGuild.zone());
        } finally {
            first.close();
            if (second != null) {
                second.close();
            }
        }
    }

    // ---------------------------------------------------------------- container metadata

    @Test
    void providedClockIsExcludedFromContainerMetadataAndBannerCount() {
        Clock fixed = Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"), ZoneOffset.UTC);
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            try (RealmHandle handle = Realm.builder().banner(Banner.QUIET).clock(fixed)
                    .establish(ClockKingdom.class)) {
                Container container = ((RealmRuntime) handle).container();

                assertSame(fixed, container.get(Clock.class));
                assertTrue(container.beanTypes().stream().noneMatch(type -> type == Clock.class),
                        "provided clock is not a scanned bean type: " + container.beanTypes());
                assertTrue(container.definitions().stream()
                                .noneMatch(definition -> definition.type() == Clock.class),
                        "provided clock is not a definition: " + container.definitions());
                assertTrue(container.beans().stream()
                                .noneMatch(bean -> bean.type() == Clock.class),
                        "provided clock is not in beans()");
                assertEquals(List.of(ClockGuild.class),
                        container.definitions().stream().map(Container.Definition::type).toList());
                assertEquals(List.of(ClockGuild.class),
                        container.beans().stream().map(Container.Bean::type).toList());
                assertEquals(List.of(ClockGuild.class), container.beanTypes());
            }
        } finally {
            System.setOut(original);
        }
        String captured = buffer.toString(StandardCharsets.UTF_8);

        assertTrue(captured.contains("[REALM] 1 subject has been registered."), captured);
        assertFalse(captured.contains("2 subjects"), captured);
    }

    // ---------------------------------------------------------------- prototype scope

    @Test
    void prototypeGuildsReceiveTheSameProvidedClockInstance() {
        Instant instant = Instant.parse("2026-06-06T06:06:06Z");
        ZoneId zone = ZoneId.of("Europe/Paris");
        Clock fixed = Clock.fixed(instant, zone);

        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).clock(fixed)
                .establish(PrototypeClockKingdom.class)) {
            PrototypeClockGuild first = handle.bean(PrototypeClockGuild.class);
            PrototypeClockGuild second = handle.bean(PrototypeClockGuild.class);

            assertNotSame(first, second, "prototype lookups create fresh Guild instances");
            assertSame(fixed, first.clock());
            assertSame(fixed, second.clock());
            assertSame(handle.bean(Clock.class), first.clock());
            assertSame(first.clock(), second.clock(),
                    "every prototype instance receives the same provided Clock");
            assertEquals(instant, first.now());
            assertEquals(instant, second.now());
            assertEquals(zone, first.zone());
            assertEquals(zone, second.zone());

            Container container = ((RealmRuntime) handle).container();
            assertSame(fixed, container.get(Clock.class));
            assertTrue(container.beans().isEmpty(),
                    "prototype beans are excluded from beans(): " + container.beans());
            assertEquals(List.of(PrototypeClockGuild.class),
                    container.definitions().stream().map(Container.Definition::type).toList(),
                    "the prototype is included in definitions()");
            assertTrue(container.beanTypes().stream().noneMatch(type -> type == Clock.class),
                    "provided clock is not a scanned bean type: " + container.beanTypes());
            assertTrue(container.definitions().stream()
                            .noneMatch(definition -> definition.type() == Clock.class),
                    "provided clock is not a definition");
            assertTrue(container.beans().stream().noneMatch(bean -> bean.type() == Clock.class));
        }
    }

    // ---------------------------------------------------------------- qualifier handling

    @Test
    void qualifiersAreIgnoredForProvidedClockAndEdicts() {
        Instant instant = Instant.parse("2026-12-29T09:30:00Z");
        Clock fixed = Clock.fixed(instant, ZoneOffset.UTC);

        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).clock(fixed)
                .establish(QualifiedClockKingdom.class)) {
            QualifiedBeanGuild guild = handle.bean(QualifiedBeanGuild.class);
            Clock providedClock = handle.bean(Clock.class);
            Edicts providedEdicts = handle.bean(Edicts.class);

            assertSame(providedClock, guild.clock(),
                    "@Qualifier is ignored for the provided Clock");
            assertSame(providedEdicts, guild.edicts(),
                    "@Qualifier is ignored for the provided Edicts");
            assertSame(fixed, guild.clock());
            assertEquals(instant, guild.clock().instant(),
                    "the Guild reads the builder-supplied fixed instant");
            assertSame(fixed, ((RealmRuntime) handle).container().get(Clock.class));
            assertSame(providedEdicts, ((RealmRuntime) handle).container().get(Edicts.class));
        }
    }

    // ---------------------------------------------------------------- builder validation

    @Test
    void builderRejectsNullClock() {
        NullPointerException failure = assertThrows(NullPointerException.class,
                () -> Realm.builder().clock(null));
        assertNotNull(failure.getMessage(), "the null-clock failure must explain itself");
        assertTrue(failure.getMessage().contains("clock"),
                "the null-clock failure should name the clock: " + failure.getMessage());

        Instant instant = Instant.parse("2026-12-29T10:00:00Z");
        Clock fixed = Clock.fixed(instant, ZoneOffset.UTC);
        Realm.Builder builder = Realm.builder().banner(Banner.OFF).clock(fixed);
        assertThrows(NullPointerException.class, () -> builder.clock(null));

        try (RealmHandle handle = builder.establish(ClockKingdom.class)) {
            ClockGuild guild = handle.bean(ClockGuild.class);

            assertSame(fixed, handle.bean(Clock.class),
                    "a failed null clock call leaves the prior clock intact");
            assertSame(fixed, guild.clock());
            assertEquals(instant, guild.now());
        }
    }

    // ---------------------------------------------------------------- helpers

    private static void restoreProperty(String key, String saved) {
        if (saved == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, saved);
        }
    }
}
