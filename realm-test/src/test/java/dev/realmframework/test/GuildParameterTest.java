package dev.realmframework.test;

import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.guilds.RoyalCalendar;
import dev.realmframework.guilds.TownCrier;
import dev.realmframework.test.fixtures.m3guild.M3TestKingdom;
import org.junit.jupiter.api.Test;

import java.time.Clock;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for @RealmTest parameter resolution of TownCrier and RoyalCalendar.
 */
@RealmTest(kingdom = M3TestKingdom.class)
class GuildParameterTest {

    @Test
    void townCrierIsInjectable(TownCrier crier) {
        assertNotNull(crier, "TownCrier should be resolved as a test parameter");
        // proclaim a simple event - should not throw
        assertDoesNotThrow(() -> crier.proclaim("test-event"),
                "proclaim should work on the resolved TownCrier");
    }

    @Test
    void royalCalendarIsInjectable(RoyalCalendar calendar) {
        assertNotNull(calendar, "RoyalCalendar should be resolved as a test parameter");
        // do not call start() - it's already started by the realm
    }

    @Test
    void bothResolvable(TownCrier crier, RoyalCalendar calendar) {
        assertNotNull(crier, "TownCrier should be non-null");
        assertNotNull(calendar, "RoyalCalendar should be non-null");
    }

    @Test
    void calamityLedgerIsInjectable(CalamityLedger ledger, RealmHandle handle) {
        assertNotNull(ledger, "CalamityLedger should be resolved as a test parameter");
        assertSame(handle.ledger(), ledger,
                "CalamityLedger parameter should be the handle's ledger");
        assertSame(handle.bean(CalamityLedger.class), ledger,
                "CalamityLedger parameter should be the provided bean instance");
    }

    @Test
    void townCrierAndOtherFrameworkBeansResolveInSameTest(
            TownCrier crier, Clock clock, RealmHandle handle, Edicts edicts) {
        assertNotNull(crier, "TownCrier should be non-null");
        assertNotNull(clock, "Clock should be non-null");
        assertNotNull(handle, "RealmHandle should be non-null");
        assertNotNull(edicts, "Edicts should be non-null");

        // TownCrier from param should be same instance as from handle.bean
        assertSame(handle.bean(TownCrier.class), crier,
                "TownCrier parameter should be same instance as handle.bean(TownCrier.class)");
        // RoyalCalendar from handle should be obtainable
        assertNotNull(handle.bean(RoyalCalendar.class),
                "handle.bean(RoyalCalendar.class) should return a non-null instance");
    }
}
