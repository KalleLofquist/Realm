package dev.realmframework.fixtures.m5guard.calamity;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpRoyalDispute;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.RoyalGuard;

@Guild
public class PostProceedDisputeGuardGuild {

    @RoyalGuard
    void guard(GuardContext context) {
        context.proceed();
        throw new HttpRoyalDispute(409, "REALM-GATE-010",
                "The guard disputes the decree after the fact.");
    }
}
