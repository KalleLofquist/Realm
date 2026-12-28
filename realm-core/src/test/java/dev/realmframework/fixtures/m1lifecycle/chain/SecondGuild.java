package dev.realmframework.fixtures.m1lifecycle.chain;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;

@Guild
public class SecondGuild {

    public SecondGuild(ThirdGuild third) {
    }

    @OnAbdication
    void abdicate() {
        LifecycleChainKingdom.ABDICATIONS.add("second");
    }
}
