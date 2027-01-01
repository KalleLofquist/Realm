package dev.realmframework.fixtures.m5guard.shortcircuit;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpRoyalDispute;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.RoyalGuard;

/**
 * A gate guard whose behaviour is selected by the {@code X-Gate-Mode} request header:
 * {@code dispute} throws an {@link HttpRoyalDispute} before the route runs, {@code abort} uses
 * {@link GuardContext#abort}, {@code after} proceeds and then disputes the decree, and any other
 * value lets the request pass.
 */
@Guild
public class GateGuardGuild {

    @RoyalGuard
    void gate(GuardContext context) {
        String mode = context.request().header("X-Gate-Mode");
        if ("dispute".equals(mode)) {
            throw new HttpRoyalDispute(403, "REALM-GATE-001", "The gate is barred by the Royal Guard.");
        }
        if ("abort".equals(mode)) {
            context.abort(409, "REALM-GATE-002", "The Royal Guard declares the petition in conflict.");
        }
        if ("after".equals(mode)) {
            context.proceed();
            throw new HttpRoyalDispute(422, "REALM-GATE-003",
                    "The Royal Guard overrules the decree after the fact.");
        }
        context.proceed();
    }
}
