package dev.realmframework.fixtures.m5guard.ordering;

import dev.realmframework.core.Guild;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.GuardResponse;
import dev.realmframework.guard.RoyalGuard;

@Guild
public class AlphaGuardGuild {

    @RoyalGuard(order = 0)
    void alpha(GuardContext context) {
        GuardTrace.add("alpha:pre");
        GuardResponse response = context.proceed();
        GuardTrace.add("alpha:post:" + response.status());
        context.addHeader("X-Guard-Alpha", "checked");
    }
}
