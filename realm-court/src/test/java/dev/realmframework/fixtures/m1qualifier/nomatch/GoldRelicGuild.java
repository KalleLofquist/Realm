package dev.realmframework.fixtures.m1qualifier.nomatch;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
@Qualifier("gold")
public class GoldRelicGuild implements Relic {

    @Override
    public String relic() {
        return "gold";
    }
}
