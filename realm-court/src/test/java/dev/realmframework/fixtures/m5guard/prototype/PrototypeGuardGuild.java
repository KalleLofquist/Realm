package dev.realmframework.fixtures.m5guard.prototype;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.RoyalGuard;

@Guild(scope = Scope.PROTOTYPE)
public class PrototypeGuardGuild {

    @RoyalGuard
    void guard(GuardContext context) {
        context.proceed();
    }
}
