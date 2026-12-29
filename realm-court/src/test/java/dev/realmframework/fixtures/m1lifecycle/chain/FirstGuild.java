package dev.realmframework.fixtures.m1lifecycle.chain;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;

@Guild
public class FirstGuild {

    public FirstGuild(SecondGuild second) {
    }

    @OnAbdication
    void abdicate() {
        LifecycleChainKingdom.ABDICATIONS.add("first");
    }
}
