package dev.realmframework.fixtures.m1prototyperoute.decree;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;

/** A singleton created during container init; a later boot failure must still abdicate it. */
@Guild
public class AlphaStewardGuild {

    @OnAbdication
    void abdicate() {
        PrototypeDecreeKingdom.ABDICATIONS.add("alpha-away");
    }
}
