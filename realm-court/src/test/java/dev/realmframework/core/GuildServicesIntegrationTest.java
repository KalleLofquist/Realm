package dev.realmframework.core;

import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.fixtures.m3bootfail.BootFailKingdom;
import dev.realmframework.fixtures.m3guild.CalendarConsumerGuild;
import dev.realmframework.fixtures.m3guild.CalendarGuild;
import dev.realmframework.fixtures.m3guild.CrierConsumerGuild;
import dev.realmframework.fixtures.m3guild.Gold;
import dev.realmframework.fixtures.m3guild.GoldArchive;
import dev.realmframework.fixtures.m3guild.M3GuildKingdom;
import dev.realmframework.fixtures.m3guild.RecorderGuild;
import dev.realmframework.fixtures.m3protolistener.ProtoListenerKingdom;
import dev.realmframework.fixtures.m3protojob.ProtoJobKingdom;
import dev.realmframework.guilds.RoyalCalendar;
import dev.realmframework.guilds.TownCrier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for M3 Stage B: TownCrier and RoyalCalendar wiring into Realm.boot
 * and @RealmTest parameter resolution.
 */
class GuildServicesIntegrationTest {

    private static final String DRAGON_PROBABILITY_PROPERTY = "realm.calamities.dragon-attack.probability";

    private String savedDragonProbability;

    @BeforeEach
    void setUp() {
        savedDragonProbability = System.getProperty(DRAGON_PROBABILITY_PROPERTY);
        System.setProperty(DRAGON_PROBABILITY_PROPERTY, "0.0");
    }

    @AfterEach
    void tearDown() {
        CalendarGuild.latch = null;
        if (savedDragonProbability == null) {
            System.clearProperty(DRAGON_PROBABILITY_PROPERTY);
        } else {
            System.setProperty(DRAGON_PROBABILITY_PROPERTY, savedDragonProbability);
        }
    }

    // ---------------------------------------------------------------- TownCrier injection + sync events

