package dev.realmframework.fixtures.m1qualifier.prototypes;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

/** Singleton consumer injecting one prototype by class qualifier and one by bean name. */
@Guild
public class RelicConsumerGuild {

    private final Relic gold;
    private final Relic silver;

    public RelicConsumerGuild(@Qualifier("gold") Relic gold,
                              @Qualifier("silverRelic") Relic silver) {
        this.gold = gold;
        this.silver = silver;
    }

    public Relic gold() {
        return gold;
    }

    public Relic silver() {
        return silver;
    }
}
