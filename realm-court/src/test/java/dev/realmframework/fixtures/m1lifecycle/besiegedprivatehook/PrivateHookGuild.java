package dev.realmframework.fixtures.m1lifecycle.besiegedprivatehook;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;
import dev.realmframework.core.UnderSiege;

/** Private lifecycle hooks keep a besieged Guild proxyable and still run on the real instance. */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class PrivateHookGuild {

    @OnCoronation
    private void crowned() {
        BesiegedPrivateHookKingdom.EVENTS.add("crowned");
        BesiegedPrivateHookKingdom.coronationInstance = this;
    }

    @OnAbdication
    private void departing() {
        BesiegedPrivateHookKingdom.EVENTS.add("departed");
        BesiegedPrivateHookKingdom.abdicationInstance = this;
    }

    public String salute() {
        return "hail";
    }
}
