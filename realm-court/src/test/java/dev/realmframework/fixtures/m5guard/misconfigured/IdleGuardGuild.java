package dev.realmframework.fixtures.m5guard.misconfigured;

import dev.realmframework.core.Guild;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.RoyalGuard;

@Guild
public class IdleGuardGuild {

    @RoyalGuard
    void idle(GuardContext context) {
        // Returns without calling proceed() or aborting: a guard misconfiguration.
    }
}
