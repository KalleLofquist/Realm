package dev.realmframework.fixtures.m1prototyperoute.inheriteddecree;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;

/** Inherits a public {@code @RoyalDecree} method: as a prototype Guild it must be rejected. */
@Guild(scope = Scope.PROTOTYPE)
public class InheritingDecreeGuild extends DecreeBase {

    private static int created;

    public InheritingDecreeGuild() {
        created++;
    }

    public static int createdCount() {
        return created;
    }

    public static void reset() {
        created = 0;
    }
}
