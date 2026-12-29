package dev.realmframework.fixtures.m1scope.mixed;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;

@Guild(scope = Scope.PROTOTYPE)
public class BetaPrototypeGuild {

    private static int created;

    private final int id;

    public BetaPrototypeGuild() {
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
