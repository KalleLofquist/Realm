package dev.realmframework.fixtures.m5guard.calamityguardfailure;

import dev.realmframework.core.Guild;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.RoyalGuard;

/**
 * A guard that always calls {@code proceed()} and then fails in the way selected by the
 * {@code X-Guard-Failure} request header: {@code runtime} throws an unexpected
 * {@link RuntimeException}, {@code dispute} throws a {@link RealmDispute}, {@code error} throws an
 * {@link Error}, and any other value lets the petition pass untouched.
 */
@Guild
public class FailingAfterProceedGuardGuild {

    @RoyalGuard
    void guard(GuardContext context) {
        String mode = context.request().header("X-Guard-Failure");
        context.proceed();
        if ("runtime".equals(mode)) {
            throw new IllegalStateException("guard-exploded-secret");
        }
        if ("dispute".equals(mode)) {
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.GUARD_INVALID,
                    Severity.ERROR,
                    "Guard dispute after proceed: guard-raise-secret.",
                    "The guard raised a dispute of its own.",
                    "Handle the dispute."));
        }
        if ("error".equals(mode)) {
            throw new AssertionError("guard-error-secret");
        }
    }
}
