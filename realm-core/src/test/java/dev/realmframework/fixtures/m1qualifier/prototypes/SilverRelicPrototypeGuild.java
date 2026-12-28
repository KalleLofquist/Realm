package dev.realmframework.fixtures.m1qualifier.prototypes;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;

import java.util.concurrent.atomic.AtomicInteger;

/** Prototype distinguished by its bean name {@code silverRelic}. */
@Guild(name = "silverRelic", scope = Scope.PROTOTYPE)
public class SilverRelicPrototypeGuild implements Relic {

    private static final AtomicInteger CREATED = new AtomicInteger();

    private final int id;

    public SilverRelicPrototypeGuild() {
        id = CREATED.incrementAndGet();
    }

    @Override
    public String relic() {
        return "silver-" + id;
    }

    public static int createdCount() {
        return CREATED.get();
    }

    public static void reset() {
        CREATED.set(0);
    }
}
