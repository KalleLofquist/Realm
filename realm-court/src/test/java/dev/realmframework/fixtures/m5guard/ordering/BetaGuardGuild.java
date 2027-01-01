package dev.realmframework.fixtures.m5guard.ordering;

import dev.realmframework.core.Guild;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.GuardResponse;
import dev.realmframework.guard.RoyalGuard;

@Guild
public class BetaGuardGuild {

    @RoyalGuard(order = 0)
    void beta(GuardContext context) {
        GuardTrace.add("beta:pre");
        GuardResponse response = context.proceed();
        GuardTrace.add("beta:post:" + response.status());
        context.addHeader("X-Guard-Beta", "checked");
    }
}
