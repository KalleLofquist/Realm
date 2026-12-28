package dev.realmframework.fixtures.m1lifecycle.abdicationfail;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;

@Guild
public class BetaFailingGuild {

    @OnAbdication
    void abdicate() {
        AbdicationFailKingdom.ABDICATIONS.add("beta-start");
        throw new IllegalStateException("abdication-boom");
    }
}
