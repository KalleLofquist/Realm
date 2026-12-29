package dev.realmframework.fixtures.m1lifecycle.abdicationfail;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;

@Guild
public class GammaStewardGuild {

    @OnAbdication
    void abdicate() {
        AbdicationFailKingdom.ABDICATIONS.add("gamma");
    }
}
