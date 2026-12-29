package dev.realmframework.fixtures.m1scope.besieged;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;
import dev.realmframework.core.UnderSiege;

/** A besieged prototype: every lookup must create a fresh real instance and wrap it anew. */
@Guild(name = "siege", scope = Scope.PROTOTYPE)
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class BesiegedPrototypeGuild {

    private static int created;

    private final int id;

    public BesiegedPrototypeGuild() {
        id = ++created;
    }

    public String greet() {
        return "hold-" + id;
    }

    public static int createdCount() {
        return created;
    }

    public static void reset() {
        created = 0;
    }
}
