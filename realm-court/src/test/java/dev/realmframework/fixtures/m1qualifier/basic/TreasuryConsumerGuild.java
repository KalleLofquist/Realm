package dev.realmframework.fixtures.m1qualifier.basic;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
public class TreasuryConsumerGuild {

    private final CoinSource gold;
    private final CoinSource byName;
    private final CoinSource byDefaultName;

    public TreasuryConsumerGuild(@Qualifier("gold") CoinSource gold,
                                 @Qualifier("silverMint") CoinSource byName,
                                 @Qualifier("copperCoinGuild") CoinSource byDefaultName) {
        this.gold = gold;
        this.byName = byName;
        this.byDefaultName = byDefaultName;
    }

    public CoinSource gold() {
        return gold;
    }

    public CoinSource byName() {
        return byName;
    }

    public CoinSource byDefaultName() {
        return byDefaultName;
    }
}