    @Test
    void guildReceivesTownCrierByConstructorInjection() {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class)) {
            CrierConsumerGuild guild = handle.bean(CrierConsumerGuild.class);
            TownCrier frameworkCrier = handle.bean(TownCrier.class);

            assertNotNull(guild.townCrier(), "guild should have received a TownCrier");
            assertSame(frameworkCrier, guild.townCrier(),
                    "guild's TownCrier should be the framework-provided instance");
        }
    }

    @Test
    void handleBeanTownCrierReturnsProvidedInstance() {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class)) {
            TownCrier first = handle.bean(TownCrier.class);
            TownCrier second = handle.bean(TownCrier.class);

            assertNotNull(first);
            assertSame(first, second, "every lookup returns the same provided TownCrier instance");
        }
    }

    @Test
    void syncProclaimDeliversToOnProclamationListener() {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class)) {
            TownCrier crier = handle.bean(TownCrier.class);
            RecorderGuild recorder = handle.bean(RecorderGuild.class);

            String event = "hello-realm";
            crier.proclaim(event);

            assertEquals(1, recorder.events().size(), "listener should have received one event");
            assertSame(event, recorder.events().get(0));
        }
    }

    // ---------------------------------------------------------------- TownCrier async events

    @Test
    void asyncProclaimCompletesNormallyAndListenerIsInvoked() throws Exception {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class)) {
            TownCrier crier = handle.bean(TownCrier.class);
            RecorderGuild recorder = handle.bean(RecorderGuild.class);

            Object event = new Object();
            crier.proclaimAsync(event).get(5, TimeUnit.SECONDS);

            assertEquals(1, recorder.events().size(), "async listener should have received one event");
            assertSame(event, recorder.events().get(0));
        }
    }

    // ---------------------------------------------------------------- RoyalCalendar injection

    @Test
    void guildReceivesRoyalCalendarByConstructorInjection() {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class)) {
            CalendarConsumerGuild guild = handle.bean(CalendarConsumerGuild.class);
            RoyalCalendar frameworkCalendar = handle.bean(RoyalCalendar.class);

            assertNotNull(guild.calendar(), "guild should have received a RoyalCalendar");
            assertSame(frameworkCalendar, guild.calendar(),
                    "guild's RoyalCalendar should be the framework-provided instance");
        }
    }

    @Test
    void handleBeanRoyalCalendarReturnsProvidedInstance() {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class)) {
            RoyalCalendar first = handle.bean(RoyalCalendar.class);
            RoyalCalendar second = handle.bean(RoyalCalendar.class);

            assertNotNull(first);
            assertSame(first, second, "every lookup returns the same provided RoyalCalendar instance");
        }
    }

    @Test
    void calendarJobRunsAtLeastTwiceWithinFiveSeconds() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(2);
        CalendarGuild.latch = latch;

        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class)) {
            boolean completed = latch.await(5, TimeUnit.SECONDS);
            assertTrue(completed, "CalendarJob should have fired at least twice within 5 seconds");
        }
    }

    // ---------------------------------------------------------------- Clean shutdown

    @Test
    void noCalendarThreadRemainsAfterClose() throws Exception {
        RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class);
        handle.close();

        // Give threads a moment to terminate after shutdownNow + awaitTermination
        Thread.sleep(300);

        boolean calendarThreadAlive = Thread.getAllStackTraces().keySet().stream()
                .anyMatch(t -> t.isAlive() && "realm-calendar".equals(t.getName()));
        assertFalse(calendarThreadAlive, "No realm-calendar thread should remain after close()");
    }

    @Test
    void townCrierThrowsIllegalStateAfterClose() {
        RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class);
        TownCrier crier = handle.bean(TownCrier.class);
        handle.close();

        assertThrows(IllegalStateException.class, () -> crier.proclaim("any-event"),
                "TownCrier.proclaim() should throw IllegalStateException after close");
    }

    @Test
    void calendarStartIsNoOpAfterClose() {
        RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class);
        RoyalCalendar calendar = handle.bean(RoyalCalendar.class);
        handle.close();

        // Should not throw
        assertDoesNotThrow(calendar::start,
                "calendar.start() after close should be a no-op, not throw");
    }

    // ---------------------------------------------------------------- Boot-failure cleanup

    @Test
    void bootFailureLeavesNoCalendarThread() throws Exception {
        assertThrows(RealmDispute.class,
                () -> Realm.builder().seed(42).port(0).banner(Banner.OFF)
                        .establish(BootFailKingdom.class));

        // Give threads a moment to terminate
        Thread.sleep(300);

        boolean calendarThreadAlive = Thread.getAllStackTraces().keySet().stream()
                .anyMatch(t -> t.isAlive() && "realm-calendar".equals(t.getName()));
        assertFalse(calendarThreadAlive,
                "No realm-calendar thread should remain after boot failure cleanup");
    }

    // ---------------------------------------------------------------- Registrar validation failures

    @Test
    void prototypeGuildWithOnProclamationFailsBootWithEvt001() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().seed(42).port(0).banner(Banner.OFF)
                        .establish(ProtoListenerKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.EVT_INVALID_LISTENER, diagnostic.code(),
                "boot should fail with REALM-EVT-001");
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-EVT-001"),
                "exception message should contain the diagnostic code");
    }

    @Test
    void prototypeGuildWithCalendarJobFailsBootWithJob001() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().seed(42).port(0).banner(Banner.OFF)
                        .establish(ProtoJobKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.JOB_INVALID, diagnostic.code(),
                "boot should fail with REALM-JOB-001");
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-JOB-001"),
                "exception message should contain the diagnostic code");
    }

    // ---------------------------------------------------------------- InMemoryArchive as a @Guild

    @Test
    void inMemoryArchiveGuildBootsAndWorksCorrectly() {
        try (RealmHandle handle = Realm.builder().seed(42).port(0).banner(Banner.OFF)
                .establish(M3GuildKingdom.class)) {
            GoldArchive archive = handle.bean(GoldArchive.class);

            assertNotNull(archive, "GoldArchive should be retrievable from the container");

            Gold coin = new Gold("gold-1", 100L);
            archive.save(coin);

            Optional<Gold> found = archive.findById("gold-1");
            assertTrue(found.isPresent(), "saved Gold should be findable by id");
            assertSame(coin, found.get(), "findById should return the same instance");

            assertEquals(1, archive.count(), "archive should contain exactly one record");
        }
    }
}
