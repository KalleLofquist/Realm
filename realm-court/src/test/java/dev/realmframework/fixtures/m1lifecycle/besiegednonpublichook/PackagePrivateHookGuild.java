package dev.realmframework.fixtures.m1lifecycle.besiegednonpublichook;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;
import dev.realmframework.core.UnderSiege;

/**
 * A besieged Guild with package-private lifecycle hooks: the Guild becomes unproxyable, emits one
 * REALM-CAL-001 warning and stays unwrapped, yet the hooks still run on the real instance.
 */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class PackagePrivateHookGuild {

    @OnCoronation
    void crowned() {
        BesiegedNonPublicHookKingdom.EVENTS.add("crowned");
        BesiegedNonPublicHookKingdom.coronationInstance = this;
    }

    @OnAbdication
    void departing() {
        BesiegedNonPublicHookKingdom.EVENTS.add("departed");
        BesiegedNonPublicHookKingdom.abdicationInstance = this;
    }

    public String salute() {
        return "hail";
    }
}
