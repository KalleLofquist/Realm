package dev.realmframework.fixtures.m5guard.badsignature;

import dev.realmframework.core.Guild;
import dev.realmframework.guard.RoyalGuard;

@Guild
public class BadSignatureGuardGuild {

    @RoyalGuard
    void guard(String notAContext) {
    }
}
