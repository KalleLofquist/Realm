package dev.realmframework.fixtures.m1qualifier.basic;

import dev.realmframework.core.Guild;

/** No class qualifier: it can be selected by its bean name {@code silverMint}. */
@Guild(name = "silverMint")
public class SilverCoinGuild implements CoinSource {

    @Override
    public String source() {
        return "silver";
    }
}
