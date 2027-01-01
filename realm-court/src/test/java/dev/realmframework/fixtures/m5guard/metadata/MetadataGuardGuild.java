package dev.realmframework.fixtures.m5guard.metadata;

import dev.realmframework.core.Guild;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.GuardRequest;
import dev.realmframework.guard.RoyalGuard;

/**
 * Captures the {@link GuardRequest} that the Royal Court builds for a matched route.
 */
@Guild
public class MetadataGuardGuild {

    private static volatile GuardRequest captured;

    @RoyalGuard
    void capture(GuardContext context) {
        captured = context.request();
        context.proceed();
    }

    public static GuardRequest captured() {
        return captured;
    }

    public static void reset() {
        captured = null;
    }
}
