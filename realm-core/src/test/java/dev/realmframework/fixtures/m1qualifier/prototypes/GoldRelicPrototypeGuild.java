package dev.realmframework.fixtures.m1qualifier.prototypes;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;
import dev.realmframework.core.Scope;

import java.util.concurrent.atomic.AtomicInteger;

/** Prototype distinguished by class qualifier {@code gold}. */
@Guild(scope = Scope.PROTOTYPE)
@Qualifier("gold")
public class GoldRelicPrototypeGuild implements Relic {

    private static final AtomicInteger CREATED = new AtomicInteger();

    private final int id;

    public GoldRelicPrototypeGuild() {
        id = CREATED.incrementAndGet();
    }

    @Override
    public String relic() {
        return "gold-" + id;
    }

    public static int createdCount() {
        return CREATED.get();
    }

    public static void reset() {
        CREATED.set(0);
    }
}
