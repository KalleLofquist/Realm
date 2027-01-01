package dev.realmframework.fixtures.m5guard.ordering;

import dev.realmframework.core.Guild;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.GuardResponse;
import dev.realmframework.guard.RoyalGuard;

@Guild
public class DeltaGuardGuild {

    @RoyalGuard(order = 7)
    void second(GuardContext context) {
        GuardTrace.add("delta:second:pre");
        GuardResponse response = context.proceed();
        GuardTrace.add("delta:second:post:" + response.status());
    }

    @RoyalGuard(order = 7)
    void first(GuardContext context) {
        GuardTrace.add("delta:first:pre");
        GuardResponse response = context.proceed();
        GuardTrace.add("delta:first:post:" + response.status());
    }
}
