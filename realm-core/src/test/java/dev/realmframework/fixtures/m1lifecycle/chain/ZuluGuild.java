package dev.realmframework.fixtures.m1lifecycle.chain;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;

/** Independent singleton created after the dependency chain; abdicated first on close. */
@Guild
public class ZuluGuild {

    @OnAbdication
    void abdicate() {
        LifecycleChainKingdom.ABDICATIONS.add("zulu");
    }
}
