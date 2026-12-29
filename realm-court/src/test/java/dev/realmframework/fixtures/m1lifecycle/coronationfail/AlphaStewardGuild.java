package dev.realmframework.fixtures.m1lifecycle.coronationfail;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;

/** Created before {@link ZetaFailingGuild}; must be abdicated when that coronation fails. */
@Guild
public class AlphaStewardGuild {

    @OnAbdication
    void abdicate() {
        CoronationFailKingdom.ABDICATIONS.add("alpha-away");
    }
}
