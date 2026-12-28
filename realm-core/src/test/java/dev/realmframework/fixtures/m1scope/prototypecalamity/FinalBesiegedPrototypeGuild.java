package dev.realmframework.fixtures.m1scope.prototypecalamity;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;
import dev.realmframework.core.UnderSiege;

/**
 * A public final besieged prototype: it cannot be proxied, so REALM-CAL-001 must be emitted at
 * most once per bean type across repeated prototype lookups.
 */
@Guild(scope = Scope.PROTOTYPE)
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public final class FinalBesiegedPrototypeGuild {

    private static int created;

    private final int id;

    public FinalBesiegedPrototypeGuild() {
        id = ++created;
    }

    public int id() {
        return id;
    }

    public static int createdCount() {
        return created;
    }

    public static void reset() {
        created = 0;
    }
}
