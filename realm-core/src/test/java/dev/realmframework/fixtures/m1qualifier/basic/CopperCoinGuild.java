package dev.realmframework.fixtures.m1qualifier.basic;

import dev.realmframework.core.Guild;

/** No class qualifier and no explicit name: selectable by the default bean name. */
@Guild
public class CopperCoinGuild implements CoinSource {

    @Override
    public String source() {
        return "copper";
    }
}
