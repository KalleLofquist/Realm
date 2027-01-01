package dev.realmframework.fixtures.m5guard.throwing;

import dev.realmframework.core.Guild;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.RoyalGuard;

@Guild
public class ExplodingGuardGuild {

    @RoyalGuard
    void explode(GuardContext context) {
        throw new IllegalStateException("secret-internal-detail");
    }
}
