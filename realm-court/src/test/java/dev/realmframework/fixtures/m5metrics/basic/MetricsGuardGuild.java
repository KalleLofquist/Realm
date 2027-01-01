package dev.realmframework.fixtures.m5metrics.basic;

import dev.realmframework.core.Guild;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.RoyalGuard;

@Guild
public class MetricsGuardGuild {

    @RoyalGuard
    void guard(GuardContext context) {
        MetricsGuardTrace.add("pre");
        context.proceed();
        MetricsGuardTrace.add("post");
    }
}
