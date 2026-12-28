package dev.realmframework.fixtures.m1qualifier.basic;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
@Qualifier("gold")
public class GoldCoinGuild implements CoinSource {

    @Override
    public String source() {
        return "gold";
    }
}
