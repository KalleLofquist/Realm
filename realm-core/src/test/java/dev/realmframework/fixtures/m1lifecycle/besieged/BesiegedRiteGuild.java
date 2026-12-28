package dev.realmframework.fixtures.m1lifecycle.besieged;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;
import dev.realmframework.core.UnderSiege;

/** Hooks must be public so the class stays proxyable; they must still run on the real instance. */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class BesiegedRiteGuild {

    @OnCoronation
    public void crowned() {
        BesiegedRiteKingdom.EVENTS.add("crowned");
        BesiegedRiteKingdom.coronationInstance = this;
    }

    @OnAbdication
    public void departing() {
        BesiegedRiteKingdom.EVENTS.add("departing");
        BesiegedRiteKingdom.abdicationInstance = this;
    }

    public String salute() {
        return "hail";
    }
}
