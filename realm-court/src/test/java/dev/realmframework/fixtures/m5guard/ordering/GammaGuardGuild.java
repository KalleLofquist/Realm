package dev.realmframework.fixtures.m5guard.ordering;

import dev.realmframework.core.Guild;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.GuardResponse;
import dev.realmframework.guard.RoyalGuard;

@Guild
public class GammaGuardGuild {

    @RoyalGuard(order = -1)
    void gamma(GuardContext context) {
        GuardTrace.add("gamma:pre");
        GuardResponse response = context.proceed();
        GuardTrace.add("gamma:post:" + response.status());
        context.addHeader("X-Guard-Gamma", "post:" + response.status());
    }
}
