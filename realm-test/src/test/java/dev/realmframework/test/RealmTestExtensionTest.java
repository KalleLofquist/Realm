package dev.realmframework.test;

import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.test.fixtures.harness.HarnessGuild;
import dev.realmframework.test.fixtures.harness.HarnessKingdom;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for {@link RealmTestExtension} exercised through {@link RealmTest}.
 */
class RealmTestExtensionTest {

    // ================================================================
    // 1. Class-level annotation: default seed, default start instant
    // ================================================================
    @RealmTest(kingdom = HarnessKingdom.class, seed = 99)
    @Nested
    class DefaultAnnotationTests {

        @Test
        void handleSeedAndPortAreCorrect(RealmHandle handle) {
            assertEquals(99L, handle.seed());
            assertTrue(handle.port() > 0, "ephemeral port must be positive");
        }

        @Test
        void mutableClockStartsAtEpochUtc(MutableClock mutableClock) {
            assertEquals(Instant.EPOCH, mutableClock.instant());
            assertEquals(ZoneOffset.UTC, mutableClock.getZone());
        }

        @Test
        void clockAndMutableClockAreSameInstance(MutableClock mutableClock, Clock clock) {
            assertSame(mutableClock, clock, "Clock and MutableClock parameters must be the same instance");
        }

        @Test
        void handleBeanClockIsSameAsMutableClock(RealmHandle handle, MutableClock mutableClock) {
            assertSame(mutableClock, handle.bean(Clock.class),
                    "handle.bean(Clock.class) must be the same MutableClock");
        }

        @Test
        void edictsParameterIsSameAsHandleBean(RealmHandle handle, Edicts edicts) {
            assertSame(edicts, handle.bean(Edicts.class),
                    "Edicts parameter must be the same instance as handle.bean(Edicts.class)");
        }

        @Test
        void edictsProfilesIsEmpty(Edicts edicts) {
            assertEquals(Collections.emptyList(), edicts.profiles(),
                    "default @RealmTest has no profiles");
        }

        @Test
        void harnessGuildSeesEpochAndBaseGreeting(RealmHandle handle, MutableClock mutableClock) {
            HarnessGuild guild = handle.bean(HarnessGuild.class);
            assertSame(mutableClock, guild.clock(), "guild should receive the same MutableClock");
            assertEquals(Instant.EPOCH, guild.now(), "guild should start at epoch");
            assertEquals(ZoneOffset.UTC, guild.zone());
            assertEquals("Hail from base", guild.greeting());
        }

        @Test
        void advancingClockIsReflectedInGuild(RealmHandle handle, MutableClock mutableClock) {
            HarnessGuild guild = handle.bean(HarnessGuild.class);
            mutableClock.advance(Duration.ofSeconds(30));
            assertEquals(Instant.EPOCH.plusSeconds(30), guild.now(),
                    "guild.now() must reflect clock advance");
        }
    }

    // ================================================================
    // 2. Custom startInstant and profile
    // ================================================================
    @RealmTest(kingdom = HarnessKingdom.class, seed = 7, startInstant = "2026-01-01T00:00:00Z",
               profiles = {"harness"})
    @Nested
    class CustomInstantAndProfileTests {

        @Test
        void clockStartsAtCustomInstant(MutableClock mutableClock) {
            Instant expected = Instant.parse("2026-01-01T00:00:00Z");
            assertEquals(expected, mutableClock.instant());
        }

        @Test
        void harnessGuildSeesCustomInstant(RealmHandle handle, MutableClock mutableClock) {
            HarnessGuild guild = handle.bean(HarnessGuild.class);
            assertEquals(mutableClock.instant(), guild.now());
        }

        @Test
        void greetingComesFromHarnessProfile(RealmHandle handle) {
            HarnessGuild guild = handle.bean(HarnessGuild.class);
            assertEquals("Hail from harness profile", guild.greeting());
        }

        @Test
        void edictsProfilesContainsHarness(Edicts edicts) {
            assertEquals(java.util.List.of("harness"), edicts.profiles());
        }
    }

    // ================================================================
    // 3. Method-level @RealmTest overrides class-level
    // ================================================================
    @RealmTest(kingdom = HarnessKingdom.class, seed = 1, profiles = {"harness"})
    @Nested
    class MethodLevelOverrideTests {

        /** Method-level annotation overrides seed and profiles. */
        @RealmTest(kingdom = HarnessKingdom.class, seed = 7)
        @Test
        void methodAnnotationOverridesClassAnnotation(RealmHandle handle, Edicts edicts) {
            assertEquals(7L, handle.seed(), "method-level seed must win");
            assertEquals(Collections.emptyList(), edicts.profiles(),
                    "method-level empty profiles must win over class-level harness profile");
            RealmHandle h = handle;
            HarnessGuild guild = h.bean(HarnessGuild.class);
            assertEquals("Hail from base", guild.greeting(),
                    "method-level annotation has no profiles so base greeting applies");
        }

        /** No method-level annotation — class-level applies. */
        @Test
        void classAnnotationAppliesWhenNoMethodAnnotation(RealmHandle handle, Edicts edicts) {
            assertEquals(1L, handle.seed(), "class-level seed used when no method annotation");
            assertEquals(java.util.List.of("harness"), edicts.profiles());
            HarnessGuild guild = handle.bean(HarnessGuild.class);
            assertEquals("Hail from harness profile", guild.greeting());
        }
    }

    // ================================================================
    // 4. Harness ignores ambient realm.profiles.active
    // ================================================================
    @Nested
    class AmbientProfileIgnoredTests {

        private static String savedProfilesProperty;

        @BeforeAll
        static void setAmbientProfile() {
            savedProfilesProperty = System.getProperty(Realm.PROFILES_PROPERTY);
            System.setProperty(Realm.PROFILES_PROPERTY, "harness");
        }

        @AfterAll
        static void restoreAmbientProfile() {
            if (savedProfilesProperty == null) {
                System.clearProperty(Realm.PROFILES_PROPERTY);
            } else {
                System.setProperty(Realm.PROFILES_PROPERTY, savedProfilesProperty);
            }
        }

        @RealmTest(kingdom = HarnessKingdom.class)
        @Test
        void ambientProfileIsIgnoredByHarness(RealmHandle handle, Edicts edicts) {
            assertEquals(Collections.emptyList(), edicts.profiles(),
                    "ambient realm.profiles.active must NOT affect @RealmTest with no profiles");
            HarnessGuild guild = handle.bean(HarnessGuild.class);
            assertEquals("Hail from base", guild.greeting(),
                    "base greeting expected because ambient profile is ignored");
        }
    }
}
