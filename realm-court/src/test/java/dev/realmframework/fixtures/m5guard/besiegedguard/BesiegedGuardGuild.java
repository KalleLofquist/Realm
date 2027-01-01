package dev.realmframework.fixtures.m5guard.besiegedguard;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.UnderSiege;
import dev.realmframework.guard.GuardContext;
import dev.realmframework.guard.RoyalGuard;

import java.util.Map;

/**
 * A besieged Guild that also stands the Royal Guard's watch. The guard method is public, so it
 * would be covered by the class-level {@code @UnderSiege} if guards ran on the proxy instead of the
 * real Guild instance.
 */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class BesiegedGuardGuild {

    @RoyalGuard
    public void guard(GuardContext context) {
        context.proceed();
    }

    @RoyalDecree(path = "/besieged-guard/decree")
    public Map<String, Object> decree() {
        return Map.of("status", "survived");
    }
}
